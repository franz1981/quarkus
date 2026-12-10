package io.quarkus.resteasy.reactive.jackson.runtime.serialisers;

import jakarta.annotation.PreDestroy;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Singleton;

import org.jboss.logging.Logger;

import io.quarkus.jackson.JsonMapperBuilderCustomizer;
import io.quarkus.runtime.StartupEvent;
import tools.jackson.databind.ObjectMapper;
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

    private static final String FLAG = "quarkus.rest.jackson.optimization.enable-reflection-free-serializers";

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

    void checkRegistration(@Observes StartupEvent event, Instance<ObjectMapper> mapper) {
        if (mapper.isResolvable() && !mapper.get().registeredModules().contains(module)) {
            LOG.warnf("%s is enabled, but the ObjectMapper bean does not use the Blackbird module with the prebaked codecs"
                    + " (another module or mapper replaced it); its modules: %s", FLAG,
                    mapper.get().registeredModules()
                            .stream().map(registered -> registered.getClass().getName()).toList());
        }
    }

    @PreDestroy
    void logLookups() {
        if (module.codecProvider() instanceof PrebakedCodecs codecs) {
            LOG.info(codecs.summary());
            if (!codecs.lookups().isEmpty()
                    && codecs.lookups().stream().noneMatch(lookup -> lookup.outcome() == PrebakedCodecs.Outcome.HIT)) {
                LOG.warnf("%s is enabled, but no bean used a prebaked codec: %s", FLAG, codecs.summary());
            }
            for (PrebakedCodecs.Lookup lookup : codecs.lookups()) {
                if (lookup.outcome() != PrebakedCodecs.Outcome.HIT) {
                    LOG.debugf("Blackbird codec lookup without a hit: %s", lookup);
                }
            }
        }
    }
}
