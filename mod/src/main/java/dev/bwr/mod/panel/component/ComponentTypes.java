package dev.bwr.mod.panel.component;

import net.minecraft.resources.ResourceLocation;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The component type registry. Types register in the static initialiser of this
 * class (one line each), which runs the first time anything asks for a type, in
 * practice from {@code BwrMod}'s constructor via {@link #bootstrap()}. The
 * registry is append-only and is read on both sides, so ids must be stable:
 * they are saved in worlds.
 */
public final class ComponentTypes {
    private ComponentTypes() {
    }

    private static final Map<ResourceLocation, ComponentType> TYPES = new LinkedHashMap<>();

    // ---- the catalogue: add new types here -------------------------------------
    public static final ComponentType NAMEPLATE = register(new NameplateType());
    public static final ComponentType LAMP = register(new LampType());
    // inputs and indicators (spec 2.1, first two tables)
    public static final ComponentType PUSHBUTTON = register(new PushbuttonType());
    public static final ComponentType TOGGLE_SWITCH = register(new ToggleSwitchType());
    public static final ComponentType ROTARY_SELECTOR = register(new RotarySelectorType());
    public static final ComponentType CONTROL_SWITCH = register(new ControlSwitchType());
    public static final ComponentType KEY_SWITCH = register(new KeySwitchType());
    public static final ComponentType SETPOINT_KNOB = register(new SetpointKnobType());
    public static final ComponentType THUMBWHEEL = register(new ThumbwheelType());
    public static final ComponentType ANNUNCIATOR = register(new AnnunciatorType(false));
    /** The tile box that replaced the single window (alpha.66): its size counts tiles, each 3 x 2 cells. */
    public static final ComponentType ANNUNCIATOR_GRID = register(new AnnunciatorType(true));
    public static final ComponentType BAR_GRAPH = register(new BarGraphType());
    // -- gauges, displays and mimic (spec 2.1, 2.2) --
    public static final ComponentType DIAL_GAUGE = register(new DialGaugeType());
    public static final ComponentType EDGEWISE_GAUGE_VERTICAL = register(new EdgewiseGaugeType(true));
    public static final ComponentType EDGEWISE_GAUGE_HORIZONTAL = register(new EdgewiseGaugeType(false));
    public static final ComponentType STRIP_CHART = register(new StripChartType());
    public static final ComponentType SEVEN_SEGMENT_DISPLAY = register(new SegmentDisplayType(false));
    public static final ComponentType SIXTEEN_SEGMENT_DISPLAY = register(new SegmentDisplayType(true));
    public static final ComponentType CHARACTER_LCD = register(new LcdType());
    public static final ComponentType GRAPHIC_DISPLAY = register(new GraphicDisplayType());
    public static final ComponentType MIMIC_LINE = register(new MimicLineType());
    public static final ComponentType MIMIC_SYMBOL = register(new MimicSymbolType());
    // -- core displays (full core display spec) --
    public static final ComponentType FULL_CORE_DISPLAY = register(new FullCoreDisplayType());
    public static final ComponentType ROD_SELECT_MATRIX = register(new RodSelectMatrixType());
    // -- recorders --
    public static final ComponentType PAPERLESS_RECORDER = register(new PaperlessRecorderType());
    // -- the owner's CAD hardware (NEW-HARDWARE-SPEC.md) --
    public static final ComponentType BAR_GAUGE = register(new BarGaugeType());
    public static final ComponentType RPS_TRIP = register(new RpsTripType());
    public static final ComponentType PUSH_TURN_SWITCH = register(new PushTurnSwitchType());
    // -- control hardware the research found missing (CR-PANELS-*-RESEARCH.md, "Gaps") --
    public static final ComponentType CONTROLLER_STATION = register(new ControllerStationType());
    public static final ComponentType SYNCHROSCOPE = register(new SynchroscopeType());
    public static final ComponentType TWO_PEN_RECORDER = register(new TwoPenRecorderType());
    public static final ComponentType JOYSTICK_SWITCH = register(new JoystickType());
    public static final ComponentType LED_ROD_DISPLAY = register(new LedRodDisplayType());
    // -- the plant computer / safety parameter display --
    public static final ComponentType PLANT_COMPUTER = register(new PlantComputerType());
    // -- annunciator boxes --
    public static final ComponentType ANNUNCIATOR_CONTROL = register(new AnnunciatorControlType());
    // -- the player-built interlock relay --
    public static final ComponentType INTERLOCK_RELAY = register(new RelayType());
    /** The keyed four position reactor mode switch (SHUTDOWN, REFUEL, STARTUP, RUN); outputs only. */
    public static final ComponentType REACTOR_MODE_SWITCH = register(new ModeSwitchType());
    // ----------------------------------------------------------------------------

    /** Forces class initialisation. */
    public static void bootstrap() {
    }

    private static synchronized <T extends ComponentType> T register(T type) {
        if (TYPES.putIfAbsent(type.id(), type) != null) {
            throw new IllegalStateException("duplicate component type " + type.id());
        }
        return type;
    }

    /** Types that exist only while a GameTest class is loaded: findable by id, but not in the catalogue. */
    private static final Map<ResourceLocation, ComponentType> TEST_ONLY = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Registers a type for tests only. It is found by {@link #get} (so saves, packets and {@code ComponentItem}
     * work) but is not part of {@link #all()}, so it needs no item, recipe or lang entry and never reaches a
     * player's world.
     */
    public static void registerTestOnly(ComponentType type) {
        TEST_ONLY.put(type.id(), type);
    }

    /** The type with this id, or null when unknown (for example an add-on that was removed). */
    public static ComponentType get(ResourceLocation id) {
        ComponentType type = TYPES.get(id);
        return type != null ? type : TEST_ONLY.get(id);
    }

    public static Collection<ComponentType> all() {
        return Collections.unmodifiableCollection(TYPES.values());
    }
}
