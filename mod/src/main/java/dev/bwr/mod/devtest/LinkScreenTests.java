package dev.bwr.mod.devtest;

import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.component.ComponentType;
import dev.bwr.mod.panel.component.ComponentTypes;
import dev.bwr.mod.panel.component.Footprint;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.net.PanelPayloads;
import dev.bwr.mod.panel.wiring.PlantSink;
import dev.bwr.mod.panel.wiring.PlantSource;
import dev.bwr.mod.signal.Kind;
import dev.bwr.mod.signal.Quantity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * The linking screens' decisions (linking fix round, screens): what the bind screen preselects, how a relay output is
 * sent, which modes it offers, when a gauge's first link fits its range, and what the settings screen sends for an input
 * the player did not touch. The screens' models hold these with no widgets, so they are checked here without a client;
 * everything that names a client-package type is inside {@link Models}, loaded only when a test runs.
 */
@GameTestHolder("bwr")
@PrefixGameTestTemplate(false)
public final class LinkScreenTests {
    private LinkScreenTests() {
    }

    private static final BlockPos DEVICE = new BlockPos(10, 64, 10);

    private static PanelPayloads.SignalEntry signal(String key, String unit, Quantity quantity) {
        return new PanelPayloads.SignalEntry(key, key, unit, quantity.ordinal());
    }

    private static PanelPayloads.CommandEntry command(String key, Kind kind, double min, double max) {
        return new PanelPayloads.CommandEntry(key, key, kind == Kind.PULSE, kind.ordinal(), min, max);
    }

    /** A Grid Tie as the bind screen sees it: the demand mode first, the breaker commands after the numbers. */
    private static PanelPayloads.LinkerScreen gridTie() {
        return new PanelPayloads.LinkerScreen(BlockPos.ZERO, 1, PanelPayloads.LINK_OK, DEVICE, "block.bwr.grid_tie",
                List.of(signal("demand_mode", "", Quantity.COUNT), signal("frequency_hz", "Hz", Quantity.COUNT)),
                List.of(command("demand_mode", Kind.NUMBER, 0, 2), command("fixed_mw", Kind.NUMBER, 0, 48000),
                        command("close_breaker", Kind.PULSE, 0, 1), command("trip_breaker", Kind.PULSE, 0, 1)));
    }

    /** A reactor: "formed" is its first on/off signal and the full scram its first command. */
    private static PanelPayloads.LinkerScreen reactor(boolean alarmSignal) {
        List<PanelPayloads.SignalEntry> signals = new java.util.ArrayList<>(List.of(signal("formed", "", Quantity.BOOLEAN),
                signal("pressure", "psig", Quantity.PRESSURE)));
        if (alarmSignal) {
            signals.add(signal("rod_block", "", Quantity.BOOLEAN));
        }
        return new PanelPayloads.LinkerScreen(BlockPos.ZERO, 1, PanelPayloads.LINK_OK, DEVICE, "block.bwr.reactor_controller", signals,
                List.of(command("scram", Kind.PULSE, 0, 1), command("scram_channel_a", Kind.PULSE, 0, 1),
                        command("scram_channel_b", Kind.PULSE, 0, 1), command("open", Kind.BOOLEAN, 0, 1)));
    }

    private static PanelBlockEntity panel() {
        return new PanelBlockEntity(BlockPos.ZERO, dev.bwr.mod.registry.BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState());
    }

    private static PanelComponent part(ComponentType type) {
        return new PanelComponent(1, type, 0, 0, type.footprints().get(0), "P-1");
    }

    /** Everything that touches the screens' model classes (client package), kept out of the holder's own signatures. */
    private static final class Models {
        static dev.bwr.mod.panel.client.BindModel bind(PanelComponent component, PanelPayloads.LinkerScreen device, String port) {
            var model = new dev.bwr.mod.panel.client.BindModel(panel(), component, device);
            for (var choice : model.choices) {
                if (choice.spec().key().equals(port)) {
                    model.choose(choice);
                }
            }
            model.preselect();
            return model;
        }

        static String picked(PanelComponent component, PanelPayloads.LinkerScreen device, String port) {
            var model = bind(component, device, port);
            return model.selected == null ? "" : model.selected.key();
        }

        static void preselects(GameTestHelper h) {
            h.assertTrue(picked(part(ComponentTypes.PUSHBUTTON), gridTie(), "state").contains("breaker"),
                    "a pushbutton on a Grid Tie preselects a breaker command, not the demand mode: "
                            + picked(part(ComponentTypes.PUSHBUTTON), gridTie(), "state"));
            h.assertTrue(picked(part(ComponentTypes.PUSHBUTTON), reactor(false), "state").equals("scram"),
                    "a pushbutton on the reactor still preselects Scram");
            h.assertTrue(picked(part(ComponentTypes.RPS_TRIP), reactor(false), "a").equals("scram_channel_a")
                            && picked(part(ComponentTypes.RPS_TRIP), reactor(false), "b").equals("scram_channel_b"),
                    "the RPS trip unit's outputs a and b preselect their own scram channel");
            h.assertTrue(picked(part(ComponentTypes.INTERLOCK_RELAY), reactor(false), "state").isEmpty()
                            && picked(part(ComponentTypes.INTERLOCK_RELAY), gridTie(), "state").isEmpty()
                            && picked(part(ComponentTypes.INTERLOCK_RELAY), gridTie(), "trip1").isEmpty(),
                    "nothing is preselected for a relay: its trip could mean anything");
            h.assertTrue(picked(part(ComponentTypes.ANNUNCIATOR), reactor(true), "input").equals("rod_block"),
                    "an alarm window preselects an alarm-like signal, not 'formed'");
            h.assertTrue(picked(part(ComponentTypes.ANNUNCIATOR), reactor(false), "input").isEmpty(),
                    "an alarm window on a machine with no alarm signal preselects nothing");
            h.assertTrue(picked(part(ComponentTypes.DIAL_GAUGE), reactor(false), "value").equals("pressure"),
                    "a gauge still preselects the first number");
            h.assertTrue(picked(part(ComponentTypes.SETPOINT_KNOB), gridTie(), "value").equals("demand_mode"),
                    "a knob preselects a number command");
        }

        static void relaySendsOnce(GameTestHelper h) {
            var model = bind(part(ComponentTypes.INTERLOCK_RELAY), reactor(false), "state");
            for (var entry : model.entries()) {
                if (entry.key().equals("open")) {
                    model.select(entry);
                }
            }
            h.assertTrue(model.momentary && model.canApply(), "a relay's state output defaults to send once on trip");
            h.assertTrue(model.toBind().sinkMode() == PlantSink.Mode.MOMENTARY.ordinal() && model.toBind().fixed() == 1.0,
                    "and the bind it sends is a momentary 1");
            for (var entry : model.entries()) {
                if (entry.key().equals("scram_channel_a")) {
                    model.select(entry);
                }
            }
            h.assertTrue(model.momentary, "a button-press command from a relay is sent once on trip too");
            var button = bind(part(ComponentTypes.PUSHBUTTON), reactor(false), "state");
            h.assertTrue(!button.momentary, "a pushbutton's pulse command keeps following (unchanged)");
        }

        static void modes(GameTestHelper h) {
            var model = bind(part(ComponentTypes.DIAL_GAUGE), reactor(false), "value");
            boolean cc = dev.bwr.mod.BwrMod.isComputerCraftPresent();
            h.assertTrue(model.modes().contains(dev.bwr.mod.panel.client.BindModel.Mode.CC) == cc
                            && model.modes().contains(dev.bwr.mod.panel.client.BindModel.Mode.CCNET) == cc,
                    "the CC modes are offered exactly when CC:Tweaked is installed (installed: " + cc + ")");
            h.assertTrue(model.modes().contains(dev.bwr.mod.panel.client.BindModel.Mode.PLANT)
                    && model.modes().contains(dev.bwr.mod.panel.client.BindModel.Mode.COMPONENT)
                    && model.modes().contains(dev.bwr.mod.panel.client.BindModel.Mode.REDSTONE), "the other modes stay");
        }

        static void firstLinkFits(GameTestHelper h) {
            PanelComponent gauge = part(ComponentTypes.DIAL_GAUGE);
            var model = bind(gauge, reactor(false), "value");
            h.assertTrue(model.selected != null && model.firstGaugeLink(), "a new gauge's first machine link asks for its range to be fitted");
            h.assertTrue(dev.bwr.mod.panel.client.BindModel.fitRangeEdit().getBoolean("FitRange")
                    && dev.bwr.mod.panel.client.BindModel.fitRangeEdit().size() == 1, "with an edit that carries FitRange and nothing else");
            gauge.setSource(0, new PlantSource(DEVICE, "pressure"));
            h.assertTrue(!bind(gauge, reactor(false), "value").firstGaugeLink(), "a gauge that is already linked is left alone");
            PanelComponent ranged = part(ComponentTypes.DIAL_GAUGE);
            ((dev.bwr.mod.panel.component.GaugeData) ranged.data()).max = 1400.0;
            h.assertTrue(!bind(ranged, reactor(false), "value").firstGaugeLink(), "and so is one whose range the player already set");
            h.assertTrue(!bind(part(ComponentTypes.LAMP), reactor(false), "state").firstGaugeLink(), "a lamp has no range");
        }

        static void alarmEdit(GameTestHelper h) {
            var model = bind(part(ComponentTypes.ANNUNCIATOR), reactor(false), "input");
            h.assertTrue(model.usesAlarm() && model.conditionText.equals("above") && model.setpointText.equals("0.5")
                    && !model.annunciatorDirty(), "the bind screen shows an alarm window's direction and setpoint");
            h.assertTrue(!model.canApply(), "nothing to apply before anything changes");
            model.conditionText = "below";
            model.setpointText = "950";
            h.assertTrue(model.annunciatorDirty() && model.canApply() && !model.bindsOnApply(),
                    "changing only the alarm setting can be applied without picking a signal");
            CompoundTag edit = model.toAlarmEdit();
            CompoundTag config = edit.getCompound("Config");
            h.assertTrue(edit.size() == 1 && config.size() == 2 && config.getString("Condition").equals("below")
                    && config.getDouble("Setpoint") == 950.0, "the edit carries the direction and setpoint only: " + edit);
            model.setpointText = "abc";
            h.assertTrue(!model.canApply(), "a setpoint that is not a number cannot be applied");
        }

        static void keepUntouched(GameTestHelper h) {
            PanelComponent relay = part(ComponentTypes.INTERLOCK_RELAY);
            var model = new dev.bwr.mod.panel.client.ConfigModel(relay);
            ListTag inputs = model.toEdit().getList("Inputs", net.minecraft.nbt.Tag.TAG_COMPOUND);
            boolean allKeep = inputs.size() == 6;
            for (int i = 0; i < inputs.size(); i++) {
                allKeep &= inputs.getCompound(i).getString("Kind").equals("keep");
            }
            h.assertTrue(allKeep, "Done sends 'keep' for every input the player did not touch: " + inputs);
            model.inputs.get(1).constant = true;
            model.inputs.get(1).valueText = "1";
            model.inputs.get(1).touched = true;
            inputs = model.toEdit().getList("Inputs", net.minecraft.nbt.Tag.TAG_COMPOUND);
            h.assertTrue(inputs.getCompound(0).getString("Kind").equals("keep")
                    && inputs.getCompound(1).getString("Kind").equals(dev.bwr.mod.panel.component.InputSources.KIND_CONSTANT)
                    && inputs.getCompound(1).getDouble("Value") == 1.0, "and the row the player edited as edited: " + inputs);
        }

        static void fitOffered(GameTestHelper h) {
            PanelComponent gauge = part(ComponentTypes.DIAL_GAUGE);
            h.assertTrue(!new dev.bwr.mod.panel.client.ConfigModel(gauge).fitApplicable, "no Fit range on a gauge that is not linked");
            gauge.setSource(0, new PlantSource(DEVICE, "pressure"));
            var model = new dev.bwr.mod.panel.client.ConfigModel(gauge);
            h.assertTrue(model.fitApplicable && !model.powerApplicable, "Fit range is offered for a linked pressure gauge, not only power");
            PanelComponent bar = part(ComponentTypes.BAR_GRAPH);
            bar.setSource(0, new PlantSource(DEVICE, "pressure"));
            h.assertTrue(new dev.bwr.mod.panel.client.ConfigModel(bar).fitApplicable, "and for a linked bar");
            PanelComponent window = part(ComponentTypes.ANNUNCIATOR);
            window.setSource(0, new PlantSource(DEVICE, "formed"));
            h.assertTrue(!new dev.bwr.mod.panel.client.ConfigModel(window).fitApplicable, "but not for a part with no range");
        }
    }

    @GameTest(template = "empty", batch = "linkscreens")
    public static void bindScreenPreselectsWhatThePartIsFor(GameTestHelper h) {
        Models.preselects(h);
        h.succeed();
    }

    @GameTest(template = "empty", batch = "linkscreens")
    public static void relayOutputDefaultsToSendOnceOnTrip(GameTestHelper h) {
        Models.relaySendsOnce(h);
        h.succeed();
    }

    @GameTest(template = "empty", batch = "linkscreens")
    public static void ccModeOnlyWithComputerCraft(GameTestHelper h) {
        Models.modes(h);
        h.succeed();
    }

    @GameTest(template = "empty", batch = "linkscreens")
    public static void gaugeFirstLinkFitsItsRange(GameTestHelper h) {
        Models.firstLinkFits(h);
        h.succeed();
    }

    @GameTest(template = "empty", batch = "linkscreens")
    public static void alarmWindowSettingOnTheBindScreen(GameTestHelper h) {
        Models.alarmEdit(h);
        h.succeed();
    }

    @GameTest(template = "empty", batch = "linkscreens")
    public static void settingsDoneKeepsUntouchedInputs(GameTestHelper h) {
        Models.keepUntouched(h);
        h.succeed();
    }

    @GameTest(template = "empty", batch = "linkscreens")
    public static void fitRangeOfferedForEveryLinkedGauge(GameTestHelper h) {
        Models.fitOffered(h);
        h.succeed();
    }
}
