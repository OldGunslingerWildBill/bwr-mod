package dev.bwr.mod.signal.adapters;

import dev.bwr.mod.grid.*;
import dev.bwr.mod.signal.*;
import java.util.*;

final class GridSignals {
    private GridSignals(){}
    private static double numeric(Object n){return n instanceof Number v?v.doubleValue():n instanceof Boolean b?b?1:0:Double.NaN;}
    static final Schema<GridTieBlockEntity> TIE=tie();
    static final Schema<FeMeterBlockEntity> METER=meter();
    private static Schema<GridTieBlockEntity> tie(){
        var s=new Schema<GridTieBlockEntity>();
        s.boolOrNone("breaker_closed","Breaker closed",b->numeric(GridTelemetry.tie(b).get("breakerClosed")));
        s.number("delivered_mw_1s","Delivered power, 1 second average","MW",0,1500,b->numeric(GridTelemetry.tie(b).get("deliveredMW1s")));
        s.level("demand_mode","Demand mode (0 fixed, 1 curve, 2 remote)","",0,2,b->numeric(GridTelemetry.tie(b).get("demandMode")));
        s.number("fixed_mw","Fixed demand","MW",0,1500,b->numeric(GridTelemetry.tie(b).get("fixedMW")));
        s.number("remote_mw","Remote demand","MW",0,1500,b->numeric(GridTelemetry.tie(b).get("remoteMW")));
        s.number("demand_mw","Demand now","MW",0,1500,b->numeric(GridTelemetry.tie(b).get("demandMW")));
        s.number("demand_mw_1s","Demand, 1 second average","MW",0,1500,b->numeric(GridTelemetry.tie(b).get("demandMW1s")));
        s.number("curve_min_mw","Demand curve low point","MW",0,1500,b->numeric(GridTelemetry.tie(b).get("curveMinMW")));
        s.number("curve_max_mw","Demand curve high point","MW",0,1500,b->numeric(GridTelemetry.tie(b).get("curveMaxMW")));
        s.number("curve_period_ticks","Demand curve period (20 ticks = 1 second)","ticks",0,1728000.0,b->numeric(GridTelemetry.tie(b).get("curvePeriodTicks")));
        s.number("curve_phase_ticks","Demand curve position (20 ticks = 1 second)","ticks",0,1728000.0,b->numeric(GridTelemetry.tie(b).get("curvePhaseTicks")));
        s.number("maximum_mw","Largest demand the tie accepts","MW",0,1500,b->numeric(GridTelemetry.tie(b).get("maximumMW")));
        s.number("delivered_mw_now","Delivered power now","MW",0,1500,b->numeric(GridTelemetry.tie(b).get("deliveredMWNow")));
        s.number("delivered_mw_1min","Delivered power, 1 minute average","MW",0,1500,b->numeric(GridTelemetry.tie(b).get("deliveredMW1min")));
        s.number("delivered_mwh","Energy delivered (running total)","MWh",0,1000000.0,b->numeric(GridTelemetry.tie(b).get("deliveredMWh")));
        s.number("grid_shortfall_mw","Demand not met","MW",0,1500,b->numeric(GridTelemetry.tie(b).get("gridShortfallMW")));
        s.number("observed_base_mw","Metered base load","MW",0,1500,b->numeric(GridTelemetry.tie(b).get("observedBaseMW")));
        s.number("requested_total_mw","Base load plus demand","MW",0,3000,b->numeric(GridTelemetry.tie(b).get("requestedTotalMW")));
        s.number("mw_error","Difference from the metered target","MW",-1500,1500,b->numeric(GridTelemetry.tie(b).get("mwError")));
        s.boolOrNone("aggregate_valid","Meter group valid",b->numeric(GridTelemetry.tie(b).get("aggregateValid")));
        s.number("selected_meter_count","Meters selected","meters",0,64,b->numeric(GridTelemetry.tie(b).get("selectedMeterCount")));
        s.number("valid_meter_count","Meters reading","meters",0,64,b->numeric(GridTelemetry.tie(b).get("validMeterCount")));
        s.boolOrNone("export_enabled","Power export enabled",b->numeric(GridTelemetry.tie(b).get("exportEnabled")));
        s.boolOrNone("binding_valid","Generator bound",b->numeric(GridTelemetry.tie(b).get("bindingValid")));
        s.text("bound_generator","Bound generator",b->(String)GridTelemetry.tie(b).get("boundGenerator"));
        s.number("rpm","Generator shaft speed","rpm",0,2500,b->numeric(GridTelemetry.tie(b).get("rpm")));
        s.number("shaft_frequency_hz","Generator (shaft) frequency","Hz",0,70,b->numeric(GridTelemetry.tie(b).get("shaftFrequencyHz")));
        s.number("frequency_hz","Grid frequency","Hz",0,70,b->numeric(GridTelemetry.tie(b).get("frequencyHz")));
        s.number("external_load_mw","Load reported by an add-on","MW",0,1500,b->numeric(GridTelemetry.tie(b).get("externalLoadMW")));
        s.boolOrNone("islanded","Running on an add-on load only",b->numeric(GridTelemetry.tie(b).get("islanded")));
        s.number("slip_hz","Synchronising slip (generator minus grid)","Hz",-5,5,b->numeric(GridTelemetry.tie(b).get("slipHz")));
        s.number("phase_degrees","Synchronising phase angle","degrees",-180,180,b->numeric(GridTelemetry.tie(b).get("phaseDegrees")));
        s.boolOrNone("sync_valid","Synchronising reading valid",b->numeric(GridTelemetry.tie(b).get("syncValid")));
        s.boolOrNone("within_sync_window","Inside the synchronising window",b->numeric(GridTelemetry.tie(b).get("withinSyncWindow")));
        s.number("last_close_angle_degrees","Phase angle at the last close","degrees",-180,180,b->numeric(GridTelemetry.tie(b).get("lastCloseAngleDegrees")));
        s.number("last_close_slip_hz","Slip at the last close","Hz",-5,5,b->numeric(GridTelemetry.tie(b).get("lastCloseSlipHz")));
        s.boolOrNone("last_close_fault","Last close was out of step",b->numeric(GridTelemetry.tie(b).get("lastCloseFault")));
        s.text("status","Status",b->(String)GridTelemetry.tie(b).get("status"));
        s.number("sample_ticks","Readings taken","ticks",0,1200,b->numeric(GridTelemetry.tie(b).get("sampleTicks")));
        s.boolOrNone("window_ready_1s","1 second average ready",b->numeric(GridTelemetry.tie(b).get("windowReady1s")));
        s.boolOrNone("window_ready_1min","1 minute average ready",b->numeric(GridTelemetry.tie(b).get("windowReady1min")));
        s.boolOrNone("counter_saturated","Energy counter full",b->numeric(GridTelemetry.tie(b).get("counterSaturated")));
        s.pulse("close_breaker","Close the breaker",(b,v)->DeviceCommands.grid(b,"close_breaker",v));
        s.pulse("trip_breaker","Open the breaker",(b,v)->DeviceCommands.grid(b,"trip_breaker",v));
        s.pulse("reset_curve","Restart the demand curve",(b,v)->DeviceCommands.grid(b,"reset_curve",v));
        s.command("demand_mode","Demand mode (0 fixed, 1 curve, 2 remote)",Kind.LEVEL,0,2,(b,v)->DeviceCommands.grid(b,"demand_mode",v));
        s.command("fixed_mw","Fixed demand (0 to 48000 MW)",Kind.NUMBER,0,48000,(b,v)->DeviceCommands.grid(b,"fixed_mw",v));
        s.command("remote_mw","Remote demand (0 to 48000 MW)",Kind.NUMBER,0,48000,(b,v)->DeviceCommands.grid(b,"remote_mw",v));
        s.command("curve_min_mw","Demand curve low point (0 to 48000 MW)",Kind.NUMBER,0,48000,(b,v)->DeviceCommands.grid(b,"curve_min_mw",v));
        s.command("curve_max_mw","Demand curve high point (0 to 48000 MW)",Kind.NUMBER,0,48000,(b,v)->DeviceCommands.grid(b,"curve_max_mw",v));
        s.command("curve_period_ticks","Demand curve period (20 to 1728000 ticks, 20 ticks = 1 second)",Kind.NUMBER,20,1728000,(b,v)->DeviceCommands.grid(b,"curve_period_ticks",v));
        s.dynamicSignals(b->{var all=new ArrayList<SignalSpec>();for(var r:b.meters()){
            String p="meter."+r.id()+".";all.add(new SignalSpec(p+"label","Meter label","",0,0,Kind.TEXT));all.add(new SignalSpec(p+"valid","Meter valid","",0,1,Kind.BOOLEAN));
            all.add(new SignalSpec(p+"mw_1s","Meter power","MW",0,1500,Kind.NUMBER));all.add(new SignalSpec(p+"mwh","Meter total (running total)","MWh",0,1e6,Kind.NUMBER));}return all;
        },(b,key)->{double value=numeric(selected(b,key));return Double.isNaN(value)?OptionalDouble.empty():OptionalDouble.of(value);});
        s.dynamicText((b,key)->selected(b,key) instanceof String text?Optional.of(text):Optional.empty());
        return s;
    }
    private static Schema<FeMeterBlockEntity> meter(){
        var s=new Schema<FeMeterBlockEntity>();
        s.number("mw_now","Power now","MW",0,1500,b->numeric(GridTelemetry.meter(b).get("mwNow")));
        s.number("mw_1s","Power, 1 second average","MW",0,1500,b->numeric(GridTelemetry.meter(b).get("mw1s")));
        s.number("mw_1min","Power, 1 minute average","MW",0,1500,b->numeric(GridTelemetry.meter(b).get("mw1min")));
        s.number("fe_per_tick_now","Power now","FE/t",0,1000000.0,b->numeric(GridTelemetry.meter(b).get("fePerTickNow")));
        s.number("fe_per_tick_1s","Power, 1 second average","FE/t",0,1000000.0,b->numeric(GridTelemetry.meter(b).get("fePerTick1s")));
        s.number("fe_per_tick_1min","Power, 1 minute average","FE/t",0,1000000.0,b->numeric(GridTelemetry.meter(b).get("fePerTick1min")));
        s.number("mwh","Energy passed (running total)","MWh",0,1000000.0,b->numeric(GridTelemetry.meter(b).get("mwh")));
        s.text("label","Meter label",b->(String)GridTelemetry.meter(b).get("label"));
        s.text("display_units","Display units (text)",b->(String)GridTelemetry.meter(b).get("displayUnits"));
        s.text("direction","Direction (text)",b->(String)GridTelemetry.meter(b).get("direction"));
        s.number("sample_ticks","Readings taken","ticks",0,1200,b->numeric(GridTelemetry.meter(b).get("sampleTicks")));
        s.boolOrNone("window_ready_1s","1 second average ready",b->numeric(GridTelemetry.meter(b).get("windowReady1s")));
        s.boolOrNone("window_ready_1min","1 minute average ready",b->numeric(GridTelemetry.meter(b).get("windowReady1min")));
        s.boolOrNone("counter_saturated","Energy counter full",b->numeric(GridTelemetry.meter(b).get("counterSaturated")));
        s.command("direction","Direction (0 down, 1 up, 2 north, 3 south, 4 west, 5 east)",Kind.LEVEL,0,5,(b,v)->DeviceCommands.meter(b,"direction",v));
        s.command("display_units","Display units (0 MW, 1 FE/t)",Kind.LEVEL,0,1,(b,v)->DeviceCommands.meter(b,"display_units",v));
        return s;
    }
    private static Object selected(GridTieBlockEntity b,String key){
        for(var m:GridTelemetry.meters(b)){String p="meter."+m.get("id")+".";if(key.startsWith(p))return m.get(key.substring(p.length()).equals("mw_1s")?"mw1s":key.substring(p.length()));}return null;
    }
}
