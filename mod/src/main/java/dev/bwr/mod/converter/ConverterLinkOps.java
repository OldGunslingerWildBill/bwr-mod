package dev.bwr.mod.converter;

import dev.bwr.mod.panel.LinkTools;
import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.PanelConfig;
import dev.bwr.mod.panel.PanelMessages;
import dev.bwr.mod.panel.PanelOps;
import dev.bwr.mod.panel.component.ComponentType;
import dev.bwr.mod.panel.component.ComponentTypes;
import dev.bwr.mod.panel.component.InputSources;
import dev.bwr.mod.panel.component.OutputSink;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.wiring.PlantSink;
import dev.bwr.mod.panel.wiring.PlantSource;
import dev.bwr.mod.panel.wiring.WiringOps;
import dev.bwr.mod.text.BwrText;
import dev.bwr.mod.world.AssemblyAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Linking a switch or button of a panel to a Redstone Converter with the Networking Wrench (or the Panel Linker): the validated server
 * side, used by the packet and the GameTests alike.
 *
 * <ol>
 *   <li>Right-click the converter with the wrench: it is the selected device (it reports signals like any plant device).</li>
 *   <li>Right-click a switch or button on a panel: it is linked. Right-click the same button again to change its role.</li>
 *   <li>Unlink it from the Networking screen of the converter (its Unlink button), like any other link.</li>
 * </ol>
 *
 * <h3>What each part does to the converter (latching, like a breaker)</h3>
 * <ul>
 *   <li><b>Control switch:</b> turned to its right (clockwise, the "close" output: CLOSE or START) switches the converter ON and it stays on; turned to
 *       its left (counterclockwise, the "open" output: OPEN, STOP or TRIP) switches it OFF. A link made before the owner's rule
 *       of 2026-12-06 (the right turn raised "open") acts the other way round until it is made again. NORMAL or AUTO, including a spring coming back to centre, changes nothing. Its red lamp
 *       shows ON and its green lamp OFF, wired here only where those lamp inputs were empty.</li>
 *   <li><b>Toggle switch, key switch:</b> the converter follows the switch: on while the switch is on, off while it is off.</li>
 *   <li><b>Push-turn switch:</b> the converter follows its position: ARM is on, AUTO is off.</li>
 *   <li><b>Pushbutton:</b> a role, chosen when linked: {@link Role#ON turns on}, {@link Role#OFF turns off} or {@link Role#EACH_PRESS
 *       on / off each press}. A press does it once; letting go does nothing.</li>
 * </ul>
 * Same dimension only, within {@link PanelConfig#linkRange()}. Nothing here loads a chunk, and nothing here reads or commands the plant.
 */
public final class ConverterLinkOps {
    private ConverterLinkOps() {
    }

    /** What a pushbutton does to the converter. */
    public enum Role {
        ON(ConverterSignals.TURN_ON, "turns it on"),
        OFF(ConverterSignals.TURN_OFF, "turns it off"),
        EACH_PRESS(ConverterSignals.TOGGLE, "switches it on and off each press");

        public final String key;
        public final String words;

        Role(String key, String words) {
            this.key = key;
            this.words = words;
        }

        Role next() {
            return values()[(ordinal() + 1) % values().length];
        }

        static Role ofKey(String key) {
            for (Role role : values()) {
                if (role.key.equals(key)) {
                    return role;
                }
            }
            return null;
        }
    }

    public enum Result {
        /** Not a converter that is selected: the caller carries on with the normal binding screen. */
        NOT_CONVERTER, OK, ROLE_CHANGED, NOT_ALLOWED, NOT_A_DRIVER, MISSING, OUT_OF_RANGE, TOO_MANY
    }

    /** The command keys a converter link may leave on a component. */
    private static boolean isConverterKey(String key) {
        return key.equals(ConverterSignals.TURN_ON) || key.equals(ConverterSignals.TURN_OFF)
                || key.equals(ConverterSignals.TOGGLE) || key.equals(ConverterSignals.FOLLOW);
    }

    /** The converter selected on the player's wiring tool, or null (nothing selected, another dimension, unloaded, not a converter). */
    public static BlockPos selectedConverter(ServerPlayer player) {
        ItemStack tool = LinkTools.held(player);
        GlobalPos link = tool.isEmpty() ? null : LinkTools.linked(tool);
        ServerLevel level = player.serverLevel();
        if (link == null || !link.dimension().equals(level.dimension()) || !level.isLoaded(link.pos())
                || !(level.getBlockEntity(link.pos()) instanceof RedstoneConverterBlockEntity)) {
            return null;
        }
        return link.pos();
    }

    private static void say(ServerPlayer player, Component text) {
        player.displayClientMessage(text, true);
    }

    private static boolean isDriver(ComponentType type) {
        return type == ComponentTypes.CONTROL_SWITCH || type == ComponentTypes.TOGGLE_SWITCH || type == ComponentTypes.KEY_SWITCH
                || type == ComponentTypes.PUSH_TURN_SWITCH || type == ComponentTypes.PUSHBUTTON;
    }

    /**
     * Right-click on component {@code id} of the panel block at {@code ownerPos} with a converter selected: links the switch or
     * button, or says why not. A right-click on a pushbutton that is linked already changes its role.
     */
    public static Result link(ServerPlayer player, BlockPos ownerPos, int id) {
        ServerLevel level = player.serverLevel();
        BlockPos converterPos = selectedConverter(player);
        if (converterPos == null) {
            return Result.NOT_CONVERTER;
        }
        if (!AssemblyAccess.mayEdit(player) || !PanelOps.inReach(player, ownerPos) || !level.isLoaded(ownerPos)
                || !AssemblyAccess.permitted(level, player, ownerPos) || !AssemblyAccess.permitted(level, player, converterPos)
                || !(level.getBlockEntity(ownerPos) instanceof PanelBlockEntity owner)) {
            Component why = PanelMessages.whyNotAllowed(player, ownerPos, false);
            say(player, why != null ? why : PanelMessages.wiringRefused(WiringOps.Result.NOT_PERMITTED));
            return Result.NOT_ALLOWED;
        }
        PanelComponent component = owner.component(id);
        if (component == null || component.type() == null || !isDriver(component.type())) {
            say(player, BwrText.tr("message.bwr.converter.not_a_driver",
                    "A Redstone Converter is selected. Right-click a control switch, toggle switch, key switch, push-turn switch or pushbutton to link it; any other part opens its binding screen"));
            return Result.NOT_A_DRIVER;
        }
        long range = PanelConfig.linkRange();
        if (ownerPos.distSqr(converterPos) > range * range) {
            say(player, PanelMessages.outOfRange(Math.sqrt(ownerPos.distSqr(converterPos)), (int) range));
            return Result.OUT_OF_RANGE;
        }
        Role before = roleOf(component, converterPos);
        boolean was = linked(component, converterPos);
        // Start clean: a second click never doubles a sink, and a changed pushbutton role replaces the old one.
        owner.releaseHeld(component);
        removeLink(component, converterPos);
        ComponentType type = component.type();
        String label = component.label();
        if (type == ComponentTypes.CONTROL_SWITCH) {
            // output 2 "close" (handle turned right, clockwise: close = on) is on, output 1 "open" (turned left: open = off) is off;
            // the position output is not used.
            if (!fits(component, 1, 1) || !fits(component, 2, 1)) {
                return tooMany(player, component);
            }
            component.addSink(2, momentary(converterPos, ConverterSignals.TURN_ON));
            component.addSink(1, momentary(converterPos, ConverterSignals.TURN_OFF));
            int lamps = fillLamp(component, 0, converterPos, ConverterSignals.ON) + fillLamp(component, 1, converterPos, ConverterSignals.OFF);
            finish(level, owner, component);
            say(player, lamps == 2
                    ? BwrText.tr("message.bwr.converter.linked_switch", "%s linked: turn right to switch it on (it stays on), turn left to switch it off. Lamps wired: red is on, green is off", label)
                    : BwrText.tr("message.bwr.converter.linked_switch_lamps", "%s linked: turn right to switch it on (it stays on), turn left to switch it off. %s of 2 lamps wired; a lamp that already had a wire was left alone", label, lamps));
            return Result.OK;
        }
        if (type == ComponentTypes.PUSHBUTTON) {
            Role role = was && before != null ? before.next() : Role.ON;
            if (!fits(component, 0, 1)) {
                return tooMany(player, component);
            }
            component.addSink(0, momentary(converterPos, role.key));
            finish(level, owner, component);
            say(player, BwrText.tr("message.bwr.converter.linked_button",
                    "%s linked: a press %s. Right-click it again with the wrench to change what it does", label, role.words));
            return was ? Result.ROLE_CHANGED : Result.OK;
        }
        // toggle switch, key switch, push-turn switch: the converter follows the switch
        if (!fits(component, 0, 1)) {
            return tooMany(player, component);
        }
        component.addSink(0, new PlantSink(converterPos, ConverterSignals.FOLLOW, 1.0));
        finish(level, owner, component);
        // The message promises "on while the switch is on": the converter takes the switch's present position now, not at its next move.
        // (Only the converter does this; a link to a plant machine never sends anything until the player operates the switch.)
        if (level.isLoaded(converterPos) && level.getBlockEntity(converterPos) instanceof RedstoneConverterBlockEntity converter) {
            converter.setOn(component.output(0) >= 0.5);
        }
        say(player, type == ComponentTypes.PUSH_TURN_SWITCH
                ? BwrText.tr("message.bwr.converter.linked_follow_arm", "%s linked: ARM switches it on, AUTO switches it off", label)
                : BwrText.tr("message.bwr.converter.linked_follow", "%s linked: on while the switch is on, off while it is off", label));
        return Result.OK;
    }

    private static Result tooMany(ServerPlayer player, PanelComponent component) {
        say(player, BwrText.tr("message.bwr.converter.too_many", "%s already sends to %s things. Remove one first", component.label(), WiringOps.MAX_SINKS));
        return Result.TOO_MANY;
    }

    private static boolean fits(PanelComponent component, int output, int needed) {
        return component.sinks(output).size() + needed <= WiringOps.MAX_SINKS;
    }

    private static PlantSink momentary(BlockPos converter, String key) {
        return new PlantSink(converter, key, 1.0, PlantSink.Mode.MOMENTARY, 1.0);
    }

    /** Fills lamp input {@code port} with a converter signal when it is empty; returns 1 when it did, 0 when the player's own wire was left. */
    private static int fillLamp(PanelComponent component, int port, BlockPos converter, String key) {
        if (!InputSources.KIND_NONE.equals(component.source(port).kind())) {
            return 0;
        }
        component.setSource(port, new PlantSource(converter, key, 1.0, 0.0, true));
        return 1;
    }

    private static void finish(ServerLevel level, PanelBlockEntity owner, PanelComponent component) {
        owner.resample(component, true);
        owner.updateRedstoneOutput();
        owner.syncFull();
    }

    /** Whether the component sends anything to the converter. */
    public static boolean linked(PanelComponent component, BlockPos converter) {
        for (int i = 0; i < component.outputCount(); i++) {
            for (OutputSink sink : component.sinks(i)) {
                if (sink instanceof PlantSink plant && plant.device().equals(converter) && isConverterKey(plant.key())) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The role of a pushbutton linked to the converter, or null. */
    public static Role roleOf(PanelComponent component, BlockPos converter) {
        for (OutputSink sink : component.sinks(0)) {
            if (sink instanceof PlantSink plant && plant.device().equals(converter)) {
                Role role = Role.ofKey(plant.key());
                if (role != null) {
                    return role;
                }
            }
        }
        return null;
    }

    /**
     * Takes what a converter link added off the component: every converter command it sends to this converter and every lamp wire the
     * link filled in. Wiring the player made is not touched. Returns whether anything went. No tool or reach check: the caller has made them.
     */
    public static boolean removeLink(PanelComponent component, BlockPos converter) {
        boolean any = false;
        for (int i = 0; i < component.outputCount(); i++) {
            List<OutputSink> have = new ArrayList<>(component.sinks(i));
            for (int k = have.size() - 1; k >= 0; k--) {
                if (have.get(k) instanceof PlantSink plant && plant.device().equals(converter) && isConverterKey(plant.key())) {
                    component.removeSink(i, k);
                    any = true;
                }
            }
        }
        for (int i = 0; i < component.inputCount(); i++) {
            if (component.source(i) instanceof PlantSource plant && plant.auto() && plant.device().equals(converter)) {
                component.setSource(i, InputSources.NONE);
                any = true;
            }
        }
        return any;
    }

    /** After the Networking screen's Unlink took one converter wire off: the rest of that link goes with it. */
    public static void afterUnlink(PanelBlockEntity owner, PanelComponent component, BlockPos converter) {
        if (removeLink(component, converter)) {
            owner.resample(component, true);
        }
    }

    /** Whether {@code sink} is a converter command (used to tell an Unlink of a converter wire from any other). */
    public static boolean isConverterSink(OutputSink sink, ServerLevel level) {
        return sink instanceof PlantSink plant && isConverterKey(plant.key())
                && level.isLoaded(plant.device()) && level.getBlockEntity(plant.device()) instanceof RedstoneConverterBlockEntity;
    }
}
