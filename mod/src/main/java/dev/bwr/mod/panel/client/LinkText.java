package dev.bwr.mod.panel.client;

import dev.bwr.mod.panel.MachineNames;
import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.component.InputSource;
import dev.bwr.mod.panel.component.InputSources;
import dev.bwr.mod.panel.component.OutputSink;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.component.PortSpec;
import dev.bwr.mod.panel.wiring.CcPortSource;
import dev.bwr.mod.panel.wiring.CcSource;
import dev.bwr.mod.panel.wiring.ComponentSource;
import dev.bwr.mod.panel.wiring.PlantSink;
import dev.bwr.mod.panel.wiring.PlantSource;
import dev.bwr.mod.panel.wiring.RedstoneSink;
import dev.bwr.mod.panel.wiring.RedstoneSource;
import dev.bwr.mod.signal.CommandSpec;
import dev.bwr.mod.signal.DeviceResolver;
import dev.bwr.mod.signal.SignalProvider;
import dev.bwr.mod.signal.SignalProviders;
import dev.bwr.mod.signal.SignalSpec;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.List;
import java.util.Locale;

/**
 * A link said in plain words: "Reads Dome pressure from RX-1", "Sends Open = 1 to MSIV A, once". Everything comes from
 * what the client already has (the panel state and its own copy of the machines); a machine it cannot see is named by its
 * position and a signal it cannot look up by its key with the underscores taken out. Display only.
 */
public final class LinkText {
    private LinkText() {
    }

    /** The level this client shows, or null when there is none (also where no game client runs, as in the server tests). */
    private static Level level() {
        return net.neoforged.fml.loading.FMLEnvironment.dist.isClient() ? ClientWorld.level() : null;
    }

    /** Kept apart so the client-only game class loads only on a client. */
    private static final class ClientWorld {
        static Level level() {
            return Minecraft.getInstance().level;
        }
    }

    /** The signal provider of the machine at {@code pos} as this client sees it, or null. */
    private static SignalProvider provider(BlockPos pos) {
        Level level = level();
        if (level == null) {
            return null;
        }
        try {
            BlockEntity owner = DeviceResolver.resolve(level, pos);
            return owner == null ? null : SignalProviders.of(owner);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Whether the machine of a link is gone: its place is loaded here and nothing that reports signals is there. A place
     * this client has not loaded is not called broken (it cannot tell).
     */
    public static boolean broken(BlockPos pos) {
        Level level = level();
        return level != null && level.isLoaded(pos) && provider(pos) == null;
    }

    /** What to call the machine at {@code pos}: its own name, else its block name and position. */
    public static Component machine(BlockPos pos) {
        Level level = level();
        if (level != null && level.isLoaded(pos)) {
            try {
                return MachineNames.display(level, pos);
            } catch (RuntimeException e) {
                // fall through to the position
            }
        }
        return Component.translatable("link.bwr.panel.machine_at", pos.getX(), pos.getY(), pos.getZ());
    }

    /** "dome_pressure" as "Dome pressure", for a key whose label this client cannot look up. */
    public static String plain(String key) {
        String text = key.replace('_', ' ').strip();
        return text.isEmpty() ? key : text.substring(0, 1).toUpperCase(Locale.ROOT) + text.substring(1);
    }

    public static String signalLabel(BlockPos device, String key) {
        SignalProvider provider = provider(device);
        if (provider != null) {
            try {
                for (SignalSpec spec : provider.signals()) {
                    if (spec.key().equals(key)) {
                        return spec.label();
                    }
                }
            } catch (RuntimeException e) {
                // a provider that cannot list here: the key will do
            }
        }
        return plain(key);
    }

    public static String commandLabel(BlockPos device, String key) {
        SignalProvider provider = provider(device);
        if (provider != null) {
            try {
                for (CommandSpec spec : provider.commands()) {
                    if (spec.key().equals(key)) {
                        return spec.label();
                    }
                }
            } catch (RuntimeException e) {
                // a provider that cannot list here: the key will do
            }
        }
        return plain(key);
    }

    static String trim(double value) {
        return value == Math.rint(value) && Math.abs(value) < 1.0e12 ? Long.toString((long) value)
                : String.format(Locale.ROOT, "%.3g", value);
    }

    /** A live value with its unit: "1012 psig", "On", or a dash for no signal. */
    public static Component value(double value, String unit, boolean onOff) {
        if (Double.isNaN(value)) {
            return Component.translatable("link.bwr.panel.no_value");
        }
        if (onOff) {
            return Component.translatable(value >= 0.5 ? "link.bwr.panel.on" : "link.bwr.panel.off");
        }
        String number = Math.abs(value) >= 1000.0 || value == Math.rint(value)
                ? String.format(Locale.ROOT, "%.0f", value) : String.format(Locale.ROOT, Math.abs(value) >= 10.0 ? "%.1f" : "%.2f", value);
        return Component.literal(unit == null || unit.isEmpty() ? number : number + " " + unit);
    }

    /** What an input reads, in plain words. */
    public static Component source(InputSource source) {
        if (source instanceof PlantSource plant) {
            if (broken(plant.device())) {
                return Component.translatable("link.bwr.panel.reads_broken", plain(plant.key()), plant.device().getX(),
                        plant.device().getY(), plant.device().getZ());
            }
            Component base = Component.translatable("link.bwr.panel.reads", signalLabel(plant.device(), plant.key()),
                    machine(plant.device()));
            return plant.scale() != 1.0 || plant.offset() != 0.0
                    ? Component.translatable("link.bwr.panel.scaled", base, trim(plant.scale()), trim(plant.offset())) : base;
        }
        if (source instanceof CcPortSource cc) {
            return Component.translatable("link.bwr.panel.reads_port", plain(cc.key()),
                    dev.bwr.mod.panel.MachinePorts.format(cc.port()));
        }
        if (source instanceof ComponentSource reference) {
            return Component.translatable("link.bwr.panel.follows", reference(reference));
        }
        if (source instanceof RedstoneSource) {
            return Component.translatable("link.bwr.panel.reads_redstone");
        }
        if (source instanceof CcSource cc) {
            return Component.translatable(cc.awaiting() ? "link.bwr.panel.computer_waiting" : "link.bwr.panel.computer");
        }
        if (InputSources.KIND_NONE.equals(source.kind())) {
            return Component.translatable("link.bwr.panel.not_connected");
        }
        if (InputSources.KIND_CONSTANT.equals(source.kind())) {
            return Component.translatable("link.bwr.panel.fixed", trim(InputSources.save(source).getDouble("Value")));
        }
        return Component.translatable("link.bwr.panel.unreadable");
    }

    /** What an output sends, in plain words. {@code relay} words the moments as "on trip" and "on reset". */
    public static Component sink(OutputSink sink, boolean relay) {
        if (sink instanceof PlantSink plant) {
            if (broken(plant.device())) {
                return Component.translatable("link.bwr.panel.sends_broken", plain(plant.key()), plant.device().getX(),
                        plant.device().getY(), plant.device().getZ());
            }
            String label = commandLabel(plant.device(), plant.key());
            Component machine = machine(plant.device());
            if (plant.mode() == PlantSink.Mode.MOMENTARY) {
                return Component.translatable(relay ? "link.bwr.panel.sends_once_trip" : "link.bwr.panel.sends_once", label,
                        trim(plant.fixed()), machine);
            }
            return plant.scale() == 1.0
                    ? Component.translatable(relay ? "link.bwr.panel.sends_follow_trip" : "link.bwr.panel.sends_follow", label, machine)
                    : Component.translatable("link.bwr.panel.sends_follow_scaled", label, machine, trim(plant.scale()));
        }
        if (sink instanceof RedstoneSink redstone) {
            return Component.translatable("link.bwr.panel.sends_redstone", trim(redstone.scale()));
        }
        return Component.translatable("link.bwr.panel.unreadable");
    }

    /** "RLY1: State" of a referenced component output, or a plain "another part" when the client does not know it. */
    private static Component reference(ComponentSource reference) {
        Level level = level();
        if (level != null && level.isLoaded(reference.owner())
                && level.getBlockEntity(reference.owner()) instanceof PanelBlockEntity be) {
            PanelComponent target = be.component(reference.componentId());
            if (target != null && target.type() != null) {
                List<PortSpec> outputs = target.type().outputPorts(target.data());
                if (reference.output() >= 0 && reference.output() < outputs.size()) {
                    return Component.literal(target.label() + ": ")
                            .append(Component.translatable(outputs.get(reference.output()).labelKey()));
                }
                return Component.literal(target.label());
            }
        }
        return Component.translatable("link.bwr.panel.another_part");
    }
}
