package dev.bwr.mod.devtest;

import com.mojang.logging.LogUtils;
import net.minecraft.gametest.framework.GameTestRegistry;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.gametest.framework.GameTest;
import dev.bwr.mod.BwrMod;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import org.objectweb.asm.Type;
import org.slf4j.Logger;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Developer-only finer GameTest filter: {@code -PbwrGameTests=<list>} (system property {@code bwr.gameTests}) keeps only the registered
 * GameTests whose test CLASS simple name or whose method name starts with one of the comma-separated entries (case ignored; an entry
 * {@code Class.method} matches that test's full name by prefix), in any namespace. Without the property nothing here runs.
 *
 * <p>NeoForge's game test server registers the tests in its main, then hands {@link GameTestRegistry#getAllTestFunctions()} (the live list)
 * to {@code GameTestServer.create}, which copies it only after the datapacks are loaded. The first reload-listener event of that load
 * is therefore the hook: it trims the live list, prints how many tests were selected, and stops the run if there are none.
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID)
public final class GameTestFilter {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static boolean done;

    private GameTestFilter() {}

    /**
     * The hook. This class subscribes itself (it is found by its annotation, as every other class of the harness is) so that nothing
     * in the mod proper names it: the whole {@code devtest} package is stripped from the published jar, and a call from the mod's
     * constructor (as alpha.62 first had it) stops the released mod from loading with a {@code NoClassDefFoundError}.
     */
    @SubscribeEvent
    public static void onReloadListeners(AddReloadListenerEvent event) {
        String spec = System.getProperty("bwr.gameTests");
        if (spec == null || spec.isBlank()) return;
        apply(spec);
    }

    private static synchronized void apply(String spec) {
        if (done) return;
        List<String> tokens = Arrays.stream(spec.split(",")).map(s -> s.trim().toLowerCase(Locale.ROOT)).filter(s -> !s.isEmpty()).toList();
        var all = GameTestRegistry.getAllTestFunctions();
        if (all.isEmpty()) return; // not the game test server's registry yet
        done = true;
        int before = all.size();
        Map<String, List<String>> classesOf = classesByMethod();
        all.removeIf(f -> !matches(f, classesOf, tokens));
        LOGGER.info("BWR GAMETEST FILTER {}: selected {} of {} tests", tokens, all.size(), before);
        if (all.isEmpty()) {
            LOGGER.error("BWR GAMETEST FILTER selected ZERO tests for {}: check the class or method names", tokens);
            System.exit(3);
        }
        all.forEach(f -> LOGGER.info("BWR GAMETEST FILTER selected {}", f.testName()));
    }

    /** Test names carry no class when the class is {@code @PrefixGameTestTemplate(false)} (most of ours), so the class comes from the holder classes: lower-case method name to the simple names of the classes that have it. */
    private static Map<String, List<String>> classesByMethod() {
        Map<String, List<String>> map = new HashMap<>();
        Type holder = Type.getType(GameTestHolder.class);
        ModList.get().getAllScanData().forEach(data -> data.getAnnotations().stream().filter(a -> holder.equals(a.annotationType())).forEach(a -> {
            try {
                Class<?> c = Class.forName(a.clazz().getClassName(), false, GameTestFilter.class.getClassLoader());
                for (Method m : c.getDeclaredMethods()) {
                    if (m.isAnnotationPresent(GameTest.class))
                        map.computeIfAbsent(m.getName().toLowerCase(Locale.ROOT), k -> new ArrayList<>()).add(c.getSimpleName().toLowerCase(Locale.ROOT));
                }
            } catch (ReflectiveOperationException | LinkageError e) {
                LOGGER.warn("BWR GAMETEST FILTER could not read {}: {}", a.clazz().getClassName(), e.toString());
            }
        }));
        return map;
    }

    private static boolean matches(TestFunction f, Map<String, List<String>> classesOf, List<String> tokens) {
        String name = f.testName().toLowerCase(Locale.ROOT); // "method", or "class.method" when the class prefixes its tests
        int dot = name.lastIndexOf('.');
        String method = dot < 0 ? name : name.substring(dot + 1);
        List<String> classes = new ArrayList<>(classesOf.getOrDefault(method, List.of()));
        if (dot >= 0) classes.add(name.substring(0, dot));
        for (String t : tokens) {
            if (method.startsWith(t)) return true;
            for (String c : classes) {
                if (c.startsWith(t) || (c + "." + method).startsWith(t)) return true;
            }
        }
        return false;
    }
}
