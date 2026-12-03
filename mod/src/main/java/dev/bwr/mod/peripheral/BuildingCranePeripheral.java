package dev.bwr.mod.peripheral;

import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import dev.bwr.core.refuelling.BridgeMotion;
import dev.bwr.mod.reactor.ReactorControllerBlockEntity;
import dev.bwr.mod.reactor.VesselInternal;
import dev.bwr.mod.reactor.VesselState;
import dev.bwr.mod.refuelling.BridgeSite;
import dev.bwr.mod.refuelling.BuildingCraneBlockEntity;
import dev.bwr.mod.text.BwrText;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * CC:Tweaked peripheral for the reactor building crane console: queue the head's lift or return, queue the dryer's or the separator
 * assembly's, read what the crane is doing, stop it, resume it. Nothing moves unless the program says so; a halt waits for
 * {@code resume()} or {@code abort()}. Every method runs on the server thread. Lifts return {@code ok} and, when nothing was
 * queued, the reason.
 */
public class BuildingCranePeripheral implements IPeripheral {

    private final BuildingCraneBlockEntity be;

    public BuildingCranePeripheral(BuildingCraneBlockEntity be) {
        this.be = be;
    }

    @Override
    public String getType() {
        return "bwr_building_crane";
    }

    @Override
    public boolean equals(@Nullable IPeripheral other) {
        return other instanceof BuildingCranePeripheral p && p.be == this.be;
    }

    @Override
    public Object getTarget() {
        return be;
    }

    private static Map<String, Object> result(boolean ok, @Nullable Component why) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ok", ok);
        if (why != null) {
            m.put("message", BwrText.english(why));
        }
        return m;
    }

    private static Map<String, Object> point(@Nullable BridgeMotion.Point p) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (p != null) {
            m.put("x", p.x());
            m.put("y", p.y());
            m.put("z", p.z());
        }
        return m;
    }

    private static VesselInternal internal(String name) throws LuaException {
        var which = VesselInternal.byId(name);
        if (which == null) {
            throw new LuaException("expected \"dryer\" or \"separator\"");
        }
        return which;
    }

    @LuaFunction(mainThread = true)
    public final Map<String, Object> getStatus() {
        Map<String, Object> m = new LinkedHashMap<>();
        BridgeSite site = be.refreshSite();
        m.put("ready", site != null && site.ok());
        if (site != null && !site.ok()) {
            m.put("problem", BwrText.english(site.problem));
        }
        m.put("phase", be.phase().name().toLowerCase(Locale.ROOT));
        m.put("busy", be.busy());
        m.put("halted", be.phase() == BridgeMotion.Phase.HALTED);
        m.put("progress", be.progress());
        m.put("secondsLeftInPhase", be.phaseTicksLeft() / 20.0);
        m.put("queued", be.queued());
        m.put("holding", be.holding());
        m.put("carried", be.carriedSummary());
        m.put("hook", point(be.tip()));
        m.put("plugsLaid", be.plugsLaid());
        var load = be.carriedTurbine();
        m.put("turbineLoad", load.isEmpty() ? "" : dev.bwr.mod.power.TurbineLoadItem.isHood(load) ? "hood" : dev.bwr.mod.power.TurbineLoadItem.isGoodSection(load) ? "blade_section" : "damaged_blade_section");
        if (!load.isEmpty()) {
            m.put("turbineLoadMassT", dev.bwr.mod.power.TurbineLoadItem.massT(load));
        }
        var next = be.plugPreview();
        if (next != null) {
            m.put("plugNext", previewMap(next));
        }
        m.put("gatesLaid", be.gateLift().laid().size());
        var gate = be.gatePreview();
        if (gate != null) {
            Map<String, Object> g = new LinkedHashMap<>();
            g.put("blocks", gate.blocks());
            g.put("massT", gate.massT());
            g.put("rigged", gate.rigged());
            g.put("overCapacity", gate.over());
            g.put("headM", gate.headM());
            g.put("onHook", gate.carried());
            g.put("x", gate.bottom().getX());
            g.put("y", gate.bottom().getY());
            g.put("z", gate.bottom().getZ());
            m.put("gateNext", g);
        }
        if (be.haltMessage() != null) {
            m.put("haltReason", BwrText.english(be.haltMessage()));
        }
        if (site != null && site.ok()) {
            ReactorControllerBlockEntity r = site.reactor(be.getLevel());
            m.put("reactorFound", r != null);
            if (r != null) {
                m.put("headOff", r.vesselState() == VesselState.REFUELING);
                m.put("studsTensioned", r.studsTensioned());
                m.put("studTotal", r.studTotal());
                m.put("dryerInstalled", r.internalInstalled(VesselInternal.DRYER));
                m.put("separatorInstalled", r.internalInstalled(VesselInternal.SEPARATOR));
            }
        }
        if (be.currentMove() != null) {
            m.put("from", be.currentMove().from().describe());
            m.put("to", be.currentMove().to().describe());
        }
        return m;
    }

    /** Queue lifting the vessel head, slung on the strongback, onto the nearest free head stand. Refused while any closure stud is tensioned. */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> queueHeadOut() {
        Component why = be.queueHead(true);
        return result(why == null, why);
    }

    /** Queue setting the head back on the vessel flange from the stand that holds it (or from where it lies, in an older world). */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> queueHeadIn() {
        Component why = be.queueHead(false);
        return result(why == null, why);
    }

    /** Queue lifting the steam dryer ("dryer") or the separator assembly ("separator") out of the open, flooded vessel to the nearest free equipment pad. */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> queueInternalOut(String name) throws LuaException {
        Component why = be.queueInternal(internal(name), true);
        return result(why == null, why);
    }

    /** Queue setting the steam dryer or the separator assembly back into the vessel from the pad that holds it. */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> queueInternalIn(String name) throws LuaException {
        Component why = be.queueInternal(internal(name), false);
        return result(why == null, why);
    }

    private static Map<String, Object> previewMap(BuildingCraneBlockEntity.PlugPreview p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("blocks", p.blocks());
        m.put("anchors", p.anchors());
        m.put("massT", p.massT());
        m.put("ratedT", dev.bwr.core.refuelling.PlugLift.RATED_CAPACITY_T);
        m.put("rigged", p.rigged());
        m.put("overCapacity", p.over());
        m.put("onHook", p.carried());
        m.put("x", p.min().getX());
        m.put("y", p.min().getY());
        m.put("z", p.min().getZ());
        return m;
    }

    /**
     * Every shield plug section in the crane's reach that has a crane anchor, nearest the well first: its minimum corner, blocks, anchors, mass in
     * tonnes against the rated load, and whether PLUG OFF would take it (four anchors, under the rating). Nothing moves.
     */
    @LuaFunction(mainThread = true)
    public final java.util.List<Map<String, Object>> getPlugSections() {
        be.refreshSite();
        java.util.List<Map<String, Object>> out = new java.util.ArrayList<>();
        for (var s : be.plugSections()) {
            out.add(previewMap(new BuildingCraneBlockEntity.PlugPreview(s.blockCount(), s.anchors().size(), s.massT(), s.rigged(),
                    dev.bwr.core.refuelling.PlugLift.overCapacity(s.massT()), false, s.min())));
        }
        return out;
    }

    /**
     * Queue lifting a shield plug section off the plug and setting it down on the nearest clear spot of the refuel floor. With no argument the section
     * nearest the well that has its four crane anchors; with the position of one of its anchors (x, y, z), the section that anchor is on.
     */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> queuePlugOff(Optional<Double> x, Optional<Double> y, Optional<Double> z) throws LuaException {
        if (x.isPresent() != y.isPresent() || y.isPresent() != z.isPresent()) {
            throw new LuaException("expected no arguments, or the x, y and z of a crane anchor");
        }
        BlockPos anchor = x.isPresent() ? BlockPos.containing(x.get(), y.get(), z.get()) : null;
        Component why = be.queuePlug(true, anchor);
        return result(why == null, why);
    }

    /** Queue setting the shield plug section that was last laid down back exactly where it came from. */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> queuePlugOn() {
        Component why = be.queuePlug(false, null);
        return result(why == null, why);
    }

    // ---- the turbine hall (TURBINE-MAINTENANCE.md)

    @Nullable
    private static BlockPos at(Optional<Double> x, Optional<Double> y, Optional<Double> z) throws LuaException {
        if (x.isPresent() != y.isPresent() || y.isPresent() != z.isPresent()) {
            throw new LuaException("expected no arguments, or the x, y and z of a block of an LP turbine section");
        }
        return x.isPresent() ? BlockPos.containing(x.get(), y.get(), z.get()) : null;
    }

    /** COVER OFF: the hood of the LP turbine with a block at x, y, z (or the nearest under the crane) to a free casing laydown stand. */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> queueCoverOff(Optional<Double> x, Optional<Double> y, Optional<Double> z) throws LuaException {
        Component why = be.queueCover(true, at(x, y, z));
        return result(why == null, why);
    }

    /** COVER ON: a hood from a casing laydown stand back onto the open LP turbine at x, y, z (or the nearest open one). */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> queueCoverOn(Optional<Double> x, Optional<Double> y, Optional<Double> z) throws LuaException {
        Component why = be.queueCover(false, at(x, y, z));
        return result(why == null, why);
    }

    /** BLADES OUT: the worst blade section of the open LP turbine at x, y, z (or the nearest) to a free saddle of a blade stand. */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> queueBladesOut(Optional<Double> x, Optional<Double> y, Optional<Double> z) throws LuaException {
        Component why = be.queueBlades(true, at(x, y, z));
        return result(why == null, why);
    }

    /** BLADES IN: a spare blade section from a blade stand into the empty flow of the open LP turbine at x, y, z (or the nearest). */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> queueBladesIn(Optional<Double> x, Optional<Double> y, Optional<Double> z) throws LuaException {
        Component why = be.queueBlades(false, at(x, y, z));
        return result(why == null, why);
    }

    /** The LP turbine sections under the crane, nearest the hook first: position, cover, blade sections, and whether the casing may be worked now (and why not). */
    @LuaFunction(mainThread = true)
    public final java.util.List<Map<String, Object>> getTurbineSections() {
        be.refreshSite();
        return be.turbineSections();
    }

    /**
     * Every canal gate in the crane's reach (in a canal or laid down): its bottom block, blocks, mass in tonnes, whether its lifting eyes are clear, whether it
     * stands on a laydown stand, and the water it holds back (m; it is pulled only within 0.3 m). Nothing moves.
     */
    @LuaFunction(mainThread = true)
    public final java.util.List<Map<String, Object>> getGates() {
        be.refreshSite();
        java.util.List<Map<String, Object>> out = new java.util.ArrayList<>();
        for (var g : be.canalGates()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("x", g.bottom().getX());
            m.put("y", g.bottom().getY());
            m.put("z", g.bottom().getZ());
            m.put("blocks", g.height());
            m.put("massT", g.massT());
            m.put("rigged", g.rigged());
            m.put("onStand", g.onStand());
            m.put("headM", dev.bwr.mod.refuelling.CanalGateLift.headAcross(be.getLevel(), g, null));
            out.add(m);
        }
        return out;
    }

    /**
     * Queue lifting a canal gate out of its canal onto a Gate Laydown Stand (or clear floor). With no argument the rigged gate nearest the well; with the
     * position of any of its blocks (x, y, z), that gate. Refused while the water on its two sides differs by more than 0.3 m.
     */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> queueGateOut(Optional<Double> x, Optional<Double> y, Optional<Double> z) throws LuaException {
        if (x.isPresent() != y.isPresent() || y.isPresent() != z.isPresent()) {
            throw new LuaException("expected no arguments, or the x, y and z of a block of the gate");
        }
        BlockPos at = x.isPresent() ? BlockPos.containing(x.get(), y.get(), z.get()) : null;
        Component why = be.queueGate(true, at);
        return result(why == null, why);
    }

    /**
     * Queue a dry storage cask lift: with no argument the cask on the cask pad nearest the hook goes down the shaft onto the nearest free transporter (or, with the cask
     * on the hook, onto the nearest free pad); with x, y, z the cask pad block (or the transporter) at that position. Only a sealed (or empty) cask moves, and a
     * block in the shaft, a moving transporter or no transporter is refused with the reason.
     */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> queueCask(Optional<Double> x, Optional<Double> y, Optional<Double> z) throws LuaException {
        if (x.isPresent() != y.isPresent() || y.isPresent() != z.isPresent()) {
            throw new LuaException("expected no arguments, or the x, y and z of a cask pad block or a transporter");
        }
        BlockPos at = x.isPresent() ? BlockPos.containing(x.get(), y.get(), z.get()) : null;
        Component why = be.queueCask(at, null);
        return result(why == null, why);
    }

    /** The cask transporters under the crane: {@code x}, {@code y}, {@code z}, {@code heading}, {@code hasCask}, {@code sealed}, {@code parked}. */
    @LuaFunction(mainThread = true)
    public final java.util.List<Map<String, Object>> getCaskTransporters() {
        java.util.List<Map<String, Object>> out = new java.util.ArrayList<>();
        var level = be.getLevel();
        var tip = be.tip();
        if (level == null || be.site() == null || !be.site().ok()) {
            return out;
        }
        double cx = tip == null ? be.getBlockPos().getX() : tip.x(), cz = tip == null ? be.getBlockPos().getZ() : tip.z();
        for (var t : dev.bwr.mod.cask.CaskTransporterEntity.near(level, cx, tip == null ? be.getBlockPos().getY() : tip.y(), cz, 100)) {
            if (!be.site().reaches(t.getX(), t.getZ())) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("x", t.getX());
            m.put("y", t.getY());
            m.put("z", t.getZ());
            m.put("heading", t.heading().getName());
            m.put("hasCask", t.hasCask());
            m.put("sealed", t.hasCask() && t.cask().sealed());
            m.put("parked", t.parked());
            out.add(m);
        }
        return out;
    }

    /** Queue setting the canal gate that was last laid down back exactly in its canal column. */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> queueGateIn() {
        Component why = be.queueGate(false, null);
        return result(why == null, why);
    }

    @LuaFunction(mainThread = true)
    public final void abort() {
        be.abort();
    }

    @LuaFunction(mainThread = true)
    public final void resume() {
        be.resume();
    }
}
