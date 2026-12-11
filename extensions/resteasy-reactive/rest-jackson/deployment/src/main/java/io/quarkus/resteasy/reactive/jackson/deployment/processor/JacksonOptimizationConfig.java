package io.quarkus.resteasy.reactive.jackson.deployment.processor;

import java.util.function.BooleanSupplier;

import io.quarkus.runtime.annotations.ConfigPhase;
import io.quarkus.runtime.annotations.ConfigRoot;
import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/**
 * Jackson optimization configuration.
 */
@ConfigMapping(prefix = "quarkus.rest.jackson.optimization")
@ConfigRoot(phase = ConfigPhase.BUILD_TIME)
public interface JacksonOptimizationConfig {

    /**
     * Generate Jackson Blackbird serializers and deserializers at build time for the classes that REST endpoints
     * return or accept and the application classes reachable from them. At run time, a class that the application's
     * mapper plans differently from the build-time mapper (configured from {@code quarkus.jackson.*} only) is handled by
     * stock Jackson. The property keeps the name it had when it enabled reflection-free serializers.
     */
    @WithDefault("false")
    boolean enableReflectionFreeSerializers();

    class IsReflectionFreeSerializersEnabled implements BooleanSupplier {
        JacksonOptimizationConfig config;

        public boolean getAsBoolean() {
            return config.enableReflectionFreeSerializers();
        }
    }
}
