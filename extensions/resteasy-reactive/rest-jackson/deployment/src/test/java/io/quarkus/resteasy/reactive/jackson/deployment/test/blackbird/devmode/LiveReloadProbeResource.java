package io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.devmode;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;

import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import io.quarkus.jackson.JsonMapperBuilderCustomizer;
import io.quarkus.resteasy.reactive.jackson.runtime.serialisers.PrebakedBlackbirdCustomizer;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.module.blackbird.BlackbirdModule;
import tools.jackson.module.blackbird.PrebakedCodecs;

/**
 * An echo endpoint for {@link LiveReloadProbeDto}, and a {@code key=value} report of what served it in this
 * application instance: the accessor callers, the (de)serializer classes and their class loaders, the class loader
 * and index classes the prebaked codec provider reads, Blackbird's lookup record, and whether the class loaders of
 * the previous application instances (live reloads) have been collected.
 */
@Path("/live-reload-probe")
public class LiveReloadProbeResource {

    // a JDK-owned map shared by every application instance of the JVM, holding only weak references
    private static final String LOADER_KEY = "prebaked-live-reload-loader@";

    // the mode and restart of each recorded loader, as a String (holds no reference to the loader)
    private static final String NAME_KEY = "prebaked-live-reload-name@";

    static volatile LiveReloadProbeDto last;

    @Inject
    JsonMapper mapper;

    @Inject
    Instance<JsonMapperBuilderCustomizer> customizers;

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public LiveReloadProbeDto echo(LiveReloadProbeDto dto) {
        last = dto;
        return dto;
    }

    @GET
    @Path("/report")
    @Produces(MediaType.TEXT_PLAIN)
    public String report() throws Exception {
        StringBuilder report = new StringBuilder();
        ClassLoader appLoader = LiveReloadProbeDto.class.getClassLoader();
        line(report, "tccl", describe(Thread.currentThread().getContextClassLoader()));
        line(report, "dto.loader", describe(appLoader));
        line(report, "blackbird.loader", describe(BlackbirdModule.class.getClassLoader()));
        line(report, "getter", LiveReloadProbeDto.lastGetterCaller);
        line(report, "setter", LiveReloadProbeDto.lastSetterCaller);
        Class<?> ser = mapper._serializationContext().findTypedValueSerializer(LiveReloadProbeDto.class, true).getClass();
        Class<?> deser = mapper._deserializationContext()
                .findRootValueDeserializer(mapper.constructType(LiveReloadProbeDto.class)).getClass();
        line(report, "ser", ser.getName());
        line(report, "ser.loader", describe(ser.getClassLoader()));
        line(report, "deser", deser.getName());
        line(report, "deser.loader", describe(deser.getClassLoader()));

        PrebakedCodecs codecs = mapper.registeredModules().stream().filter(BlackbirdModule.class::isInstance)
                .map(module -> ((BlackbirdModule) module).prebakedCodecs()).filter(Objects::nonNull)
                .findFirst().orElse(null);
        if (codecs == null) {
            line(report, "provider", "none");
        } else {
            line(report, "provider", "PrebakedCodecs@" + Integer.toHexString(System.identityHashCode(codecs)));
            line(report, "summary", codecs.summary());
            line(report, "lookups", codecs.lookups().stream()
                    .filter(lookup -> lookup.beanClassName().equals(LiveReloadProbeDto.class.getName()))
                    .map(lookup -> lookup.direction() + ":" + (lookup.used() ? "HIT" : "NOT_USED")).sorted().toList()
                    .toString());
            // diagnostic only: Blackbird exposes neither the class loader it scans nor the index classes it found
            Field loaderField = PrebakedCodecs.class.getDeclaredField("_loader");
            loaderField.setAccessible(true);
            line(report, "provider.loader", describe((ClassLoader) loaderField.get(codecs)));
            Field loadedField = PrebakedCodecs.class.getDeclaredField("_loaded");
            loadedField.setAccessible(true);
            Object loaded = loadedField.get(codecs);
            Method byKey = loaded.getClass().getDeclaredMethod("byKey");
            byKey.setAccessible(true);
            TreeSet<String> indexes = new TreeSet<>();
            for (Object entry : ((Map<?, ?>) byKey.invoke(loaded)).values()) {
                Method index = entry.getClass().getDeclaredMethod("index");
                index.setAccessible(true);
                Class<?> indexClass = index.invoke(entry).getClass();
                indexes.add(indexClass.getName() + " in " + describe(indexClass.getClassLoader()));
            }
            line(report, "indexes", indexes.toString());
        }

        if (last != null) {
            String served = mapper.writeValueAsString(last);
            String stock = stockMapper().writeValueAsString(last);
            line(report, "json.served", served);
            line(report, "json.stock", stock);
            line(report, "json.equal", String.valueOf(served.equals(stock)));
        }

        // class loaders of earlier application instances: still reachable after a few full GCs?
        String ownKey = LOADER_KEY + Integer.toHexString(System.identityHashCode(appLoader));
        List<String> earlier = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            System.gc();
            Thread.sleep(100);
        }
        for (Map.Entry<Object, Object> entry : new ArrayList<>(System.getProperties().entrySet())) {
            if (entry.getKey() instanceof String key && key.startsWith(LOADER_KEY) && !key.equals(ownKey)
                    && entry.getValue() instanceof WeakReference<?> reference) {
                Object loader = reference.get();
                earlier.add(key.substring(LOADER_KEY.length()) + "="
                        + (loader == null ? "collected" : "alive(" + describe((ClassLoader) loader) + ")"));
            }
        }
        Collections.sort(earlier);
        line(report, "earlier.loaders", earlier.toString());
        line(report, "foreign.threads", foreignThreads(appLoader).toString());
        dumpHeapOnce(codecs == null ? "prebaked " : "stock ");
        System.getProperties().putIfAbsent(ownKey, new WeakReference<>(appLoader));
        System.getProperties().putIfAbsent(NAME_KEY + Integer.toHexString(System.identityHashCode(appLoader)),
                (codecs == null ? "stock " : "prebaked ") + describe(appLoader).replaceAll(".*(restart no:\\d+).*", "$1"));
        return report.toString();
    }

    // diagnostic: live threads whose class or context class loader is a Quarkus class loader not of this application
    private static List<String> foreignThreads(ClassLoader appLoader) {
        java.util.Set<ClassLoader> own = new java.util.HashSet<>();
        for (ClassLoader loader = appLoader; loader != null; loader = loader.getParent()) {
            own.add(loader);
        }
        List<String> threads = new ArrayList<>();
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            ClassLoader classLoader = thread.getClass().getClassLoader();
            ClassLoader tccl = thread.getContextClassLoader();
            if ((isQuarkus(classLoader) && !own.contains(classLoader)) || (isQuarkus(tccl) && !own.contains(tccl))) {
                threads.add(thread.getName() + " " + thread.getState() + " class.loader=" + classLoader + " tccl=" + tccl);
            }
        }
        Collections.sort(threads);
        return threads;
    }

    private static boolean isQuarkus(ClassLoader loader) {
        return loader != null && loader.getClass().getName().contains("QuarkusClassLoader");
    }

    // diagnostic: one heap dump per JVM, the first time a loader recorded by the other mode is still alive
    private static void dumpHeapOnce(String otherMode) throws Exception {
        String dir = System.getProperty("loadercheck.heapdump.dir");
        if (dir == null || System.getProperties().containsKey("loadercheck.dumped")) {
            return;
        }
        for (Map.Entry<Object, Object> entry : new ArrayList<>(System.getProperties().entrySet())) {
            if (entry.getKey() instanceof String key && key.startsWith(LOADER_KEY)
                    && entry.getValue() instanceof WeakReference<?> reference && reference.get() != null
                    && System.getProperties().get(NAME_KEY + key.substring(LOADER_KEY.length())) instanceof String name
                    && name.startsWith(otherMode)) {
                System.getProperties().put("loadercheck.dumped", "true");
                java.nio.file.Path dump = java.nio.file.Path.of(dir, "in-app-" + ProcessHandle.current().pid() + ".hprof");
                java.nio.file.Files.createDirectories(dump.getParent());
                java.lang.management.ManagementFactory
                        .getPlatformMXBean(com.sun.management.HotSpotDiagnosticMXBean.class).dumpHeap(dump.toString(), true);
                System.out.println("LOADER-CHECK in-app heap dump " + dump + " (alive: " + name + ")");
                return;
            }
        }
    }

    private JsonMapper stockMapper() {
        List<JsonMapperBuilderCustomizer> sorted = new ArrayList<>();
        for (JsonMapperBuilderCustomizer customizer : customizers) {
            if (!(customizer instanceof PrebakedBlackbirdCustomizer)) {
                sorted.add(customizer);
            }
        }
        Collections.sort(sorted);
        JsonMapper.Builder builder = JsonMapper.builder();
        for (JsonMapperBuilderCustomizer customizer : sorted) {
            customizer.customize(builder);
        }
        return builder.build();
    }

    private static String describe(ClassLoader loader) {
        // QuarkusClassLoader's toString has its name and identity hash
        return loader == null ? "bootstrap" : loader.toString();
    }

    private static void line(StringBuilder report, String key, String value) {
        report.append(key).append('=').append(value).append('\n');
    }
}
