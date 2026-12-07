package dev.bwr.core.pool;
import dev.bwr.core.thermal.*;

/** Finite secondary inventory and a closed primary pool loop. The circuits exchange only heat. */
public final class RhrHeatExchanger {
    public static final double GPM_KG_S=0.0630902;
    public static final int CAPACITY_KG=12_000;
    /**
     * The duty a representative BWR RHR exchanger is specified for: 92.5 million Btu/h, or 27.1 MW (EPRI 1012129). It is a design point
     * to compare against, no longer a cap: what the exchanger moves is set by the water going through both sides and the two inlet temperatures.
     */
    public static final double COLD_C=13,HOT_DESIGN_C=24,RATING_MW=27.1;
    /**
     * Design flows of one BWR RHR exchanger: 10,000 gpm of RHR water in the tubes (an RHR pump's rated flow; NUREG-0933 item C-9 gives 10,000 gpm
     * for a typical unit) and 4,000 gpm of service water in the shell (Browns Ferry EPU containment analysis, NRC ML15282A235, 4000 gpm RHRSW at 95 F).
     */
    public static final double PRIMARY_DESIGN_FLOW=10_000*GPM_KG_S,SECONDARY_DESIGN_FLOW=4_000*GPM_KG_S;
    /** The most shell-side water it passes: 10,000 gpm, the typical service-water flow NUREG-0933 item C-9 quotes (was 2,400 kg/s). */
    public static final double SECONDARY_FLOW=10_000*GPM_KG_S;
    /**
     * Overall heat-transfer conductance at the design flows, kW/K. Browns Ferry's extended-power-uprate analysis uses K = 265 Btu/s-F
     * (NRC ML15282A235; 223 before the uprate, 143 in the original GE analysis), which is 503 kW/K at 4000 gpm service water and about 10,000 gpm RHR water;
     * a counterflow exchanger with these two flows needs a UA of 768 kW/K for that K. At 90 C pool water and 35 C service water that is 27.7 MW,
     * the EPRI 27.1 MW design duty.
     */
    public static final double UA_DESIGN_KW_PER_K=768;
    private static final double CP=4.184;
    private final WaterInventory cold=new WaterInventory(CAPACITY_KG,COLD_C),hot=new WaterInventory(CAPACITY_KG,COLD_C);
    private double primaryFlow,secondaryFlow,heatMW,primaryOutC,secondaryOutC,primaryInC,secondaryInC;
    public double cold(){return cold.mass();}public double hot(){return hot.mass();}
    public double coldH(){return cold.enthalpy();}public double hotH(){return hot.enthalpy();}
    public double coldTemperatureC(){return cold.temperatureC();}public double hotTemperatureC(){return hot.temperatureC();}
    public double primaryFlow(){return primaryFlow;}public double secondaryFlow(){return secondaryFlow;}
    public double secondaryOutC(){return secondaryFlow>0?secondaryOutC:coldTemperatureC();}
    public double primaryOutC(){return primaryOutC;}public double heatMW(){return heatMW;}
    /** Tube-side (RHR) water temperature entering the exchanger on the last working step, 0 when nothing flowed. */
    public double primaryInC(){return primaryFlow>0?primaryInC:0;}
    /** Shell-side (cooling) water temperature entering on the last working step, or the cold buffer's when nothing flowed. */
    public double secondaryInC(){return secondaryFlow>0?secondaryInC:coldTemperatureC();}
    /** Fraction of the hot buffer that is full: near 1 means the shell outlet is backed up and cooling is about to stop. */
    public double hotFill(){return hot.mass()/CAPACITY_KG;}
    public double hotEnergyKJ(){return hot.energyKJ()-hot.mass()*Saturation.subcooledLiquidEnthalpyKJPerKg(COLD_C);}
    public double fillCold(double kg,boolean simulate){return fillCold(kg,Saturation.subcooledLiquidEnthalpyKJPerKg(COLD_C),simulate);}
    public double fillCold(double kg,double h,boolean simulate){return cold.fill(kg,h,simulate);}
    public double drainHot(double kg,boolean simulate){return hot.drain(kg,simulate);}
    /** Conductance at these two flows, kW/K: each side's film follows its flow to the 0.8, half the design resistance each. */
    public static double uaKwPerK(double primaryKgS,double secondaryKgS){
        if(!(primaryKgS>0)||!(secondaryKgS>0))return 0;
        double r=0.5*Math.pow(PRIMARY_DESIGN_FLOW/primaryKgS,.8)+0.5*Math.pow(SECONDARY_DESIGN_FLOW/secondaryKgS,.8);
        return UA_DESIGN_KW_PER_K/r;
    }
    /** Counterflow effectiveness-NTU: heat moved per K of inlet difference, kW/K (the "K value" of the containment analyses) at these flows. */
    public static double kKwPerK(double primaryKgS,double secondaryKgS){
        if(!(primaryKgS>0)||!(secondaryKgS>0))return 0;
        double cp=primaryKgS*CP,cs=secondaryKgS*CP,cmin=Math.min(cp,cs),cmax=Math.max(cp,cs),cr=cmin/cmax;
        double ntu=uaKwPerK(primaryKgS,secondaryKgS)/cmin,e;
        if(Math.abs(1-cr)<1e-9)e=ntu/(1+ntu);else{double x=Math.exp(-ntu*(1-cr));e=(1-x)/(1-cr*x);}
        return e*cmin;
    }
    /** Heat moved, MW, from tube water entering at {@code hotC} through shell water entering at {@code coldC}. Zero if there is no difference or no flow on a side. */
    public static double dutyMW(double hotC,double coldC,double primaryKgS,double secondaryKgS){
        return hotC>coldC?kKwPerK(primaryKgS,secondaryKgS)*(hotC-coldC)/1000:0;
    }
    public void clearReadouts(){primaryFlow=secondaryFlow=heatMW=primaryOutC=primaryInC=secondaryInC=0;}
    public void step(SuppressionPool pool,double flow,double seconds) {
        clearReadouts();if(pool==null||!Double.isFinite(flow)||flow<=0||!Double.isFinite(seconds)||seconds<=0)return;
        double primaryKg=Math.min(flow*seconds,pool.getAvailableSuctionKg());
        double secondaryKg=Math.min(cold.mass(),Math.min(SECONDARY_FLOW*seconds,hot.space()));
        if(primaryKg<=0||secondaryKg<=0)return;
        double inlet=pool.getTemperatureC(),coldC=cold.temperatureC(),inH=cold.enthalpy();
        double requested=dutyMW(inlet,coldC,primaryKg/seconds,secondaryKg/seconds)*seconds;
        double removed=pool.removeHeatMJ(requested,coldC);
        double outH=inH+removed*1000/secondaryKg;
        cold.drain(secondaryKg,false);hot.fill(secondaryKg,outH,false);
        primaryFlow=primaryKg/seconds;secondaryFlow=secondaryKg/seconds;heatMW=removed/seconds;primaryInC=inlet;secondaryInC=coldC;
        primaryOutC=inlet-removed*1000/(primaryKg*CP);secondaryOutC=WaterInventory.temperature(outH);
    }
    /** Closed reactor-water primary loop. Mass returns to the vessel; only heat leaves. */
    public double stepReactor(double vesselC, double vesselWaterKg, double flow, double seconds) {
        clearReadouts();
        if (!Double.isFinite(vesselC) || !Double.isFinite(vesselWaterKg) || !Double.isFinite(flow)
                || !Double.isFinite(seconds) || vesselWaterKg <= 0 || flow <= 0 || seconds <= 0) return 0;
        double primaryKg = Math.min(flow * seconds, vesselWaterKg);
        double secondaryKg = Math.min(cold.mass(), Math.min(SECONDARY_FLOW * seconds, hot.space()));
        if (primaryKg <= 0 || secondaryKg <= 0) return 0;
        double coldC = cold.temperatureC(), inH = cold.enthalpy();
        double requested = dutyMW(vesselC, coldC, primaryKg / seconds, secondaryKg / seconds) * seconds;
        // The vessel pressure floor corresponds to about 99 C; avoid pretending
        // to cool a clamped vessel further or removing more stored heat than it has.
        requested = Math.min(requested, vesselWaterKg * CP * Math.max(0, vesselC - 99.0) / 1000);
        double outH = inH + requested * 1000 / secondaryKg;
        cold.drain(secondaryKg, false);
        hot.fill(secondaryKg, outH, false);
        primaryFlow = primaryKg / seconds;
        secondaryFlow = secondaryKg / seconds;
        heatMW = requested / seconds;
        primaryInC = vesselC;
        secondaryInC = coldC;
        primaryOutC = vesselC - requested * 1000 / (primaryKg * CP);
        secondaryOutC = WaterInventory.temperature(outH);
        return heatMW;
    }
    public void restore(double coldKg,double hotKg,double energyKJ){
        double h=Saturation.subcooledLiquidEnthalpyKJPerKg(COLD_C);
        restore(coldKg,hotKg,h,hotKg>0&&Double.isFinite(energyKJ)?h+Math.max(0,energyKJ)/hotKg:h);
    }
    public void restore(double coldKg,double hotKg,double coldH,double hotH){cold.restore(coldKg,coldH);hot.restore(hotKg,hotH);clearReadouts();}
}
