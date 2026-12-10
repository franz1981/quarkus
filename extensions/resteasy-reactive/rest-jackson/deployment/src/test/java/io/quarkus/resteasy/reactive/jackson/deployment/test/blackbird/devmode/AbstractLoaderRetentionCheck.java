package io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.devmode;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.lang.management.ManagementFactory;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;

import com.sun.management.HotSpotDiagnosticMXBean;

/**
 * Diagnostic, not a feature test: reports which application class loaders recorded by
 * {@link LiveReloadProbeResource} (weak references in {@code System.getProperties()}) are still reachable when no
 * application runs. Subclasses only exist to be ordered by name around the dev-mode tests (surefire
 * {@code runOrder}).
 * <p>
 * Controls for the check itself, recorded under the same key prefix so the in-app report lists them too: a class
 * loader that defined and instantiated a class and is kept in a static field (must be reported alive), and one that
 * did the same and was dropped (must be reported collected).
 */
public abstract class AbstractLoaderRetentionCheck {

    static final String LOADER_KEY = "prebaked-live-reload-loader@";
    static final String NAME_KEY = "prebaked-live-reload-name@";

    // positive control: strongly reachable for the life of the JVM
    private static ClassLoader kept;

    @Test
    public void reportLoaders() throws Exception {
        String me = getClass().getSimpleName();
        Properties properties = System.getProperties();
        if (!properties.containsKey(LOADER_KEY + "control-kept")) {
            kept = controlLoader("control-kept");
            properties.put(LOADER_KEY + "control-kept", new WeakReference<>(kept));
            properties.put(LOADER_KEY + "control-dropped", new WeakReference<>(controlLoader("control-dropped")));
        }
        for (int i = 0; i < 5; i++) {
            System.gc();
            Thread.sleep(100);
        }
        Map<String, String> states = new TreeMap<>();
        for (Map.Entry<Object, Object> entry : new ArrayList<>(properties.entrySet())) {
            if (entry.getKey() instanceof String key && key.startsWith(LOADER_KEY)
                    && entry.getValue() instanceof WeakReference<?> reference) {
                String id = key.substring(LOADER_KEY.length());
                Object name = properties.get(NAME_KEY + id);
                states.put(id, (name == null ? id : name) + " " + (reference.get() == null ? "collected" : "alive"));
            }
        }
        boolean applicationLoaderAlive = false;
        for (Map.Entry<String, String> state : states.entrySet()) {
            System.out.println("LOADER-CHECK " + me + " " + state.getKey() + " " + state.getValue());
            applicationLoaderAlive |= !state.getKey().startsWith("control-") && state.getValue().endsWith(" alive");
        }
        for (String thread : quarkusLoaderThreads(null)) {
            System.out.println("LOADER-CHECK " + me + " thread " + thread);
        }
        System.out.println("LOADER-CHECK " + me + " jvm SoftRefLRUPolicyMSPerMB="
                + ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class).getVMOption("SoftRefLRUPolicyMSPerMB")
                        .getValue());
        assertThat(states.get("control-kept")).endsWith(" alive");
        assertThat(states.get("control-dropped")).endsWith(" collected");

        String dumpDir = System.getProperty("loadercheck.heapdump.dir");
        if (dumpDir != null && applicationLoaderAlive && getClass() == QLoaderCheckMiddleTest.class) {
            Path dump = Path.of(dumpDir, me + "-" + ProcessHandle.current().pid() + ".hprof");
            Files.createDirectories(dump.getParent());
            Files.deleteIfExists(dump);
            ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class).dumpHeap(dump.toString(), true);
            System.out.println("LOADER-CHECK " + me + " heap dump " + dump);
        }
    }

    /**
     * Live threads whose class or context class loader is a Quarkus class loader other than {@code current} and its
     * ancestors: name, state, thread class loader, context class loader.
     */
    static java.util.List<String> quarkusLoaderThreads(ClassLoader current) {
        java.util.Set<ClassLoader> own = new java.util.HashSet<>();
        for (ClassLoader loader = current; loader != null; loader = loader.getParent()) {
            own.add(loader);
        }
        java.util.List<String> threads = new ArrayList<>();
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            ClassLoader classLoader = thread.getClass().getClassLoader();
            ClassLoader tccl = thread.getContextClassLoader();
            if ((isQuarkus(classLoader) && !own.contains(classLoader)) || (isQuarkus(tccl) && !own.contains(tccl))) {
                threads.add(thread.getName() + " " + thread.getState() + " class.loader=" + classLoader + " tccl=" + tccl);
            }
        }
        java.util.Collections.sort(threads);
        return threads;
    }

    private static boolean isQuarkus(ClassLoader loader) {
        return loader != null && loader.getClass().getName().contains("QuarkusClassLoader");
    }

    private static ClassLoader controlLoader(String name) throws Exception {
        ControlLoader loader = new ControlLoader(name);
        String resource = ControlPayload.class.getName().replace('.', '/') + ".class";
        byte[] bytes;
        try (InputStream in = AbstractLoaderRetentionCheck.class.getClassLoader().getResourceAsStream(resource)) {
            bytes = in.readAllBytes();
        }
        Class<?> payload = loader.define(bytes);
        assertThat(payload.getClassLoader()).isSameAs(loader);
        payload.getDeclaredConstructor().newInstance();
        return loader;
    }

    public static class ControlPayload {
    }

    static final class ControlLoader extends ClassLoader {

        ControlLoader(String name) {
            super(name, AbstractLoaderRetentionCheck.class.getClassLoader());
        }

        Class<?> define(byte[] bytes) {
            return defineClass(null, bytes, 0, bytes.length);
        }

        @Override
        public String toString() {
            return getName();
        }
    }
}
