package io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.devmode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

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

/**
 * An echo endpoint for {@link LiveReloadProbeDto}, and a {@code key=value} report of what served the last one in this
 * application instance: the accessor callers, the (de)serializer classes and their class loaders, and Blackbird's
 * lookups for the DTO.
 */
@Path("/live-reload-probe")
public class LiveReloadProbeResource {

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
    public String report() {
        Class<?> ser = mapper._serializationContext().findTypedValueSerializer(LiveReloadProbeDto.class, true).getClass();
        Class<?> deser = mapper._deserializationContext()
                .findRootValueDeserializer(mapper.constructType(LiveReloadProbeDto.class)).getClass();
        List<String> lookups = mapper.registeredModules().stream().filter(BlackbirdModule.class::isInstance)
                .map(module -> ((BlackbirdModule) module).prebakedCodecs()).filter(Objects::nonNull)
                .flatMap(codecs -> codecs.lookups().stream())
                .filter(lookup -> lookup.beanClassName().equals(LiveReloadProbeDto.class.getName()))
                .map(lookup -> lookup.direction() + (lookup.found() ? " found" : " not found")).sorted().toList();
        return "dto.loader=" + LiveReloadProbeDto.class.getClassLoader() + "\n"
                + "getter=" + LiveReloadProbeDto.lastGetterCaller + "\n"
                + "setter=" + LiveReloadProbeDto.lastSetterCaller + "\n"
                + "ser=" + ser.getName() + "\n"
                + "ser.loader=" + ser.getClassLoader() + "\n"
                + "deser=" + deser.getName() + "\n"
                + "deser.loader=" + deser.getClassLoader() + "\n"
                + "lookups=" + lookups + "\n"
                + "json.equal=" + mapper.writeValueAsString(last).equals(stockMapper().writeValueAsString(last)) + "\n";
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
}
