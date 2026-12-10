package io.quarkus.resteasy.reactive.jackson.runtime.serialisers;

import jakarta.inject.Singleton;

import io.quarkus.jackson.JsonMapperBuilderCustomizer;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.module.blackbird.BlackbirdModule;

/**
 * Adds Blackbird with the codecs prebaked at build time. Blackbird alone decides, per bean, whether a prebaked codec
 * matches this mapper; any other bean is handled by stock Jackson.
 */
@Singleton
public class PrebakedBlackbirdCustomizer implements JsonMapperBuilderCustomizer {

    @Override
    public void customize(JsonMapper.Builder builder) {
        builder.addModule(BlackbirdModule.withPrebakedCodecs());
    }

    @Override
    public int priority() {
        // Last, as at build time, where StaticCodecGenerator adds Blackbird after the mapper's own configuration.
        return MINIMUM_PRIORITY;
    }
}
