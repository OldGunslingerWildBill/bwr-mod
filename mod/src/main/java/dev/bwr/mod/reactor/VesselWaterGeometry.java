package dev.bwr.mod.reactor;

import dev.bwr.core.PhysicalConstants;
import dev.bwr.core.thermal.PressureVessel;

/** Maps physical free-surface level onto the deliberately compressed visual vessel.
 * Active-fuel top/bottom agree with ReactorCoreGeometry at every supported size.
 * Instrument reference-leg errors never move this surface. No world water blocks.
 */
public final class VesselWaterGeometry {
    public static double rim(VesselAppearance.Envelope e) {
        return e.height()-Math.min(e.height()*.22,Math.min(e.width(),e.depth())*.18)-.08;
    }
    /** Instrument level (in) up to which the drawn surface is true to the drawn internals' scale: the top of the normal band. */
    public static final double TRUE_SCALE_TOP_IN = 30;
    /** The flange of this envelope's vessel on the instrument scale: where the physics puts the lip (VesselShutdownRange.flangeLevelIn). */
    public static double flangeLevelIn(VesselAppearance.Envelope e) {
        return VesselShutdownRange.flangeLevelIn(e.width(), e.depth(), e.height());
    }
    public static double height(VesselAppearance.Envelope e,double levelIn) {
        double zero=-PhysicalConstants.INSTRUMENT_ZERO_ABOVE_VESSEL_ZERO_IN;
        double baf=PressureVessel.BAF_ON_INSTRUMENT_SCALE_IN,taf=PhysicalConstants.TAF_ON_INSTRUMENT_SCALE_IN;
        if(!Double.isFinite(levelIn)||levelIn<=zero)return .28;
        if(levelIn<=baf)return .28+(2-.28)*(levelIn-zero)/(baf-zero);
        double top=VesselInternalsGeometry.coreTop(e);
        if(levelIn<=taf)return 2+(top-2)*(levelIn-baf)/(taf-baf);
        // Above the fuel the surface is true to the drawn vessel's scale (VesselProfile) all the way to the flange: the operating
        // level sits on the separators and the dryer skirt dips into it as in a real vessel, and the flange (+225 in on Columbia's
        // proportions, flangeLevelIn: the profile's own flange face mapped back to inches) is the drawn lip. Water over the flange is
        // not drawn here: with the head on it is inside the head, with it off it is the well's (VesselWellWater).
        var p=VesselProfile.of(e,false);
        double flange=flangeLevelIn(e);
        if(levelIn>=flange)return rim(e);
        // The drawn lip stands .08 block under the drawn flange face: that drop is taken up evenly between +30 in and the flange,
        // so the flange level is the lip exactly on every build.
        double y=p.up(PhysicalConstants.INSTRUMENT_ZERO_ABOVE_VESSEL_ZERO_IN+levelIn);
        if(levelIn>TRUE_SCALE_TOP_IN)y-=(p.flangeFace-rim(e))*(levelIn-TRUE_SCALE_TOP_IN)/(flange-TRUE_SCALE_TOP_IN);
        return y;
    }
    /** Inverse of the rendered collapsed/free-surface scale, for physical nozzle heights. */
    public static double levelAtHeight(VesselAppearance.Envelope e, double height) {
        double zero=-PhysicalConstants.INSTRUMENT_ZERO_ABOVE_VESSEL_ZERO_IN;
        double baf=PressureVessel.BAF_ON_INSTRUMENT_SCALE_IN, taf=PhysicalConstants.TAF_ON_INSTRUMENT_SCALE_IN;
        double top=VesselInternalsGeometry.coreTop(e);
        if(height<=.28) return zero;
        if(height<=2) return zero+(height-.28)/(2-.28)*(baf-zero);
        if(height<=top) return baf+(height-2)/(top-2)*(taf-baf);
        double flange=flangeLevelIn(e);
        if(height>=rim(e))return flange;
        var p=VesselProfile.of(e,false);
        double at30=p.up(PhysicalConstants.INSTRUMENT_ZERO_ABOVE_VESSEL_ZERO_IN+TRUE_SCALE_TOP_IN);
        if(height<=at30)return p.inchAt(height)-PhysicalConstants.INSTRUMENT_ZERO_ABOVE_VESSEL_ZERO_IN;
        double lo=TRUE_SCALE_TOP_IN,hi=flange;
        for(int i=0;i<100;i++){double mid=.5*(lo+hi);if(height(e,mid)<height)lo=mid;else hi=mid;}
        return .5*(lo+hi);
    }
    /** The drawn inner wall at height y, a fraction of the width: the v2 bottom head (VesselProfile). */
    public static double radiusFraction(VesselAppearance.Envelope e,double y) {
        return VesselProfile.of(e,false).waterRadiusFraction(y);
    }
    /** The alpha.21 shallow dish, kept for callers that have no envelope. The renderers use {@link #radiusFraction(VesselAppearance.Envelope,double)}. */
    public static double radiusFraction(double y) {
        return y<1.2?.442*Math.sqrt(Math.max(0,1-Math.pow((1.2-y)/.94,2))):.442;
    }
    private VesselWaterGeometry(){}
}
