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
     * Enable Jackson Blackbird codecs generated at build time for the classes serialized and deserialized by REST
     * endpoints. Blackbird decides which beans get a codec; a bean whose run-time mapper configuration differs from
     * the build-time one is handled by stock Jackson.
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
