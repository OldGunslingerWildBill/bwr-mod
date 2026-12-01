package dev.bwr.mod.panel.client;

import dev.bwr.mod.BwrMod;
import dev.bwr.mod.client.BwrKeys;
import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.PanelGeometry;
import dev.bwr.mod.panel.PanelGroup;
import dev.bwr.mod.panel.PanelOps;
import dev.bwr.mod.panel.component.ComponentItem;
import dev.bwr.mod.panel.component.ComponentType;
import dev.bwr.mod.panel.component.OperateAction;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.net.PanelPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Client input for operating panel controls (spec 2.1 inputs): a click sends
 * PRESS with the type's {@link ComponentType#clickValue} (which half, which
 * digit); a control that is {@link ComponentType#holdable()} stays pressed while
 * the use key is down (vanilla repeats the use trigger every few ticks while it
 * is held, which doubles as the keep-alive the server's fail-safe wants) and
 * sends RELEASE the tick it is let go; scrolling over a
 * {@link ComponentType#scrollable()} control with the wheel key ({@link BwrKeys#WHEEL_TURN}, the middle mouse button by
 * default) held sends TURN instead of changing the hotbar slot; without the key the wheel is the hotbar's, so a stray scroll
 * cannot move a control. Placing components and the wrench are {@link PanelClientInput}'s.
 *
 * <p>The server validates everything again ({@code PanelOps.operate}); this only
 * works out what the player meant. The vanilla right-click path still works as
 * a fallback.
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class PanelClientOperate {
    private PanelClientOperate() {
    }

    /** The control under the crosshair, filled by {@link #aim}. */
    private static final class Aim {
        PanelBlockEntity owner;
        PanelComponent component;
        double cellX;
        double cellY;
    }

    private static final Aim AIM = new Aim();
    private static final double[] CELL = new double[2];

    /** The control currently held down, if any. */
    private static BlockPos heldOwner;
    private static int heldId;
    private static boolean useWasDown;

    /** Lets go of the block entity the aim still points at (the client left the world). */
    static void forgetWorld() {
        AIM.owner = null;
        AIM.component = null;
        heldOwner = null;
    }

    private static boolean aim(Minecraft minecraft) {
        if (minecraft.level == null || minecraft.player == null || minecraft.screen != null
                || !(minecraft.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK
                || dev.bwr.mod.panel.DeskCornerBlock.faceEntity(minecraft.level, hit.getBlockPos(),
                        minecraft.player.getEyePosition(1.0f), minecraft.player.getViewVector(1.0f)) == null) {
            return false;
        }
        PanelBlockEntity clicked = dev.bwr.mod.panel.DeskCornerBlock.faceEntity(minecraft.level, hit.getBlockPos(),
                minecraft.player.getEyePosition(1.0f), minecraft.player.getViewVector(1.0f));
        Vec3 eye = minecraft.player.getEyePosition(1.0f);
        Vec3 look = minecraft.player.getViewVector(1.0f);
        BlockPos pos = clicked.getBlockPos();
        PanelGeometry.Frame frame = PanelGeometry.frame(clicked);
        if (!PanelGeometry.rayToCell(frame, pos.getX(), pos.getY(), pos.getZ(), eye.x, eye.y, eye.z, look.x, look.y, look.z, CELL)) {
            return false;
        }
        double cu = CELL[0];
        double cv = CELL[1];
        if (cu < -0.5 || cv < -0.5 || cu > PanelGeometry.GRID + 0.5 || cv > PanelGeometry.GRID + 0.5) {
            return false;
        }
        int cx = Math.max(0, Math.min(PanelGeometry.GRID - 1, (int) Math.floor(cu)));
        int cy = Math.max(0, Math.min(PanelGeometry.GRID - 1, (int) Math.floor(cv)));
        PanelBlockEntity.Claim claim = clicked.claimAt(cx, cy);
        if (claim == null || !(minecraft.level.getBlockEntity(claim.owner()) instanceof PanelBlockEntity owner)) {
            return false;
        }
        PanelComponent component = owner.component(claim.id());
        if (component == null || component.type() == null || !component.type().isInteractive()) {
            return false;
        }
        double offsetX = 0;
        double offsetY = 0;
        PanelGroup group = owner.group();
        if (group != null && group.contains(pos)) {
            offsetX = (group.columnOf(pos) - group.columnOf(owner.getBlockPos())) * PanelGeometry.GRID;
            offsetY = (group.rowOf(pos) - group.rowOf(owner.getBlockPos())) * PanelGeometry.GRID;
        }
        AIM.owner = owner;
        AIM.component = component;
        AIM.cellX = offsetX + cu - component.x();
        AIM.cellY = offsetY + cv - component.y();
        return true;
    }

    /** Stamp of the last PRESS or RELEASE sent; they count up in the order the player made them (never 0). */
    private static int stamp;

    /** The next stamp. Public so the client checks can send a reordered pair of packets. */
    public static int nextStamp() {
        stamp = stamp == Integer.MAX_VALUE ? 1 : stamp + 1;
        return stamp;
    }

    private static void send(PanelBlockEntity owner, PanelComponent component, OperateAction action, double value) {
        int seq = action == OperateAction.PRESS || action == OperateAction.RELEASE ? nextStamp() : 0;
        PacketDistributor.sendToServer(new PanelPayloads.Operate(owner.getBlockPos(), component.id(), action.ordinal(), value, seq));
    }

    @SubscribeEvent
    public static void onUse(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        ItemStack stack = minecraft.player == null ? ItemStack.EMPTY : minecraft.player.getItemInHand(event.getHand());
        if (stack.getItem() instanceof ComponentItem || holdsTool(minecraft)
                || stack.getItem() instanceof dev.bwr.mod.panel.mimic.MimicTapeItem || !aim(minecraft)) {
            return;
        }
        ComponentType type = AIM.component.type();
        boolean repeat = useWasDown;
        if (AIM.component.data() instanceof dev.bwr.mod.panel.component.PaperlessRecorderData) {
            // A recorder's face is a row of keys: the click is resolved against the bezel's key boxes on this client.
            if (!repeat) {
                RecorderClientKeys.click(AIM.owner, AIM.component, AIM.cellX, AIM.cellY);
            }
            event.setSwingHand(!repeat);
            event.setCanceled(true);
            return;
        }
        if (heldOwner != null && (!heldOwner.equals(AIM.owner.getBlockPos()) || heldId != AIM.component.id())) {
            // The crosshair moved off the held control with the key still down, onto another held control or onto one
            // that is not holdable (a repeat of that does nothing below): let go of the first now, or it would stay
            // operated until the server's fail-safe.
            releaseHeld(minecraft);
        }
        if (!repeat || type.holdable()) {
            // A real click, or the repeat of a held control (which refreshes the server's fail-safe).
            send(AIM.owner, AIM.component, OperateAction.PRESS, type.clickValue(AIM.component, AIM.cellX, AIM.cellY));
            if (type.holdable()) {
                heldOwner = AIM.owner.getBlockPos();
                heldId = AIM.component.id();
            }
        }
        event.setSwingHand(!repeat);
        event.setCanceled(true);
    }

    /**
     * The wheel key is the middle mouse button by default, which is also vanilla Pick Block: while the crosshair is on a
     * scrollable component that press is cancelled, so holding the wheel to turn a knob never picks a block (nor swings the
     * hand). Anywhere else, and when the player has moved the wheel key to another button or key, Pick Block works as usual.
     * A tool in hand does not matter: holding the wheel over a component must never pick the panel.
     */
    @SubscribeEvent
    public static void onPickBlock(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isPickBlock()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (!BwrKeys.WHEEL_TURN.getKey().equals(event.getKeyMapping().getKey()) || !aim(minecraft) || !AIM.component.type().scrollable()) {
            return;
        }
        event.setCanceled(true);
        event.setSwingHand(false);
    }

    @SubscribeEvent
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (event.getScrollDeltaY() == 0.0 || !BwrKeys.WHEEL_TURN.isDown() || holdsTool(minecraft) || !aim(minecraft)
                || !AIM.component.type().scrollable()) {
            return; // (no key held: the wheel is the hotbar's)
        }
        int notches = event.getScrollDeltaY() > 0 ? 1 : -1;
        ComponentType type = AIM.component.type();
        send(AIM.owner, AIM.component, OperateAction.TURN, type.scrollValue(AIM.component, AIM.cellX, AIM.cellY, notches));
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        boolean down = minecraft.options.keyUse.isDown();
        if (heldOwner != null && (!down || minecraft.screen != null || minecraft.level == null || holdsTool(minecraft))) {
            // (a tool taken up mid-hold lets go too: its clicks no longer reach the control, so nothing would keep it alive)
            releaseHeld(minecraft);
        } else if (heldOwner != null && !(aim(minecraft) && AIM.owner.getBlockPos().equals(heldOwner) && AIM.component.id() == heldId)) {
            // The crosshair slid off the held control (onto bare panel, another block or the sky) with the key still down: the
            // hand has let go of it, so it springs back now rather than when the key is let go or the server's fail-safe fires.
            // Put back on it with the key still down, the next repeat of the click takes hold again.
            releaseHeld(minecraft);
        }
        useWasDown = down;
    }

    /** A panel tool (wrench, Networking Wrench, linker) in either hand: clicks and scrolls are the tool's, never the control's. */
    private static boolean holdsTool(Minecraft minecraft) {
        return minecraft.player != null && PanelOps.holdsTool(minecraft.player);
    }

    /** Sends RELEASE for the control held down and forgets it. */
    private static void releaseHeld(Minecraft minecraft) {
        if (minecraft.level != null && minecraft.level.getBlockEntity(heldOwner) instanceof PanelBlockEntity owner) {
            PanelComponent component = owner.component(heldId);
            if (component != null) {
                send(owner, component, OperateAction.RELEASE, 0.0);
            }
        }
        heldOwner = null;
    }
}
