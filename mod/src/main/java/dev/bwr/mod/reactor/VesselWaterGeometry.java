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
        return Math.min(rim(e),p.up(PhysicalConstants.INSTRUMENT_ZERO_ABOVE_VESSEL_ZERO_IN+levelIn));
    }
    /** Inverse of the rendered collapsed/free-surface scale, for physical nozzle heights. */
    public static double levelAtHeight(VesselAppearance.Envelope e, double height) {
        double zero=-PhysicalConstants.INSTRUMENT_ZERO_ABOVE_VESSEL_ZERO_IN;
        double baf=PressureVessel.BAF_ON_INSTRUMENT_SCALE_IN, taf=PhysicalConstants.TAF_ON_INSTRUMENT_SCALE_IN;
        double top=VesselInternalsGeometry.coreTop(e);
        if(height<=.28) return zero;
        if(height<=2) return zero+(height-.28)/(2-.28)*(baf-zero);
        if(height<=top) return baf+(height-2)/(top-2)*(taf-baf);
        var p=VesselProfile.of(e,false);
        return p.inchAt(Math.min(height,rim(e)))-PhysicalConstants.INSTRUMENT_ZERO_ABOVE_VESSEL_ZERO_IN;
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
