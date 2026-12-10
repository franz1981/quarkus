package io.quarkus.resteasy.reactive.jackson.runtime.serialisers;

import jakarta.annotation.PreDestroy;
import jakarta.inject.Singleton;

import org.jboss.logging.Logger;

import io.quarkus.jackson.JsonMapperBuilderCustomizer;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.module.blackbird.BlackbirdModule;
import tools.jackson.module.blackbird.PrebakedCodecs;

/**
 * Adds Blackbird with the codecs prebaked at build time. Blackbird alone decides, per bean, whether a prebaked codec
 * matches this mapper; any other bean is handled by stock Jackson. Blackbird's record of those decisions is logged
 * when the application stops.
 */
@Singleton
public class PrebakedBlackbirdCustomizer implements JsonMapperBuilderCustomizer {

    private static final Logger LOG = Logger.getLogger(PrebakedBlackbirdCustomizer.class);

    private final BlackbirdModule module = BlackbirdModule.withPrebakedCodecs();

    @Override
    public void customize(JsonMapper.Builder builder) {
        builder.addModule(module);
    }

    @Override
    public int priority() {
        // Last, as at build time, where StaticCodecGenerator adds Blackbird after the mapper's own configuration.
        return MINIMUM_PRIORITY;
    }

    @PreDestroy
    void logLookups() {
        if (module.codecProvider() instanceof PrebakedCodecs codecs) {
            LOG.info(codecs.summary());
            for (PrebakedCodecs.Lookup lookup : codecs.lookups()) {
                if (lookup.outcome() != PrebakedCodecs.Outcome.HIT) {
                    LOG.debugf("Blackbird codec lookup without a hit: %s", lookup);
                }
            }
        }
    }
}
