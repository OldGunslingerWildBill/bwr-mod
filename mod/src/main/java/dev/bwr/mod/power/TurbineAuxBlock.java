package dev.bwr.mod.power;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.bwr.mod.registry.BwrBlockEntities;
import dev.bwr.mod.registry.BwrItems;
import dev.bwr.mod.text.BwrText;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * A turbine auxiliary skid, one block, set against the turbine-generator train it serves (TURBINE-AUX.md):
 * <ul>
 *   <li>{@link Kind#LUBE_OIL} the Main Oil Tank, against any section of the train: oil, an AC auxiliary pump (side and bottom faces), an
 *   emergency DC pump (top face) and the oil cooler (cooling water on its two flanges);</li>
 *   <li>{@link Kind#SHAFT_PUMP} the Shaft-Driven Main Oil Pump, bolted on the free shaft end of the generator;</li>
 *   <li>{@link Kind#GEN_COOLING} the Generator Cooling Skid, against the generator: stator water pumps, hydrogen, coolers;</li>
 *   <li>{@link Kind#OIL_FILTER} the Oil Filter Housing, against a Main Oil Tank (not against the train): one slot for an Oil Filter Cartridge.
 *   It has no host and no water or FE faces; the tank it stands against steps it (TURBINE-AUX.md).</li>
 * </ul>
 * Facing: the flanges of the tank and the cooling skid are on the left (cold in) and right (hot out) as seen from the front; the shaft
 * pump's coupling is on its back.
 */
public class TurbineAuxBlock extends BaseEntityBlock {
    public enum Kind { LUBE_OIL, SHAFT_PUMP, GEN_COOLING, OIL_FILTER, CONDITIONER,
        /** The feed pump turbine's AC auxiliary oil pump (TURBINE-DRIVEN-PUMPS.md): oil from a Main Oil Tank's suction outlet on its back, to the turbine's oil supply connection on its front. */
        RFT_OIL_PUMP }

    public static final MapCodec<TurbineAuxBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            propertiesCodec(), Codec.STRING.fieldOf("kind").forGetter(b -> b.kind.name()))
            .apply(i, (p, k) -> new TurbineAuxBlock(p, Kind.valueOf(k))));
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    /**
     * The Oil Filter Housing's transfer valve (TURBINE-AUX.md): false side A in service, true side B. Shown on the model (the lever and
     * the green band). Always false on the other kinds. Written by the block entity, never by the player's placement.
     */
    public static final net.minecraft.world.level.block.state.properties.BooleanProperty SIDE_B = net.minecraft.world.level.block.state.properties.BooleanProperty.create("side_b");
    /** The housing's off-service canister has its lid open because its cartridge slot is empty (open for a change). Always false on the other kinds. */
    public static final net.minecraft.world.level.block.state.properties.BooleanProperty OFF_OPEN = net.minecraft.world.level.block.state.properties.BooleanProperty.create("off_open");
    /** The Lube Oil Conditioner is running: its control box lamp is lit (the model draws a full-bright lens). Always false on the other kinds. */
    public static final net.minecraft.world.level.block.state.properties.BooleanProperty LIT = net.minecraft.world.level.block.state.properties.BooleanProperty.create("lit");
    private final Kind kind;

    public TurbineAuxBlock(Properties properties, Kind kind) {
        super(properties.noOcclusion());
        this.kind = kind;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(SIDE_B, false).setValue(OFF_OPEN, false).setValue(LIT, false));
    }

    public Kind kind() { return kind; }
    @Override protected MapCodec<? extends TurbineAuxBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, SIDE_B, OFF_OPEN, LIT); }
    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.MODEL; }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return Shapes16.FULL; }
    @Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState s, Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }
    @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new TurbineAuxBlockEntity(p, s); }

    private static final class Shapes16 { static final VoxelShape FULL = Block.box(0, 0, 0, 16, 16, 16); }

    // ---- ports

    public boolean hasWater() { return kind == Kind.LUBE_OIL || kind == Kind.GEN_COOLING; }
    /** The flange cold cooling water comes in on: the left of the front. */
    public Direction coldInFace(BlockState s) { return s.getValue(FACING).getCounterClockWise(); }
    /** The flange the warmed water leaves on: the right of the front. */
    public Direction hotOutFace(BlockState s) { return s.getValue(FACING).getClockWise(); }

    /**
     * The cooling water port on {@code face} of this block: 1 the cold inlet, 2 the warmed outlet, 0 none (a full-size Generator Cooling
     * Skid has each on one cell only, both on the same side, so the face alone does not tell them apart).
     */
    public int waterPort(BlockState s, Direction face) {
        if (!hasWater() || face == null) return 0;
        return face == coldInFace(s) ? 1 : face == hotOutFace(s) ? 2 : 0;
    }

    public boolean acceptsWaterLineOn(BlockState s, Direction face) { return waterPort(s, face) != 0; }

    /** The block the warmed water leaves from, for the skid with its block entity at {@code root}: itself (a full-size skid: its outlet cell). */
    public BlockPos hotOutPos(BlockPos root, BlockState s) { return root; }

    /**
     * The Oil Filter Housing's flow axis: oil comes in on the back (against the tank today, a Lube Oil Pipe later) and leaves on the front,
     * toward the turbine train. The model has a flange on each of the two faces.
     */
    public Direction oilInFace(BlockState s) { return s.getValue(FACING).getOpposite(); }
    public Direction oilOutFace(BlockState s) { return s.getValue(FACING); }

    /** Whether a Lube Oil Pipe run takes oil on {@code face} of an Oil Filter Housing: its inlet and outlet flanges, nothing else. */
    public boolean acceptsOilLineOn(BlockState s, Direction face) {
        return kind == Kind.OIL_FILTER && face != null && (face == oilInFace(s) || face == oilOutFace(s));
    }

    /** Whether this block is a conduit of a Lube Oil Pipe run: an Oil Filter Housing (of a full-size one, only the cell with the two flanges). */
    public boolean oilConduit(BlockState s) { return kind == Kind.OIL_FILTER; }

    /** The position of the block entity of the skid this block belongs to: itself (a cell of a full-size Oil Filter Housing: its controller cell). */
    public BlockPos rootOf(BlockPos pos, BlockState s) { return pos; }

    /**
     * The positions that touch the skid with its block entity at {@code root}: its six neighbours in the order of {@link Direction#values()}
     * (a full-size Oil Filter Housing: those of its controller cell first, then every other position against one of its cells).
     */
    public List<BlockPos> touching(BlockPos root, BlockState s) {
        var out = new java.util.ArrayList<BlockPos>(6);
        for (Direction d : Direction.values()) out.add(root.relative(d));
        return out;
    }

    /** The Oil Filter Housing that has a block at {@code pos} (any cell of a full-size one), or null. Never loads a chunk. */
    public static TurbineAuxBlockEntity housingAt(Level level, BlockPos pos) { return ownerAt(level, pos, Kind.OIL_FILTER); }

    /** The skid that has a block at {@code pos} (any cell of a full-size one: its controller's block entity), or null. Never loads a chunk. */
    public static TurbineAuxBlockEntity skidAt(Level level, BlockPos pos) { return ownerAt(level, pos, null); }

    private static TurbineAuxBlockEntity ownerAt(Level level, BlockPos pos, Kind only) {
        var s = dev.bwr.mod.world.LoadedWorld.state(level, pos);
        if (s == null || !(s.getBlock() instanceof TurbineAuxBlock b) || only != null && b.kind != only) return null;
        BlockPos root = b.rootOf(pos, s);
        if (!root.equals(pos)) {
            var rs = dev.bwr.mod.world.LoadedWorld.state(level, root);
            if (rs == null || rs.getBlock() != b || !root.equals(b.rootOf(root, rs)) || rs.getValue(FACING) != s.getValue(FACING)) return null;
        }
        return dev.bwr.mod.world.LoadedWorld.blockEntity(level, root) instanceof TurbineAuxBlockEntity h && !h.isRemoved() ? h : null;
    }

    /** The redstone reading of a housing's transfer valve (a full-size housing reads every one of its cells). */
    protected boolean housingPowered(Level level, BlockPos pos, BlockState s) { return level.getBestNeighborSignal(pos) > 0; }

    /** The Lube Oil Conditioner's inlet (oil from the tank's suction outlet): its back; its outlet (back to the tank's fill connection) is its front. */
    public Direction conditionerInFace(BlockState s) { return s.getValue(FACING).getOpposite(); }
    public Direction conditionerOutFace(BlockState s) { return s.getValue(FACING); }

    /**
     * The lube oil port on {@code face}, or null (TURBINE-AUX.md, Piping). The Main Oil Tank: discharge on its front (the AC and DC pumps'
     * delivery to the bearing header), the return inlet on its back (the bearing drains), the suction outlet below (to the shaft-driven
     * pump) and the fill connection on top; its two sides are the cooling water flanges. The Shaft-Driven Main Oil Pump: suction below,
     * discharge on top. The filter housing is a conduit (see {@link #acceptsOilLineOn}); the cooling skid has no oil.
     */
    public dev.bwr.mod.piping.OilLineNetwork.Role oilPortAt(BlockState s, Direction face) {
        if (face == null) return null;
        return switch (kind) {
            case LUBE_OIL -> face == s.getValue(FACING) ? dev.bwr.mod.piping.OilLineNetwork.Role.TANK_DISCHARGE
                    : face == s.getValue(FACING).getOpposite() ? dev.bwr.mod.piping.OilLineNetwork.Role.TANK_RETURN
                    : face == Direction.DOWN ? dev.bwr.mod.piping.OilLineNetwork.Role.TANK_SUCTION
                    : face == Direction.UP ? dev.bwr.mod.piping.OilLineNetwork.Role.TANK_FILL : null;
            case SHAFT_PUMP -> face == Direction.DOWN ? dev.bwr.mod.piping.OilLineNetwork.Role.PUMP_SUCTION
                    : face == Direction.UP ? dev.bwr.mod.piping.OilLineNetwork.Role.PUMP_DISCHARGE : null;
            case CONDITIONER -> face == conditionerInFace(s) ? dev.bwr.mod.piping.OilLineNetwork.Role.COND_INLET
                    : face == conditionerOutFace(s) ? dev.bwr.mod.piping.OilLineNetwork.Role.COND_OUTLET : null;
            case RFT_OIL_PUMP -> face == s.getValue(FACING).getOpposite() ? dev.bwr.mod.piping.OilLineNetwork.Role.RFT_PUMP_SUCTION
                    : face == s.getValue(FACING) ? dev.bwr.mod.piping.OilLineNetwork.Role.RFT_PUMP_DISCHARGE : null;
            default -> null;
        };
    }

    /** The face of this skid's port of the given role, or null (the tank and the shaft pump have one face per role). */
    public Direction oilFaceOf(BlockState s, dev.bwr.mod.piping.OilLineNetwork.Role role) {
        for (Direction d : Direction.values()) if (oilPortAt(s, d) == role) return d;
        return null;
    }

    /** The AC bus (tank pump, stator pumps): every face but the top and the two flanges. */
    public boolean acFace(BlockState s, Direction side) {
        // The conditioner's motors take FE on every face but its two oil flanges (the back and the front).
        if (kind == Kind.CONDITIONER || kind == Kind.RFT_OIL_PUMP) return side != null && side != s.getValue(FACING) && side != s.getValue(FACING).getOpposite();
        return (kind == Kind.LUBE_OIL || kind == Kind.GEN_COOLING) && side != null && side != Direction.UP && side != coldInFace(s) && side != hotOutFace(s);
    }

    /** The DC bus of the tank's emergency pump: the top. */
    public boolean dcFace(BlockState s, Direction side) { return kind == Kind.LUBE_OIL && side == Direction.UP; }

    // ---- placement

    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        Direction facing = c.getHorizontalDirection().getOpposite();
        if (kind == Kind.SHAFT_PUMP) {
            // Against a generator's free shaft end the coupling (the back) faces the generator.
            for (Direction d : Direction.Plane.HORIZONTAL) {
                var at = c.getClickedPos();
                if (generatorEndAt(c.getLevel(), at, d) != null) { facing = d.getOpposite(); break; }
            }
        }
        if (kind == Kind.OIL_FILTER || kind == Kind.CONDITIONER) {
            // Back to a Main Oil Tank it stands against (the way a housing or a conditioner is bolted on); otherwise facing the player.
            for (Direction d : Direction.Plane.HORIZONTAL) {
                if (tankAt(c.getLevel(), c.getClickedPos().relative(d))) { facing = d.getOpposite(); break; }
            }
        }
        return defaultBlockState().setValue(FACING, facing);
    }

    /** Whether {@code pos} holds a Main Oil Tank (never loads a chunk to look). */
    static boolean tankAt(Level level, BlockPos pos) {
        var s = dev.bwr.mod.world.LoadedWorld.state(level, pos);
        return s != null && s.getBlock() instanceof TurbineAuxBlock b && b.kind == Kind.LUBE_OIL;
    }

    /** The generator whose free shaft end is {@code pos}, looking from {@code pos} towards {@code d}; or null. */
    static PowerModuleBlockEntity generatorEndAt(Level level, BlockPos pos, Direction d) {
        BlockPos np = pos.relative(d);
        var s = dev.bwr.mod.world.LoadedWorld.state(level, np);
        if (s == null || !(s.getBlock() instanceof PowerModuleBlock b) || !b.generator()) return null;
        BlockPos root = b.origin(np, s);
        for (boolean front : new boolean[] {true, false})
            if (b.shaft(root, s, front).relative(b.shaftFace(s, front)).equals(pos) && b.shaftFace(s, front) == d.getOpposite())
                return b.controller(level, np, s) instanceof PowerModuleBlockEntity m ? m : null;
        return null;
    }

    /** The module this skid belongs against, if it is standing against one it may serve. */
    static PowerModuleBlockEntity find(Level level, BlockPos pos, Kind kind) {
        if (kind == Kind.SHAFT_PUMP) {
            for (Direction d : Direction.values())
                if (d.getAxis().isHorizontal() && generatorEndAt(level, pos, d) instanceof PowerModuleBlockEntity m) return m;
            return null;
        }
        // Every position against the skid: its six neighbours (a full-size skid: those of its controller cell first, then of its other cells).
        var own = dev.bwr.mod.world.LoadedWorld.state(level, pos);
        List<BlockPos> around;
        if (own != null && own.getBlock() instanceof TurbineAuxBlock skid) around = skid.touching(pos, own);
        else {
            around = new java.util.ArrayList<>(6);
            for (Direction d : Direction.values()) around.add(pos.relative(d));
        }
        for (BlockPos np : around) {
            var s = dev.bwr.mod.world.LoadedWorld.state(level, np);
            if (s == null || !(s.getBlock() instanceof PowerModuleBlock b)) continue;
            if (kind == Kind.GEN_COOLING && !b.generator()) continue;
            if (b.controller(level, np, s) instanceof PowerModuleBlockEntity m) return m;
        }
        return null;
    }

    /** Attaches the skid at {@code pos} to the module it stands against, if it is not attached already. */
    public static void attach(Level level, BlockPos pos) {
        if (level.isClientSide()) return;
        // Any cell of a full-size skid stands for it: the link is the controller cell's.
        var own = level.getBlockState(pos);
        if (own.getBlock() instanceof TurbineAuxBlock skid) {
            BlockPos root = skid.rootOf(pos, own);
            if (!root.equals(pos)) {
                if (!level.isLoaded(root)) return;
                pos = root;
            }
        }
        if (!(level.getBlockEntity(pos) instanceof TurbineAuxBlockEntity be)) return;
        if (be.kind() == Kind.OIL_FILTER || be.kind() == Kind.CONDITIONER || be.kind() == Kind.RFT_OIL_PUMP) return; // a housing or a conditioner belongs to a tank, not to the train
        if (be.module() != null) return;
        var m = find(level, pos, be.kind());
        if (m != null) { m.attachAux(pos); be.setHost(m.getBlockPos()); }
        else if (be.host() != null && level.isLoaded(be.host())) be.setHost(null);
    }

    /** The block entity does not exist yet in onPlace, so a player's placement attaches here. */
    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        attach(level, pos);
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (state == old) return;
        dev.bwr.mod.piping.OilLineNetwork.changed(level, pos);
        if (kind == Kind.OIL_FILTER && !level.isClientSide() && !old.is(this) && level.getBlockEntity(pos) instanceof TurbineAuxBlockEntity be)
            be.transferRedstone(housingPowered(level, pos, state));
        if (kind == Kind.RFT_OIL_PUMP && !level.isClientSide() && !old.is(this) && level.getBlockEntity(pos) instanceof TurbineAuxBlockEntity be)
            be.rftPumpRedstone(rftPowered(level, pos, state));
    }

    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if (!replacement.is(this) && level.getBlockEntity(pos) instanceof TurbineAuxBlockEntity be) {
            if (be.module() != null) be.module().detachAux(pos);
            if (kind == Kind.OIL_FILTER && !level.isClientSide()) be.dropCartridge();
            if (!level.isClientSide()) be.dropConsumables();
        }
        super.onRemove(state, level, pos, replacement, moving);
        if (!replacement.is(this)) dev.bwr.mod.piping.OilLineNetwork.changed(level, pos);
    }

    /** Whether redstone powers the auxiliary oil pump at {@code pos} (its two-block set asks both of its cells). */
    protected boolean rftPowered(Level level, BlockPos pos, BlockState state) { return level.hasNeighborSignal(pos); }

    /** A train section placed against a skid that was waiting for one picks it up. */
    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos changed, boolean moving) {
        super.neighborChanged(state, level, pos, neighbor, changed, moving);
        attach(level, pos);
        // The housing's transfer valve by redstone: power selects side B, losing it side A; only a change of the power is a command.
        if (kind == Kind.OIL_FILTER && !level.isClientSide() && housingAt(level, pos) instanceof TurbineAuxBlockEntity be)
            be.transferRedstone(housingPowered(level, pos, state));
        // The auxiliary oil pump by redstone: power starts it, losing the power stops it; only a change of the power is a command.
        if (kind == Kind.RFT_OIL_PUMP && !level.isClientSide() && level.getBlockEntity(pos) instanceof TurbineAuxBlockEntity be)
            be.rftPumpRedstone(rftPowered(level, pos, state));
    }

    // ---- use

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        // Right-clicking the housing anywhere opens its screen; the transfer valve is the A/B selector switch there (or redstone, or a computer).
        if (player instanceof ServerPlayer sp) {
            if (kind == Kind.OIL_FILTER) dev.bwr.mod.gui.OilFilterMenu.open(sp, pos);
            else dev.bwr.mod.gui.TurbineAuxMenu.open(sp, pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                                         InteractionHand hand, BlockHitResult hit) {
        if (kind == Kind.OIL_FILTER && OilFilterCartridgeItem.isCartridge(stack)) {
            // A cartridge in hand goes into the side out of service when that is empty (the canister in service is under pressure and is never
            // opened, even when it holds nothing); with that one full the screen is how it is changed.
            if (level.isClientSide()) return ItemInteractionResult.SUCCESS;
            if (!(level.getBlockEntity(pos) instanceof TurbineAuxBlockEntity be)) return ItemInteractionResult.FAIL;
            int off = 1 - be.sideInService();
            if (be.hasCartridge(off)) {
                player.displayClientMessage(BwrText.tr("status.bwr.turbine_aux.filter_in", "The side out of service holds a cartridge already. Open the housing to change it."), true);
                return ItemInteractionResult.CONSUME;
            }
            var one = stack.copyWithCount(1);
            be.cartridgeSlot().insertItem(off, one, false);
            if (!player.getAbilities().instabuild) stack.shrink(1);
            level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.8F, 0.8F);
            return ItemInteractionResult.CONSUME;
        }
        boolean oil = kind == Kind.LUBE_OIL && stack.is(BwrItems.TURBINE_OIL_DRUM.get());
        boolean h2 = kind == Kind.GEN_COOLING && stack.is(BwrItems.HYDROGEN_CYLINDER.get());
        if (!oil && !h2) return super.useItemOn(stack, state, level, pos, player, hand, hit);
        if (level.isClientSide()) return ItemInteractionResult.SUCCESS;
        if (!(level.getBlockEntity(pos) instanceof TurbineAuxBlockEntity be)) return ItemInteractionResult.FAIL;
        // A drum or a cylinder is emptied whole: it is refused unless it fits, so no oil or gas is thrown away.
        boolean fits = oil ? be.oilLitres() + TurbineAuxBlockEntity.OIL_PER_DRUM_L <= dev.bwr.core.turbine.TurbineAux.OIL_TANK_L + 1e-9
                : be.h2Kg() + dev.bwr.core.turbine.TurbineAux.H2_CYLINDER_KG <= dev.bwr.core.turbine.TurbineAux.H2_FULL_KG + 1e-9;
        if (!fits) {
            player.displayClientMessage(BwrText.tr(oil ? "status.bwr.turbine_aux.tank_full" : "status.bwr.turbine_aux.h2_full",
                    oil ? "The tank has no room for a whole drum." : "The casing has no room for a whole cylinder."), true);
            return ItemInteractionResult.CONSUME;
        }
        if (oil) be.addOil(TurbineAuxBlockEntity.OIL_PER_DRUM_L); else be.addHydrogen(dev.bwr.core.turbine.TurbineAux.H2_CYLINDER_KG);
        if (!player.getAbilities().instabuild) stack.shrink(1);
        level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.8F, oil ? 0.7F : 1.4F);
        return ItemInteractionResult.CONSUME;
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {
        switch (kind) {
            case LUBE_OIL -> {
                lines.add(BwrText.tr("tooltip.bwr.main_oil_tank.1", "Set against any section of the shaft train. Holds 20,000 L of turbine oil (right-click with Turbine Oil Drums)."));
                lines.add(BwrText.tr("tooltip.bwr.main_oil_tank.2", "AC auxiliary pump on the side and bottom faces, emergency DC pump on the top face (wire a battery). Cooling water on the two flanges."));
                lines.add(BwrText.tr("tooltip.bwr.main_oil_tank.3", "Lube Oil Pipe ports: discharge on the front, return on the back, suction below (for the shaft pump), fill on top. Piped, it can stand in another room."));
            }
            case CONDITIONER -> {
                lines.add(BwrText.tr("tooltip.bwr.lube_oil_conditioner.1", "A side-stream oil cleanup plant: a centrifuge and a vacuum dehydrator. Bolts on a Main Oil Tank, or draws from its suction outlet and returns to its fill connection over Lube Oil Pipe."));
                lines.add(BwrText.tr("tooltip.bwr.lube_oil_conditioner.2", "Runs on FE (any face but its two flanges) when you start it. With a clean filter cartridge too, a 20,000 L tank's oil lasts about one refuelling cycle."));
            }
            case OIL_FILTER -> {
                lines.add(BwrText.tr("tooltip.bwr.oil_filter_housing.1", "A full-size duplex lube oil filter: its back flange bolts on a Main Oil Tank. Sides A and B, one Oil Filter Cartridge each, a transfer valve (an A/B switch on its screen)."));
                lines.add(BwrText.tr("tooltip.bwr.oil_filter_housing.2", "A clean cartridge makes the tank's oil last ten times as long. With the slot empty, or the cartridge full, the oil goes round it."));
                lines.add(BwrText.tr("tooltip.bwr.oil_filter_housing.3", "Or in-line in a Lube Oil Pipe run on a tank's return line: inlet flange on the back of its bottom middle block, outlet on the front. Right-click an old one-block housing with this item to rebuild it at full size."));
            }
            case RFT_OIL_PUMP -> {
                lines.add(BwrText.tr("tooltip.bwr.rft_aux_oil_pump.1", "The feed pump turbine's AC auxiliary oil pump, a real-size pump set two blocks wide: the pump where you aim, its motor on the left of the front. Lube Oil Pipe on the pump: suction on its back from a Main Oil Tank's suction outlet, discharge on its front to the turbine's oil supply connection (blue)."));
                lines.add(BwrText.tr("tooltip.bwr.rft_aux_oil_pump.2", "Runs on FE (the motor, or any face of the pump but its two flanges) when you start it: screen, redstone, panel or computer, on either block. Stop it once the turbine's own shaft-driven pump carries the bearings."));
            }
            case SHAFT_PUMP -> {
                lines.add(BwrText.tr("tooltip.bwr.shaft_oil_pump", "Bolts on the free shaft end of the generator, coupling toward it. Pumps oil in proportion to shaft speed."));
                lines.add(BwrText.tr("tooltip.bwr.shaft_oil_pump.2", "Lube Oil Pipe ports: suction below (from a tank), discharge on top. With no tank on its train and no suction pipe it delivers nothing."));
            }
            case GEN_COOLING -> {
                lines.add(BwrText.tr("tooltip.bwr.generator_cooling_skid.1", "A full-size stator cooling water unit and hydrogen station on one skid. Set its back row against the generator: aim at the block against it and the skid builds out toward you."));
                lines.add(BwrText.tr("tooltip.bwr.generator_cooling_skid.2", "Stator water pumps (FE on any block of it), a hydrogen charge (Hydrogen Cylinders on any block of it) and coolers: cooling water in at the back flange of its left end, warmed water out at the front flange."));
                lines.add(BwrText.tr("tooltip.bwr.generator_cooling_skid.3", "Without cooling the winding heats with load; nothing trips. Cut the load. Right-click an old one-block skid with this item to rebuild it at full size."));
            }
        }
        super.appendHoverText(stack, context, lines, flag);
    }
}
