package dev.bwr.mod.offgas;

import dev.bwr.core.offgas.GasMix;
import dev.bwr.core.turbine.AirRemoval;
import dev.bwr.mod.reactor.ReactorControllerBlockEntity;
import dev.bwr.mod.reactor.RpvSteamOutletBlockEntity;
import dev.bwr.mod.registry.BwrBlockEntities;
import dev.bwr.mod.steam.SteamLineNetwork;
import dev.bwr.mod.steam.SteamValveRouting;
import dev.bwr.mod.world.LoadedWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/** The ejector's work: every tick it takes its motive steam from the steam line and pulls gas from the condensers on its suction run. */
public class SjaeBlockEntity extends BlockEntity {
    private List<AirLineNetwork.End> suction = List.of(), discharge = List.of();
    private SteamLineNetwork.Survey steamSurvey;
    private long surveyAt = Long.MIN_VALUE;
    private double motivePsig, motiveKgPerS, ejectedAirKgPerS, releasedBq, releasedAirKg;
    private boolean connected, discharging;
    public SjaeBlockEntity(BlockPos p, BlockState s) { super(BwrBlockEntities.SJAE.get(), p, s); }

    public double motivePsig() { return motivePsig; }
    public double motiveKgPerS() { return motiveKgPerS; }
    public double ejectedAirKgPerS() { return ejectedAirKgPerS; }
    public double releasedBq() { return releasedBq; }
    public boolean connected() { return connected; }
    public boolean dischargingToOffGas() { return discharging; }

    public Component status() {
        return Component.translatable("status.bwr.sjae", String.format("%.0f", motivePsig), String.format("%.2f", motiveKgPerS),
                String.format("%.2f", ejectedAirKgPerS * 1000.0), Component.translatable(connected ? "status.bwr.air.connected" : "status.bwr.air.not_connected"));
    }

    public static void serverTick(Level l, BlockPos p, BlockState s, SjaeBlockEntity be) {
        long t = l.getGameTime();
        var facing = s.getValue(SjaeBlock.FACING);
        // A full-size machine reads its three flanges where the model has them; the compact unit uses its own faces.
        boolean formed = s.getValue(SjaeBlock.FORMED);
        var layout = BigLayout.SJAE;
        BlockPos steamAt = p;
        if (formed) {
            var suctionPort = layout.port("SJAE_SUCTION");
            var dischargePort = layout.port("SJAE_DISCHARGE");
            steamAt = layout.portPos(p, facing, layout.port("STEAM"));
            if (be.surveyAt == Long.MIN_VALUE || t - be.surveyAt >= 20 || t < be.surveyAt) {
                be.suction = AirLineNetwork.survey(l, layout.portPos(p, facing, suctionPort), layout.portFace(suctionPort, facing));
                be.discharge = AirLineNetwork.survey(l, layout.portPos(p, facing, dischargePort), layout.portFace(dischargePort, facing));
                be.steamSurvey = SteamLineNetwork.survey(l, steamAt);
                be.surveyAt = t;
            }
        } else if (be.surveyAt == Long.MIN_VALUE || t - be.surveyAt >= 20 || t < be.surveyAt) {
            be.suction = AirLineNetwork.survey(l, p, facing.getOpposite());
            be.discharge = AirLineNetwork.survey(l, p, facing);
            be.steamSurvey = SteamLineNetwork.survey(l, p);
            be.surveyAt = t;
        }
        be.motiveKgPerS = 0; be.ejectedAirKgPerS = 0;
        var condensers = AirRemovalSupport.condensers(l, be.suction);
        be.connected = !condensers.isEmpty();
        if (condensers.isEmpty() || be.steamSurvey == null) return;
        double psig = 0, wantedTick = 0, gotTick = 0;
        for (BlockPos source : be.steamSurvey.nozzles()) {
            if (!(LoadedWorld.blockEntity(l, source) instanceof RpvSteamOutletBlockEntity nozzle)) continue;
            var controller = nozzle.getControllerPos();
            if (controller == null || !(LoadedWorld.blockEntity(l, controller) instanceof ReactorControllerBlockEntity reactor) || !reactor.isFormed()) continue;
            double ps = reactor.core().getPressurePsig();
            double want = AirRemoval.sjaeMotiveKgPerS(ps) * .05;
            if (want <= 0) continue;
            psig = ps; wantedTick = want;
            gotTick = SteamValveRouting.claim(l, steamAt, nozzle, want * 20) / 20;
            break;
        }
        be.motivePsig = psig;
        if (!(gotTick > 0) || !(wantedTick > 0)) return;
        double factor = Math.min(1, gotTick / wantedTick);
        be.motiveKgPerS = gotTick * 20;
        GasMix mix = new GasMix();
        int n = condensers.size();
        for (var c : condensers) {
            double speed = AirRemoval.sjaeSpeed(psig, c.plant().backpressurePsia()) * factor / n;
            mix.add(c.plant().removeGas(speed, .05));
            // The motive steam is condensed in the ejector's coolers and drains back to the hotwell.
            c.plant().acceptLegacyCondensate(gotTick / n);
            c.setChanged();
        }
        be.ejectedAirKgPerS = mix.airKg * 20;
        be.discharging = AirRemovalSupport.deliver(l, be.discharge, mix);
        if (!be.discharging) { be.releasedBq += mix.totalBq(); be.releasedAirKg += mix.airKg; be.setChanged(); }
    }

    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.saveAdditional(t, r);
        if (releasedBq > 0) t.putDouble("ReleasedBq", releasedBq);
    }

    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.loadAdditional(t, r);
        releasedBq = t.contains("ReleasedBq") ? Math.max(0, t.getDouble("ReleasedBq")) : 0;
    }
}
