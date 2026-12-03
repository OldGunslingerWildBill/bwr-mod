package dev.bwr.mod.peripheral;

import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import dev.bwr.mod.cask.CaskBlockEntity;
import dev.bwr.mod.fuel.FuelAssemblies;
import dev.bwr.mod.fuel.SpentFuelHeat;
import dev.bwr.mod.text.BwrText;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * CC:Tweaked peripheral {@code bwr_dry_cask} on a dry storage cask: the temperatures, the heat load, the vents, the assemblies by cell, and the seal.
 * Reading is free; {@code seal()} and {@code unseal()} are the program's own commands, with the same rules as the button on the cask's screen. Loading
 * fuel is the refuelling bridge's job, and moving the cask the crane's.
 */
public class CaskPeripheral implements IPeripheral {
    private final CaskBlockEntity be;

    public CaskPeripheral(CaskBlockEntity be) {
        this.be = be;
    }

    @Override
    public String getType() {
        return "bwr_dry_cask";
    }

    @Override
    public boolean equals(@Nullable IPeripheral other) {
        return other instanceof CaskPeripheral p && p.be == this.be;
    }

    @Override
    public Object getTarget() {
        return be;
    }

    /**
     * {@code assemblies}, {@code capacity}, {@code sealed}, {@code inWater}, {@code heatKW}, {@code claddingC} (peak), {@code claddingLimitC}, {@code shellC},
     * {@code surfaceC}, {@code airInC}, {@code airOutC}, {@code airKgPerS}, {@code inletsOpen}, {@code outletsOpen} (of 4), {@code waterOverFuelM},
     * {@code secondsToLimit} (-1 when the cladding never gets there).
     */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> getStatus() {
        var s = be.status();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("assemblies", s.assemblies());
        m.put("capacity", s.capacity());
        m.put("sealed", s.sealed());
        m.put("inWater", s.inWater());
        m.put("heatKW", s.heatKw());
        m.put("claddingC", s.claddingC());
        m.put("claddingLimitC", s.limitC());
        m.put("shellC", s.shellC());
        m.put("surfaceC", s.surfaceC());
        m.put("airInC", s.airInC());
        m.put("airOutC", s.airOutC());
        m.put("airKgPerS", s.airKgPerS());
        m.put("inletsOpen", s.inletsOpen());
        m.put("outletsOpen", s.outletsOpen());
        m.put("waterOverFuelM", s.waterCoverM());
        m.put("secondsToLimit", Double.isInfinite(s.secondsToLimit()) ? -1.0 : s.secondsToLimit());
        return m;
    }

    /** One entry per loaded cell: {@code cell} (1 to 68), {@code burnupMWdPerT}, {@code decayHeatW}, {@code leaking}. */
    @LuaFunction(mainThread = true)
    public final List<Map<String, Object>> getAssemblies() {
        List<Map<String, Object>> out = new ArrayList<>();
        long now = be.getLevel() == null ? 0L : be.getLevel().getGameTime();
        for (int i = 0; i < 68; i++) {
            ItemStack st = be.stackAt(i);
            if (st.isEmpty()) continue;
            var data = FuelAssemblies.dataOf(st);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("cell", i + 1);
            m.put("burnupMWdPerT", data.burnupMwdPerTonne());
            m.put("decayHeatW", SpentFuelHeat.decayWatts(st, now));
            m.put("leaking", data.leaking());
            out.add(m);
        }
        return out;
    }

    private static Map<String, Object> result(@Nullable net.minecraft.network.chat.Component why) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ok", why == null);
        m.put("message", why == null ? "" : BwrText.english(why));
        return m;
    }

    /** Seals the canister: needs fuel in it and the cask out of the water. */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> seal() {
        return result(be.setSealed(true));
    }

    /** Opens the canister: only in the pool's water. */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> unseal() {
        return result(be.setSealed(false));
    }
}
