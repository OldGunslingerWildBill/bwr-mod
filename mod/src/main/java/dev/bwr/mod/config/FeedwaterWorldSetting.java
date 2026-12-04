package dev.bwr.mod.config;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.bwr.mod.BwrMod;
import net.minecraft.commands.Commands;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * Whether this world uses the realistic feedwater heating model (FEEDWATER-HEATING.md), kept in the world's own saved data (the overworld's
 * {@code data/bwr_feedwater_heating.dat}), so a dedicated server and a singleplayer world behave alike and it never changes by itself.
 *
 * <p><b>How a world's age is told.</b> When the server has started, the overworld's data storage is asked for this entry. Present: the saved
 * choice stands. Absent: this is the first load under this version, and the world's age decides, by the overworld's game time, which a world
 * counts from creation and never resets: <b>0 ticks played = a brand-new level, REALISTIC; more = a world that existed before, SIMPLIFIED</b>.
 * The choice is written at once, so a world that was SIMPLIFIED on its first load is still SIMPLIFIED after a hundred more days. Change it
 * with {@code /bwr feedwaterheating realistic|simplified} (operators) or override it for every world with the {@code feedwaterHeatingModel}
 * option of bwr-gameplay.toml.
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID)
public final class FeedwaterWorldSetting extends SavedData {
    private static final String NAME = "bwr_feedwater_heating";
    private static final SavedData.Factory<FeedwaterWorldSetting> FACTORY = new SavedData.Factory<>(() -> new FeedwaterWorldSetting(true), FeedwaterWorldSetting::load);

    private static volatile boolean realisticWorld;

    private boolean realistic;

    private FeedwaterWorldSetting(boolean realistic) { this.realistic = realistic; }

    /** The choice for a world seen for the first time: a level that has not played a tick is new (REALISTIC), any other existed before (SIMPLIFIED). */
    public static boolean initialChoice(long overworldGameTime) { return overworldGameTime <= 0; }

    public static FeedwaterWorldSetting load(CompoundTag tag, HolderLookup.Provider provider) {
        return new FeedwaterWorldSetting(tag.getBoolean("Realistic"));
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        tag.putBoolean("Realistic", realistic);
        return tag;
    }

    public boolean realistic() { return realistic; }

    /** A setting through its saved tag and back (tests). */
    public static boolean throughTag(boolean realistic, HolderLookup.Provider provider) {
        return load(new FeedwaterWorldSetting(realistic).save(new CompoundTag(), provider), provider).realistic;
    }

    /** True when the running world uses the realistic model (false before a server has started). */
    public static boolean realisticWorld() { return realisticWorld; }

    /** Reads (or, on first load, decides and writes) the world's choice and makes it the running one. Returns it. */
    public static boolean start(ServerLevel overworld) {
        return start(overworld.getDataStorage(), overworld.getGameTime());
    }

    /** {@link #start(ServerLevel)} on any data storage (tests). */
    public static boolean start(net.minecraft.world.level.storage.DimensionDataStorage storage, long overworldGameTime) {
        realisticWorld = decide(storage, overworldGameTime);
        return realisticWorld;
    }

    /** The world's choice from its storage (written there on first sight), without making it the running one (tests). */
    public static boolean decide(net.minecraft.world.level.storage.DimensionDataStorage storage, long overworldGameTime) {
        var stored = storage.get(FACTORY, NAME);
        if (stored == null) {
            stored = new FeedwaterWorldSetting(initialChoice(overworldGameTime));
            storage.set(NAME, stored);
            stored.setDirty();
        }
        return stored.realistic;
    }

    /** Changes the world's choice (the command). */
    public static void set(ServerLevel overworld, boolean realistic) {
        var entry = overworld.getDataStorage().computeIfAbsent(FACTORY, NAME);
        entry.realistic = realistic;
        entry.setDirty();
        realisticWorld = realistic;
    }

    @SubscribeEvent public static void started(ServerStartedEvent event) {
        start(event.getServer().overworld());
    }

    @SubscribeEvent public static void stopped(ServerStoppedEvent event) {
        realisticWorld = false;
    }

    @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("bwr").requires(s -> s.hasPermission(2))
                .then(Commands.literal("feedwaterheating")
                        .executes(c -> {
                            c.getSource().sendSuccess(() -> Component.translatable("command.bwr.feedwaterheating.is", GameplayConfig.realisticFeedwaterHeating() ? "REALISTIC" : "SIMPLIFIED",
                                    realisticWorld ? "REALISTIC" : "SIMPLIFIED"), false);
                            return 1;
                        })
                        .then(Commands.argument("model", StringArgumentType.word())
                                .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(new String[] {"realistic", "simplified"}, b))
                                .executes(c -> {
                                    String m = StringArgumentType.getString(c, "model");
                                    boolean realistic = m.equalsIgnoreCase("realistic");
                                    if (!realistic && !m.equalsIgnoreCase("simplified")) {
                                        c.getSource().sendFailure(Component.translatable("command.bwr.feedwaterheating.unknown", m));
                                        return 0;
                                    }
                                    MinecraftServer server = c.getSource().getServer();
                                    set(server.overworld(), realistic);
                                    c.getSource().sendSuccess(() -> Component.translatable("command.bwr.feedwaterheating.set", realistic ? "REALISTIC" : "SIMPLIFIED"), true);
                                    return 1;
                                }))));
    }
}
