package dev.bwr.core;
import dev.bwr.core.pool.*;

public final class RhrHeatExchangerTest {
    private static void near(double a,double b){if(!Double.isFinite(a)||Math.abs(a-b)>1e-8*Math.max(1,Math.abs(b)))throw new AssertionError(a+" != "+b);}
    public static void test01_separateCircuitsConserveMassAndHeat(){
        var pool=new SuppressionPool(64_000,80);var h=new RhrHeatExchanger();h.fillCold(12_000,false);
        double energy=pool.getCumulativeRhrRemovedMJ();h.step(pool,448,.05);
        near(pool.getMassKg(),64_000);near(h.cold()+h.hot(),12_000);
        near(h.hotEnergyKJ()/1000,pool.getCumulativeRhrRemovedMJ()-energy);
        near(h.heatMW()*.05,h.hotEnergyKJ()/1000);
        if(h.heatMW()<=0||pool.getTemperatureC()>=80||h.primaryOutC()>=80||h.hotTemperatureC()>80.000001)throw new AssertionError("Heat did not move from primary to secondary");
        double outlet=h.secondaryOutC();h.drainHot(h.hot(),false);near(h.secondaryOutC(),outlet);
        if(outlet<=13)throw new AssertionError("Immediate extraction erased the outlet temperature readout");
    }
    public static void test02_dryStoppedAndBlockedCannotCool(){
        var p=new SuppressionPool(64_000,80);var h=new RhrHeatExchanger();h.step(p,448,.05);near(p.getTemperatureC(),80);
        h.fillCold(12_000,false);h.step(p,0,.05);near(h.cold(),12_000);near(p.getTemperatureC(),80);
        h.restore(12_000,12_000,0);h.step(p,448,.05);near(h.heatMW(),0);near(p.getTemperatureC(),80);near(h.cold()+h.hot(),24_000);
        h.drainHot(120,false);h.step(p,448,.05);if(h.heatMW()<=0)throw new AssertionError("Draining outlet did not restore transfer");
    }
    public static void test03_finiteSinkAndTemperatureBounds(){
        var p=new SuppressionPool(64_000,80);var h=new RhrHeatExchanger();h.fillCold(10,false);
        h.step(p,1e9,.05);near(h.secondaryFlow(),200);near(h.cold(),0);near(h.hot(),10);
        if(h.heatMW()>100||h.primaryOutC()<13)throw new AssertionError("Exceeded exchanger rating or cold boundary");
        double temp=p.getTemperatureC();h.step(p,448,.05);near(p.getTemperatureC(),temp);
        p=new SuppressionPool(64_000,10);h.restore(100,0,0);h.step(p,448,.05);near(p.getTemperatureC(),10);near(h.heatMW(),0);
    }
    public static void test04_fractionalPersistenceAndSimulation(){
        var h=new RhrHeatExchanger();near(h.fillCold(123.75,true),123.75);near(h.cold(),0);h.fillCold(123.75,false);
        var p=new SuppressionPool(64_000,80);h.step(p,100,.0123);double temp=h.hotTemperatureC();
        var copy=new RhrHeatExchanger();copy.restore(h.cold(),h.hot(),h.hotEnergyKJ());near(copy.hotTemperatureC(),temp);
        near(copy.drainHot(1.25,true),1.25);near(copy.hot(),h.hot());copy.drainHot(1.25,false);near(copy.hotTemperatureC(),temp);
        near(copy.cold()+copy.hot()+1.25,123.75);
        copy.restore(Double.NaN,Double.POSITIVE_INFINITY,-3);near(copy.cold()+copy.hot()+copy.hotEnergyKJ(),0);
    }
    public static void test06_inletAndOutletReadoutsOnBothSides(){
        var p=new SuppressionPool(64_000,80);var h=new RhrHeatExchanger();
        near(h.primaryInC(),0);near(h.secondaryInC(),13);
        h.fillCold(12_000,false);h.step(p,448,.05);
        near(h.primaryInC(),80);near(h.secondaryInC(),13);
        if(h.primaryOutC()>=h.primaryInC()||h.secondaryOutC()<=h.secondaryInC())throw new AssertionError("Tube side must cool and shell side must warm");
        // Each side's heat balance (flow x cp x temperature change) is the duty, within the constant-cp approximation.
        if(Math.abs(h.primaryFlow()*4.184*(h.primaryInC()-h.primaryOutC())/1000-h.heatMW())>.01*h.heatMW())throw new AssertionError("Tube side balance");
        if(Math.abs(h.secondaryFlow()*4.184*(h.secondaryOutC()-h.secondaryInC())/1000-h.heatMW())>.02*h.heatMW())throw new AssertionError("Shell side balance");
        h.step(p,0,.05);near(h.primaryInC(),0);near(h.heatMW(),0);
        // The shell outlet reports backing up before cooling stops.
        h.restore(12_000,11_900,0);if(h.hotFill()<.99)throw new AssertionError("hot buffer fill");
        // Vessel loop: the same readouts, mass untouched.
        var r=new RhrHeatExchanger();r.fillCold(12_000,false);r.stepReactor(120,50_000,448,.05);
        near(r.primaryInC(),120);near(r.secondaryInC(),13);if(r.primaryOutC()>=120||r.heatMW()<=0)throw new AssertionError("Shutdown cooling readouts");
    }
    public static void test07_dutyFollowsTheWaterThroughBothSides(){
        double gpm=RhrHeatExchanger.GPM_KG_S,p0=RhrHeatExchanger.PRIMARY_DESIGN_FLOW,s0=RhrHeatExchanger.SECONDARY_DESIGN_FLOW;
        // Design flows: the Browns Ferry K of 265 Btu/s-F (503 kW/K) and about the EPRI 27.1 MW at 90 C pool water and 35 C service water.
        double k=RhrHeatExchanger.kKwPerK(p0,s0);
        if(Math.abs(k-265*1.0551*1.8)>8)throw new AssertionError("K at design flows "+k+" kW/K");
        double mw=RhrHeatExchanger.dutyMW(90,35,p0,s0);
        if(Math.abs(mw-RhrHeatExchanger.RATING_MW)>1)throw new AssertionError("design duty "+mw);
        // Less flow on either side moves less heat; more flow moves more, with no fixed cap; a bigger temperature difference moves more.
        if(RhrHeatExchanger.dutyMW(90,35,p0,s0/2)>=mw||RhrHeatExchanger.dutyMW(90,35,p0/2,s0)>=mw)throw new AssertionError("less flow, same heat");
        if(RhrHeatExchanger.dutyMW(90,35,p0,2*s0)<=mw)throw new AssertionError("more shell flow, same heat");
        if(RhrHeatExchanger.dutyMW(120,35,p0,s0)<=mw*1.5)throw new AssertionError("the hotter water moves no more");
        near(RhrHeatExchanger.dutyMW(90,35,0,s0),0);near(RhrHeatExchanger.dutyMW(90,35,p0,0),0);near(RhrHeatExchanger.dutyMW(30,35,p0,s0),0);
        // The shell water can never leave warmer than the tube water came in, however little flows.
        for(double f:new double[]{.01,.1,1,4}){
            double q=RhrHeatExchanger.dutyMW(90,35,p0,s0*f);
            double out=35+q*1000/(s0*f*4.184);
            if(out>90+1e-6)throw new AssertionError("shell outlet "+out+" above the tube inlet at flow x"+f);
        }
        if(RhrHeatExchanger.SECONDARY_FLOW<s0||RhrHeatExchanger.SECONDARY_FLOW>11_000*gpm)throw new AssertionError("max shell flow");
    }
    public static void test08_stepMovesHeatByActualFlowAndNoWaterMovesNone(){
        var p=new SuppressionPool(64_000,90);var h=new RhrHeatExchanger();h.fillCold(12_000,false);
        h.step(p,RhrHeatExchanger.PRIMARY_DESIGN_FLOW,1);
        double full=h.heatMW();
        near(h.secondaryFlow(),RhrHeatExchanger.SECONDARY_FLOW);
        // Only 100 kg of cold water: it all passes in the one step at that rate, so the duty is the flow-limited one for 100 kg/s.
        var p2=new SuppressionPool(64_000,90);var h2=new RhrHeatExchanger();h2.fillCold(100,false);
        h2.step(p2,RhrHeatExchanger.PRIMARY_DESIGN_FLOW,1);
        near(h2.secondaryFlow(),100);
        if(!(h2.heatMW()>0&&h2.heatMW()<full))throw new AssertionError("flow-limited duty "+h2.heatMW()+" vs "+full);
        if(h2.secondaryOutC()>90+1e-6||h2.primaryOutC()<13)throw new AssertionError("outlets outside the inlets");
        var h3=new RhrHeatExchanger();h3.step(new SuppressionPool(64_000,90),RhrHeatExchanger.PRIMARY_DESIGN_FLOW,1);near(h3.heatMW(),0);
    }
    public static void test05_basinSurveyPreservesCondensedWater(){
        var p=new SuppressionPool(64_000,32);p.condenseSteam(100,1000,1);
        double water=p.getMassKg(),temperature=p.getTemperatureC();
        p.resizeCapacityKeepingInventory(64_000);near(p.getMassKg(),water);near(p.getTemperatureC(),temperature);
        p.resizeCapacityKeepingInventory(32_000);near(p.getMassKg(),water);near(p.getTemperatureC(),temperature);
    }
}
