package dev.bwr.mod.reactor;

import dev.bwr.mod.text.BwrText;

import dev.bwr.mod.registry.BwrBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The geometry of one assembled reactor, and the rules that decide whether it
 * is assembled at all.
 *
 * <p>Validation runs on neighbour change, never per tick. It is deliberately
 * chatty on failure: {@code SPEC.md} section 3.3 requires that a missing
 * control rod drive names its coordinate, because the error messages are how a
 * player learns the geometry.
 *
 * <h2>Lattice rule</h2>
 * Control rods are cruciform and sit in the gap between four fuel assemblies —
 * one rod per 2x2 bundle group. That rule is self-enforcing: rod count follows
 * core size rather than being configured, which is exactly how a real core is
 * laid out. Compact layout v2 uses four logical bundles per physical drive
 * column plus peripheral fuel; v1 saves retain their original block spacing.
 */
public final class ReactorStructure {

    /** Smallest interior footprint worth calling a reactor. */
    public static final int MIN_INTERIOR = 5;
    /** Largest interior footprint, to bound validation cost. */
    public static final int MAX_INTERIOR = 21;
    /**
     * Minimum interior height: lower plenum, at least two rows of active fuel,
     * and a steam dome deep enough to hold both core spray rings.
     *
     * <p>Eight, not seven, and the extra block is load-bearing. {@code SPEC.md}
     * section 9.4 puts the HPCS sparger ring four blocks above the top of active
     * fuel; {@link #DOME_BLOCKS_ABOVE_ACTIVE_FUEL} therefore has to be at least
     * five for that ring to have anywhere legal to go inside the vessel. With a
     * two-block dome — which is what this was — {@code requiredY(HPCS)} landed
     * one block <i>above the top shell layer</i>, in open air outside the
     * pressure boundary, for every possible vessel size. There was no legal
     * in-vessel position for an HPCS segment at all, so spray ring completeness
     * could never exceed 0.5 and every core spray injection in the plant
     * delivered exactly half its pumped flow, permanently.
     */
    public static final int MIN_INTERIOR_HEIGHT = 8;
    /**
     * Interior rows reserved above the top of active fuel for the steam dome and
     * the two sparger rings: LPCS one block up, HPCS four, and one more above
     * HPCS for the dome proper.
     */
    public static final int DOME_BLOCKS_ABOVE_ACTIVE_FUEL = 5;

    /**
     * How far the interior walk may run vertically before giving up. Vessels are
     * bounded in footprint by {@link #MAX_INTERIOR} but not in height, so this
     * is only a runaway guard.
     */
    private static final int INTERIOR_HEIGHT_GUARD = 64;

    private final BlockPos interiorMin;
    private final BlockPos interiorMax;
    private final List<BlockPos> rodPositions;
    private final List<BlockPos> crdPositions;
    private final List<BlockPos> steamOutletPositions;
    private final List<BlockPos> waterInjectionPositions;
    private final int topOfActiveFuelY;
    private final int assemblyCount;
    private final dev.bwr.core.fuel.CompactCoreLayout compactLayout;
    private double sprayRingCompleteness = 1.0;
    private int releasedShellCells;
    /**
     * How many shell cells of this vessel hold something other than shell: cells the round vessel never touches, which a formed
     * vessel gives up to whatever the player places there ({@link VesselSolid#clear}). Zero for a vessel as built.
     */
    public int releasedShellCells(){return releasedShellCells;}
    private List<BlockPos> internalPumpPositions=List.of();
    public List<BlockPos> internalPumpPositions(){return internalPumpPositions;}
    public int[] driveCells(){return crdPositions.stream().mapToInt(p->(p.getX()-interiorMin.getX())*21+p.getZ()-interiorMin.getZ()).toArray();}

    private ReactorStructure(BlockPos interiorMin, BlockPos interiorMax,
                             List<BlockPos> rodPositions, List<BlockPos> crdPositions,
                             List<BlockPos> steamOutletPositions, List<BlockPos> waterInjectionPositions,
                             int topOfActiveFuelY, int assemblyCount, dev.bwr.core.fuel.CompactCoreLayout compactLayout) {
        this.interiorMin = interiorMin;
        this.interiorMax = interiorMax;
        this.rodPositions = Collections.unmodifiableList(rodPositions);
        this.crdPositions = Collections.unmodifiableList(crdPositions);
        this.steamOutletPositions = Collections.unmodifiableList(steamOutletPositions);
        this.waterInjectionPositions = List.copyOf(waterInjectionPositions);
        this.topOfActiveFuelY = topOfActiveFuelY;
        this.assemblyCount = assemblyCount;
        this.compactLayout = compactLayout;
    }

    public BlockPos interiorMin() {
        return interiorMin;
    }

    public BlockPos interiorMax() {
        return interiorMax;
    }

    /** One entry per control rod, in a stable order that indexes the core's rod arrays. */
    public List<BlockPos> rodPositions() {
        return rodPositions;
    }

    /** The drive beneath each rod, parallel to {@link #rodPositions()}. */
    public List<BlockPos> crdPositions() {
        return crdPositions;
    }

    /**
     * Every RPV main steam nozzle welded into this vessel's shell, in the order
     * the shell walk found them.
     *
     * <p>This is the plant's steam penetration list, and
     * {@link ReactorControllerBlockEntity} walks it once a tick to work out how
     * much steam is leaving. Empty is a perfectly valid answer: a vessel with no
     * nozzles is a sealed one, and sealing a reactor is a thing a player is
     * allowed to do to themselves.
     */
    public List<BlockPos> steamOutletPositions() {
        return steamOutletPositions;
    }

    /** How many RPV steam nozzles this vessel has, however many are open. */
    public List<BlockPos> waterInjectionPositions() { return waterInjectionPositions; }

    public int steamOutletCount() {
        return steamOutletPositions.size();
    }

    public int controlRodCount() {
        return rodPositions.size();
    }

    public int assemblyCount() {
        return assemblyCount;
    }

    /** Whether the drives follow the compact layout (one drive per cell); false for the legacy one drive per 2 x 2. */
    public boolean isCompactLayout() {
        return compactLayout != null;
    }

    public int latticeWidth() {
        return compactLayout == null ? dev.bwr.core.ReactorCore.DEFAULT_LATTICE_WIDTH
                : dev.bwr.core.fuel.CompactCoreLayout.LATTICE_WIDTH;
    }

    public int[] fuelPositions() {
        return compactLayout == null ? dev.bwr.mod.gui.CoreLattice.corePositions(latticeWidth(), assemblyCount)
                : compactLayout.fuelPositions();
    }

    /** Elevation of the top of active fuel, which the sparger rings key off. */
    public int topOfActiveFuelY() {
        return topOfActiveFuelY;
    }

    /** Older plants retain their original build-height rings; both map to the capped core. */
    public int[] spargerHeights(CoreSpraySpargerBlock.Loop loop) {
        return spargerHeights(loop, topOfActiveFuelY, interiorMax.getY() - DOME_BLOCKS_ABOVE_ACTIVE_FUEL);
    }

    private static int[] spargerHeights(CoreSpraySpargerBlock.Loop loop, int top, int legacyTop) {
        int current = CoreSpraySpargerBlock.requiredY(loop, top);
        int legacy = CoreSpraySpargerBlock.requiredY(loop, legacyTop);
        return current == legacy ? new int[]{current} : new int[]{current, legacy};
    }

    /**
     * Fraction of the core spray rings that is actually built, 0..1.
     * Spray capacity scales with this; an incomplete ring degrades rather than
     * invalidating the multiblock.
     */
    public double sprayRingCompleteness() {
        return sprayRingCompleteness;
    }

    /**
     * Which lattice positions each of this vessel's rods shadows, in the same
     * rod numbering {@link #rodPositions()} uses.
     *
     * <p>The rod indices this class hands out are raster order over the
     * interior; the ones {@code RodLatticeMap.centreOutward} invents for itself
     * are distance rank. They are not the same numbering, so the multiblock has
     * to state its own — see {@link RodLatticeMapping} for what goes wrong when
     * it does not, and {@code ReactorControllerBlockEntity.installRodLatticeMap}
     * for where the result is handed to the solver.
     *
     * @param latticeWidth side of the physics lattice, {@code CoreLoading.latticeWidth()}
     */
    public dev.bwr.core.nodal.RodLatticeMap rodLatticeMap(int latticeWidth) {
        if (compactLayout != null) return compactLayout.rodMap();
        int width = interiorMax.getX() - interiorMin.getX() + 1;
        int depth = interiorMax.getZ() - interiorMin.getZ() + 1;
        int[] rodX = new int[rodPositions.size()];
        int[] rodZ = new int[rodPositions.size()];
        for (int i = 0; i < rodPositions.size(); i++) {
            BlockPos rod = rodPositions.get(i);
            rodX[i] = rod.getX() - interiorMin.getX();
            rodZ[i] = rod.getZ() - interiorMin.getZ();
        }
        return RodLatticeMapping.build(width, depth, rodX, rodZ, latticeWidth);
    }

    // -----------------------------------------------------------------
    // Validation
    // -----------------------------------------------------------------

    /**
     * Attempt to assemble a structure around a controller.
     *
     * @return the structure if valid, otherwise null; {@code result} always
     *         carries the reasons either way
     */
    public static ReactorStructure validate(Level level, BlockPos controllerPos,
                                            ValidationResult result) {
        int version = level.getBlockEntity(controllerPos) instanceof ReactorControllerBlockEntity be
                ? be.coreLayoutVersion() : dev.bwr.core.fuel.CompactCoreLayout.VERSION;
        if (version != 1 && version != dev.bwr.core.fuel.CompactCoreLayout.VERSION) {
            result.fail(controllerPos, BwrText.tr(
                    "status.bwr.reactor_structure.unsupported_saved_core_layout_version",
                    "Unsupported saved core layout version: %s",
                    version));
            return null;
        }
        try {
            ReactorStructure found = validateLoaded(level,controllerPos,result,version,null);
            // A vessel that was formed keeps its box: its clear shell cells may since hold the player's own blocks, which the
            // walk from the controller cannot tell from a hole. Look again at the known box, with those cells excused.
            BlockPos[] known = found == null && level.getBlockEntity(controllerPos) instanceof ReactorControllerBlockEntity be ? be.shellHint() : null;
            if (known != null && onShell(controllerPos, known[0], known[1])) {
                ValidationResult again = new ValidationResult();
                found = validateLoaded(level,controllerPos,again,version,known);
                result.replaceWith(again);
            }
            return found;
        }
        catch(dev.bwr.mod.world.LoadedWorld.MissingChunk missing) {
            result.fail(missing.pos, BwrText.tr(
                    "status.bwr.reactor_structure.reactor_validation_is_waiting_for_the_remaining_chunks",
                    "Reactor validation is waiting for the remaining chunks to load."));
            return null;
        }
    }

    /** Whether {@code pos} is a face cell of the shell round this interior. */
    private static boolean onShell(BlockPos pos, BlockPos min, BlockPos max) {
        int out = (pos.getX() == min.getX() - 1 || pos.getX() == max.getX() + 1 ? 1 : 0)
                + (pos.getY() == min.getY() - 1 || pos.getY() == max.getY() + 1 ? 1 : 0)
                + (pos.getZ() == min.getZ() - 1 || pos.getZ() == max.getZ() + 1 ? 1 : 0);
        return out == 1 && pos.getX() >= min.getX() - 1 && pos.getX() <= max.getX() + 1 && pos.getY() >= min.getY() - 1
                && pos.getY() <= max.getY() + 1 && pos.getZ() >= min.getZ() - 1 && pos.getZ() <= max.getZ() + 1;
    }

    /** {@code known}: the interior of the vessel as it was formed (min, max), or null to measure it from the controller. */
    private static ReactorStructure validateLoaded(Level level, BlockPos controllerPos, ValidationResult result, int version, BlockPos[] known) {
        // Walk inward from the controller until we leave the wall, to find the interior.
        BlockPos seed = known != null ? known[0] : findInteriorSeed(level, controllerPos);
        if (seed == null) {
            result.fail(controllerPos, BwrText.tr(
                    "status.bwr.reactor_structure.controller_is_not_mounted_on_a_reactor_vessel",
                    "controller is not mounted on a reactor vessel wall with open space behind it"));
            return null;
        }

        int[] bounds = known != null
                ? new int[]{known[0].getX(), known[0].getY(), known[0].getZ(), known[1].getX(), known[1].getY(), known[1].getZ()}
                : measureInterior(level, seed);
        if (bounds == null) {
            result.fail(seed, BwrText.tr(
                    "status.bwr.reactor_structure.interior_is_not_a_closed_rectangular_volume",
                    "interior is not a closed rectangular volume"));
            return null;
        }
        BlockPos min = new BlockPos(bounds[0], bounds[1], bounds[2]);
        BlockPos max = new BlockPos(bounds[3], bounds[4], bounds[5]);

        int width = max.getX() - min.getX() + 1;
        int depth = max.getZ() - min.getZ() + 1;
        int height = max.getY() - min.getY() + 1;

        if (width < MIN_INTERIOR || depth < MIN_INTERIOR) {
            result.fail(min, BwrText.tr(
                    "status.bwr.reactor_structure.interior_footprint_x_is_smaller_than_the_minimum",
                    "interior footprint %sx%s is smaller than the minimum %sx%s",
                    width,
                    depth,
                    MIN_INTERIOR,
                    MIN_INTERIOR));
            return null;
        }
        if (width > MAX_INTERIOR || depth > MAX_INTERIOR) {
            result.fail(min, BwrText.tr(
                    "status.bwr.reactor_structure.interior_footprint_x_exceeds_the_maximum_x",
                    "interior footprint %sx%s exceeds the maximum %sx%s",
                    width,
                    depth,
                    MAX_INTERIOR,
                    MAX_INTERIOR));
            return null;
        }
        if (height < MIN_INTERIOR_HEIGHT) {
            result.fail(min, BwrText.tr(
                    "status.bwr.reactor_structure.interior_height_is_below_the_minimum_a_vessel",
                    "interior height %s is below the minimum %s; a vessel needs lower plenum, active fuel and a steam dome deep enough for both core spray rings",
                    height,
                    MIN_INTERIOR_HEIGHT));
            return null;
        }

        int controllers=0;
        // Counted by chunk section (BlockScan: a section whose palette has no controller is never read cell by cell). A box
        // with a chunk that is not completely available takes the old block-by-block walk, which reports the missing chunk.
        int[] counted={0};
        var controllerBlock=BwrBlocks.REACTOR_CONTROLLER.get();
        boolean whole=dev.bwr.mod.world.BlockScan.scan(level,min.offset(-1,-1,-1),max.offset(1,1,1),
                st->st.is(controllerBlock),(at,st)->{counted[0]++;return true;});
        if(whole) controllers=counted[0];
        else for(BlockPos p:BlockPos.betweenClosed(min.offset(-1,-1,-1),max.offset(1,1,1))) {
            if(dev.bwr.mod.world.LoadedWorld.block(level,p).is(BwrBlocks.REACTOR_CONTROLLER.get())) controllers++;
        }
        if(controllers!=1) {
            result.fail(controllerPos, BwrText.tr(
                    "status.bwr.reactor_structure.a_reactor_vessel_must_contain_exactly_one_controller",
                    "A reactor vessel must contain exactly one controller; found %s.",
                    controllers));
            return null;
        }

        // Shell must be closed all the way round. The same walk is the only
        // pass that visits every wall block, so it is also where the vessel's
        // steam penetrations are picked up.
        List<BlockPos> steamOutlets = new ArrayList<>();
        List<BlockPos> waterPorts = new ArrayList<>();
        int released = checkShellClosed(level, min, max, steamOutlets, waterPorts, result,
                known == null ? null : VesselSolid.clearCells(min.offset(-1, -1, -1), max.offset(1, 1, 1)));
        if (result.hasEnoughFailures()) {
            return null;
        }
        reportSteamOutlets(level, steamOutlets, result);

        // Active fuel occupies the middle of the vessel; the dome is above it,
        // and the dome has to be deep enough to hold both sparger rings —
        // see DOME_BLOCKS_ABOVE_ACTIVE_FUEL.
        int activeFuelBottomY = min.getY() + 1;
        int activeFuelTopY = VesselInternalsGeometry.constructionFuelTop(min, max);
        if (activeFuelTopY <= activeFuelBottomY) {
            result.fail(min, BwrText.tr(
                    "status.bwr.reactor_structure.no_room_for_active_fuel_between_the_lower",
                    "no room for active fuel between the lower plenum and the steam dome"));
            return null;
        }

        // Rod lattice: one rod per 2x2 assembly group, offset one in from the wall.
        List<BlockPos> rods = new ArrayList<>();
        List<BlockPos> crds = new ArrayList<>();
        var internalPumps=InternalPumpMounts.inspect(level,min,max,version,result);
        if(!result.isValid())return null;
        var compact = version == 1 ? null : new dev.bwr.core.fuel.CompactCoreLayout(width, depth,!internalPumps.roots().isEmpty());
        var driveCells = new java.util.HashSet<Integer>();
        if (compact != null) for (var drive : compact.drives()) driveCells.add(drive.x()*depth + drive.z());
        int assemblies = compact == null ? width*depth : compact.assemblyCount();
        for (int x = min.getX(); x <= max.getX(); x++) {
            for (int z = min.getZ(); z <= max.getZ(); z++) {
                boolean rodHere = compact == null
                        ? ((x - min.getX()) % 2 == 1) && ((z - min.getZ()) % 2 == 1)
                        : driveCells.contains((x-min.getX())*depth + z-min.getZ());
                if (!rodHere) {
                    continue;
                }
                BlockPos rod = new BlockPos(x, activeFuelBottomY, z);
                // Rods enter from the bottom, so the drive sits directly beneath
                // the vessel floor under its own rod.
                BlockPos crd = new BlockPos(x, min.getY() - 2, z);
                rods.add(rod);
                crds.add(crd);

                BlockState driveState = dev.bwr.mod.world.LoadedWorld.block(level, crd);
                if (!driveState.is(BwrBlocks.CONTROL_ROD_DRIVE.get())) {
                    if (!result.hasEnoughFailures()) {
                        result.fail(crd, BwrText.tr(
                                "status.bwr.reactor_structure.missing_control_rod_drive_for_the_rod_at",
                                "missing control rod drive for the rod at %s, %s; every rod needs its own drive beneath it",
                                x,
                                z));
                    }
                }
            }
        }

        if (rods.isEmpty()) {
            result.fail(min, BwrText.tr(
                    "status.bwr.reactor_structure.interior_is_too_small_to_place_any_control",
                    "interior is too small to place any control rods"));
            return null;
        }
        if (!result.isValid()) {
            return null;
        }

        // Spargers, and then one more validity check before anything is built.
        // checkSpargerRings raises hard failures — a segment at the wrong
        // elevation, or set to the wrong loop for the elevation it is at — but
        // it used to run after the last isValid() check, so those failures were
        // recorded and then discarded. The reactor formed anyway and the
        // controller printed "Reactor formed: ..." three lines above
        // "FAULT: sparger segment is at the wrong elevation", which teaches the
        // player that a fault is something they can disregard.
        double ringCompleteness =
                checkSpargerRings(level, min, max, activeFuelTopY, result);
        if (!result.isValid()) {
            return null;
        }

        ReactorStructure structure =
                new ReactorStructure(min, max, rods, crds, steamOutlets, waterPorts, activeFuelTopY, assemblies, compact);
        structure.sprayRingCompleteness = ringCompleteness;
        structure.internalPumpPositions=internalPumps.roots();
        structure.releasedShellCells=released;
        return structure;
    }

    /**
     * Find an open block adjacent to the controller that is genuinely inside the
     * vessel.
     *
     * <p>"Not shell" is not the same as "inside", and taking the first
     * not-shell neighbour meant three of the six mountings seeded validation
     * <b>outside</b> the plant. {@code Direction.values()} is declared DOWN, UP,
     * NORTH, SOUTH, WEST, EAST, so whenever the interior lay EAST, SOUTH or UP
     * of the controller — a controller on the west wall, on the north wall, or
     * in the bottom shell face — the exterior neighbour was tested first and
     * won. The interior walk then ran away through open air until its runaway
     * guard stopped it and the plant was rejected with "interior is not a closed
     * rectangular volume". A correct 7x7x7 vessel formed with the controller on
     * the east wall and refused to form with it on the west, with nothing in the
     * message to say why.
     *
     * <p>So a candidate has to prove it is enclosed: a ray in each of the six
     * directions must reach shell before it runs out. That is true of any block
     * inside a closed vessel and false of the air, stone or machinery on the
     * outside face of the wall, and it also rejects the outer corner that a
     * controller in the top or bottom row of a face has as its UP or DOWN
     * neighbour — {@code checkShellClosed} deliberately does not require outer
     * corners to be shell, so that corner is frequently open.
     */
    private static BlockPos findInteriorSeed(Level level, BlockPos controllerPos) {
        dev.bwr.mod.world.LoadedWorld.MissingChunk unavailable=null;
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
            BlockPos candidate=controllerPos.relative(d);
            try {
                if(isInteriorBlock(level,candidate) && isEnclosed(level,candidate)) return candidate;
            } catch(dev.bwr.mod.world.LoadedWorld.MissingChunk missing) { unavailable=missing; }
        }
        if(unavailable!=null) throw unavailable;
        return null;
    }

    /** True when shell is reachable from here in all six directions. */
    private static boolean isEnclosed(Level level, BlockPos pos) {
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
            int limit = d.getAxis().isVertical() ? INTERIOR_HEIGHT_GUARD : MAX_INTERIOR + 1;
            boolean hitShell = false;
            BlockPos.MutableBlockPos cursor = pos.mutable();
            for (int i = 0; i < limit; i++) {
                cursor.move(d);
                if (!isInteriorBlock(level, cursor)) {
                    hitShell = true;
                    break;
                }
            }
            if (!hitShell) {
                return false;
            }
        }
        return true;
    }

    /**
     * Interior space is anything that is not part of the wall itself.
     *
     * <p>The list here is shorter than {@link #isShell} on purpose and the two
     * are not complements. A sparger segment is legal shell where the ring meets
     * the wall and is also legal <i>inside</i> the vessel, where most of the ring
     * lives, so it has to read as open space; the same is true of a tube or a
     * jet pump in the downcomer. The blocks named below are the ones that can
     * only ever be wall, and naming one here is what stops
     * {@link #measureInterior} walking straight through it and out of the plant.
     *
     * <p>An RPV steam nozzle belongs on that shorter list. It is a hole in the
     * vessel with a valve in it, never a thing standing in the water, and a
     * nozzle sitting on the seed block's ray would otherwise be counted as
     * interior — sending the interior walk out through the wall until its
     * runaway guard stopped it and the plant was rejected as "not a closed
     * rectangular volume". Which is precisely the failure mode
     * {@link #findInteriorSeed} was written to kill.
     */
    private static boolean isInteriorBlock(Level level, BlockPos pos) {
        BlockState s = dev.bwr.mod.world.LoadedWorld.block(level, pos);
        return !s.is(BwrBlocks.REACTOR_VESSEL.get())
                && !s.is(BwrBlocks.REACTOR_CONTROLLER.get())
                && !(s.is(BwrBlocks.RIP_PUMP.get()) && s.getValue(dev.bwr.mod.eccs.PumpAssemblyBlock.CELL)/4==3)
                && !s.is(BwrBlocks.RPV_STEAM_OUTLET.get())
                && !(s.getBlock() instanceof RpvWaterInjectionPortBlock);
    }

    /**
     * Expand from a seed to the largest axis-aligned box of interior space.
     * Returns {minX, minY, minZ, maxX, maxY, maxZ}, or null if it runs away.
     *
     * <p>One cursor for all six rays. Nothing here keeps a position past the
     * test it was made for — the answer is six {@code int}s — so there is no
     * reason to allocate one per step. See {@link #checkShellClosed} for the
     * rule that governs when a cursor may and may not be used.
     */
    private static int[] measureInterior(Level level, BlockPos seed) {
        int minX = seed.getX();
        int maxX = seed.getX();
        int minY = seed.getY();
        int maxY = seed.getY();
        int minZ = seed.getZ();
        int maxZ = seed.getZ();

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int guard = MAX_INTERIOR + 4;
        while (isInteriorBlock(level, cursor.set(minX - 1, seed.getY(), seed.getZ()))
                && seed.getX() - minX < guard) {
            minX--;
        }
        while (isInteriorBlock(level, cursor.set(maxX + 1, seed.getY(), seed.getZ()))
                && maxX - seed.getX() < guard) {
            maxX++;
        }
        while (isInteriorBlock(level, cursor.set(seed.getX(), seed.getY(), minZ - 1))
                && seed.getZ() - minZ < guard) {
            minZ--;
        }
        while (isInteriorBlock(level, cursor.set(seed.getX(), seed.getY(), maxZ + 1))
                && maxZ - seed.getZ() < guard) {
            maxZ++;
        }
        while (isInteriorBlock(level, cursor.set(seed.getX(), minY - 1, seed.getZ()))
                && seed.getY() - minY < INTERIOR_HEIGHT_GUARD) {
            minY--;
        }
        while (isInteriorBlock(level, cursor.set(seed.getX(), maxY + 1, seed.getZ()))
                && maxY - seed.getY() < INTERIOR_HEIGHT_GUARD) {
            maxY++;
        }

        if (maxX - minX + 1 > MAX_INTERIOR || maxZ - minZ + 1 > MAX_INTERIOR) {
            return null;
        }
        return new int[]{minX, minY, minZ, maxX, maxY, maxZ};
    }

    /**
     * Every block of the six faces surrounding the interior must be shell.
     *
     * @param steamOutlets collects every RPV steam nozzle found in the wall, in
     *                     walk order. This pass is the only one that visits the
     *                     whole shell, so gathering them here costs nothing;
     *                     doing it in a second sweep would double a scan that is
     *                     already bounded by the 21x21x21 maximum interior.
     *
     * <h2>One cursor, and the rule for using it</h2>
     * The walk carries a single {@link BlockPos.MutableBlockPos} instead of
     * allocating a position per block. The sweep runs on the controller's
     * five-second revalidation timer as well as on every neighbour change, so the
     * allocating form produced a couple of thousand short-lived {@code BlockPos}
     * per pass per reactor, for ever, on a plant where nothing was changing.
     *
     * <p><b>A cursor may never be handed to anything that keeps it.</b> The one
     * position that outlives this loop is a nozzle going into {@code steamOutlets}
     * — that list becomes {@link #steamOutletPositions()} and the controller walks
     * it once a tick — so it is copied with {@code immutable()} on the way in, as
     * it always was. {@link ValidationResult#fail(BlockPos, String)} makes the
     * same copy for itself, because the problems it records outlive the walk too.
     */
    private static int checkShellClosed(Level level, BlockPos min, BlockPos max,
                                         List<BlockPos> steamOutlets, List<BlockPos> waterPorts,
                                         ValidationResult result, java.util.function.Predicate<BlockPos> clear) {
        int released = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = min.getX() - 1; x <= max.getX() + 1; x++) {
            for (int y = min.getY() - 1; y <= max.getY() + 1; y++) {
                for (int z = min.getZ() - 1; z <= max.getZ() + 1; z++) {
                    boolean insideX = x >= min.getX() && x <= max.getX();
                    boolean insideY = y >= min.getY() && y <= max.getY();
                    boolean insideZ = z >= min.getZ() && z <= max.getZ();
                    if (insideX && insideY && insideZ) {
                        continue; // interior
                    }
                    // Only the six faces, not the outer corners.
                    int outside = (insideX ? 0 : 1) + (insideY ? 0 : 1) + (insideZ ? 0 : 1);
                    if (outside != 1) {
                        continue;
                    }
                    p.set(x, y, z);
                    // Fetched once and asked twice. isShell used to take the
                    // position and look the state up for itself, and then the
                    // nozzle test looked the same state up again, which is two
                    // chunk lookups per shell block for one question about one
                    // block.
                    BlockState state = dev.bwr.mod.world.LoadedWorld.block(level, p);
                    if (!isShell(state)) {
                        // a clear cell is excused only while it holds the player's own block: an empty one is a hole, as ever
                        if (clear != null && !state.isAir() && clear.test(p)) {
                            released++;
                            continue;
                        }
                        if (result.hasEnoughFailures()) {
                            return released;
                        }
                        result.fail(p, BwrText.tr("status.bwr.reactor_structure.gap_in_the_reactor_vessel_shell", "gap in the reactor vessel shell"));
                        continue;
                    }
                    if (state.getBlock() instanceof RpvWaterInjectionPortBlock) waterPorts.add(p.immutable());
                    if (state.is(BwrBlocks.RPV_STEAM_OUTLET.get())) {
                        steamOutlets.add(p.immutable());
                    }
                }
            }
        }
        return released;
    }

    /**
     * Say what the vessel's steam penetrations amount to.
     *
     * <p>Both of these are degradations rather than failures, and neither is a
     * judgement about whether the plant should be run. A sealed vessel is a
     * legal vessel — it simply has nowhere for its steam to go, which the player
     * will discover as pressure — and a nozzle with no pipe on it is a legal
     * nozzle that passes nothing, exactly as a relief valve venting into air is
     * a legal valve that suppresses nothing. Both are reported because a number
     * a player cannot see is a number they cannot act on, and the controller's
     * status text is where they are already looking.
     */
    private static void reportSteamOutlets(Level level, List<BlockPos> steamOutlets,
                                           ValidationResult result) {
        if (steamOutlets.isEmpty()) {
            result.degrade(BwrText.tr(
                    "status.bwr.reactor_structure.no_rpv_steam_outlet_in_the_vessel_shell",
                    "no RPV steam outlet in the vessel shell; the only steam paths off this vessel are the relief valves and a turbine steam outlet drawing on the vessel directly. %s nozzles pass rated steam flow, and a turbine steam outlet piped back to one takes its steam through it instead of separately",
                    RpvSteamOutletBlockEntity.MAIN_STEAM_LINES));
            return;
        }
        int unconnected = 0;
        BlockPos first = null;
        for (BlockPos p : steamOutlets) {
            if (!RpvSteamOutletBlockEntity.steamLineAttached(level, p)) {
                unconnected++;
                if (first == null) {
                    first = p;
                }
            }
        }
        if (unconnected > 0) {
            result.degrade(first, BwrText.tr(
                    "status.bwr.reactor_structure.of_rpv_steam_outlet_s_have_no_main",
                    "%s of %s RPV steam outlet(s) have no main steam line welded to any face and pass nothing; the first is",
                    unconnected,
                    steamOutlets.size()));
        }
    }

    /**
     * Blocks that count as pressure boundary when they appear in one of the six
     * faces around the interior.
     *
     * <h2>Why the RPV steam outlet is on this list</h2>
     * It was not, and until the first playtest neither was anything else that
     * carries steam out: the list was vessel, controller, sparger, tube,
     * recirculation pump and jet pump, and a player who put a turbine steam
     * outlet in the wall — the obvious thing to try — got "gap in the reactor
     * vessel shell" and a plant that would not form. There was no penetration
     * for steam anywhere in the multiblock, which is exactly what the playtest
     * reported: "there's no way to get steam out of the reactor".
     *
     * <p>The turbine steam outlet is deliberately still <b>not</b> on this list.
     * It is the Mekanism boundary at the far end of the steam line (SPEC section
     * 13) and it documents itself as a satellite that never invalidates the
     * multiblock; welding it into the vessel wall would collapse the whole main
     * steam line out of existence and make a lie of its own javadoc. What goes
     * in the wall is {@link RpvSteamOutletBlock}, the nozzle, and the line runs
     * from there.
     *
     * @param s the state already read at the position being tested; the caller
     *          has it in hand and reading it again would double the block lookups
     *          of the shell walk
     */
    private static boolean isShell(BlockState s) {
        return s.is(BwrBlocks.REACTOR_VESSEL.get())
                || s.is(BwrBlocks.REACTOR_CONTROLLER.get())
                || s.is(BwrBlocks.CORE_SPRAY_SPARGER.get())
                || s.is(BwrBlocks.PRESSURISED_TUBE.get())
                || s.is(BwrBlocks.HIGH_PRESSURE_WATER_PIPE.get())
                || s.is(BwrBlocks.RECIRCULATION_PUMP.get())
                || (s.is(BwrBlocks.JET_PUMP.get()) && !s.getValue(dev.bwr.mod.eccs.PumpAssemblyBlock.ASSEMBLED))
                || (s.is(BwrBlocks.RIP_PUMP.get()) && s.getValue(dev.bwr.mod.eccs.PumpAssemblyBlock.CELL)/4>=3)
                || s.is(BwrBlocks.RPV_STEAM_OUTLET.get())
                || (s.getBlock() instanceof RpvWaterInjectionPortBlock);
    }

    /**
     * Check the two sparger rings. Missing segments degrade spray capacity in
     * proportion; a segment at the wrong elevation is a hard failure, because
     * that one is a build mistake worth teaching rather than battle damage.
     *
     * <p>Both passes walk on one shared cursor. The second of them visits the
     * <b>whole interior</b> — 21x21x21 is 9,261 positions on a maximum vessel —
     * and it ran on every five-second revalidation of every loaded reactor, so it
     * was by a wide margin the largest source of short-lived allocation in the
     * mod. Nothing here retains a position: the only one that escapes is the
     * argument to {@code result.fail}, and {@link ValidationResult} copies that
     * for itself. See {@link #checkShellClosed} for the rule.
     *
     * @return ring completeness across both loops, 0..1
     */
    private static double checkSpargerRings(Level level, BlockPos min, BlockPos max,
                                            int topOfActiveFuelY, ValidationResult result) {
        int present = 0;
        int expected = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();

        for (CoreSpraySpargerBlock.Loop loop : CoreSpraySpargerBlock.Loop.values()) {
            int[] heights = spargerHeights(loop, topOfActiveFuelY, max.getY() - DOME_BLOCKS_ABOVE_ACTIVE_FUEL);
            int loopPresent = 0;
            int loopExpected = 0;

            for (int x = min.getX(); x <= max.getX(); x++) {
                for (int z = min.getZ(); z <= max.getZ(); z++) {
                    boolean perimeter = x == min.getX() || x == max.getX()
                            || z == min.getZ() || z == max.getZ();
                    if (!perimeter) {
                        continue;
                    }
                    loopExpected++;
                    // The segment has to belong to the loop being counted, not
                    // merely be a sparger. Counting any sparger at the right
                    // elevation let a ring of LPCS segments sitting at the HPCS
                    // elevation report the HPCS loop as complete, so the plant
                    // claimed spray capacity it did not have.
                    for (int y : heights) {
                        BlockState s = dev.bwr.mod.world.LoadedWorld.block(level, p.set(x, y, z));
                        if (s.is(BwrBlocks.CORE_SPRAY_SPARGER.get())
                                && s.getValue(CoreSpraySpargerBlock.LOOP) == loop) {
                            loopPresent++;
                            break; // A duplicated old/new segment cannot double the loop's flow.
                        }
                    }
                }
            }

            present += loopPresent;
            expected += loopExpected;

            if (loopPresent == 0) {
                result.degrade(BwrText.tr(
                        "status.bwr.reactor_structure.no_sparger_ring_built_that_loop_delivers_no",
                        "no %s sparger ring built; that loop delivers no core spray",
                        loop.getSerializedName().toUpperCase(java.util.Locale.ROOT)));
            } else if (loopPresent < loopExpected) {
                result.degrade(BwrText.tr(
                        "status.bwr.reactor_structure.the_sparger_ring_is_complete_so_it_sprays",
                        "the %s sparger ring is %s/%s complete, so it sprays at %s%% of capacity",
                        loop.getSerializedName().toUpperCase(java.util.Locale.ROOT),
                        loopPresent,
                        loopExpected,
                        Math.round(100.0 * loopPresent / loopExpected)));
            }
        }

        // A segment at the wrong height is a build error, and worth saying so.
        int hpcsY = CoreSpraySpargerBlock.requiredY(CoreSpraySpargerBlock.Loop.HPCS, topOfActiveFuelY);
        int lpcsY = CoreSpraySpargerBlock.requiredY(CoreSpraySpargerBlock.Loop.LPCS, topOfActiveFuelY);
        for (int x = min.getX(); x <= max.getX(); x++) {
            for (int z = min.getZ(); z <= max.getZ(); z++) {
                for (int y = min.getY(); y <= max.getY(); y++) {
                    BlockState s = dev.bwr.mod.world.LoadedWorld.block(level, p.set(x, y, z));
                    if (!s.is(BwrBlocks.CORE_SPRAY_SPARGER.get())) {
                        continue;
                    }
                    boolean valid = false;
                    for (int allowed : spargerHeights(s.getValue(CoreSpraySpargerBlock.LOOP), topOfActiveFuelY,
                            max.getY() - DOME_BLOCKS_ABOVE_ACTIVE_FUEL)) valid |= y == allowed;
                    if (!valid) {
                        if (!result.hasEnoughFailures()) {
                            result.fail(p, BwrText.tr(
                                    "status.bwr.reactor_structure.sparger_segment_is_at_the_wrong_elevation_hpcs",
                                    "sparger segment is at the wrong elevation; HPCS belongs at y=%s (4 above top of active fuel) and LPCS at y=%s (1 above)",
                                    hpcsY,
                                    lpcsY));
                        }
                    }
                }
            }
        }

        return expected == 0 ? 0.0 : (double) present / expected;
    }
}
