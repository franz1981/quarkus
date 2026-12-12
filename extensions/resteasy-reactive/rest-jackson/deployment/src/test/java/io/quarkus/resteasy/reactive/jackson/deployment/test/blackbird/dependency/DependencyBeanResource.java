package io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.dependency;

import java.util.List;
import java.util.Objects;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;

import io.vertx.core.net.TcpConfig;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.module.blackbird.BlackbirdModule;

@Path("/dependency-bean")
public class DependencyBeanResource {

    /** An application class whose property is a bean class of a dependency (Vert.x), not of the application. */
    public static class Holder {
        public String name;
        public TcpConfig tcp;
    }

    @Inject
    JsonMapper mapper;

    @POST
    public Holder echo(Holder holder) {
        return holder;
    }

    /** Blackbird's lookups of the dependency class, as "DIRECTION found". */
    @GET
    @Path("/lookups")
    public List<String> lookups() {
        return mapper.registeredModules().stream().filter(BlackbirdModule.class::isInstance)
                .map(module -> ((BlackbirdModule) module).prebakedCodecs()).filter(Objects::nonNull)
                .flatMap(codecs -> codecs.lookups().stream())
                .filter(lookup -> lookup.beanClassName().equals(TcpConfig.class.getName()))
                .map(lookup -> lookup.direction() + " " + lookup.found()).sorted().toList();
    }

    @GET
    @Path("/same-loader")
    public boolean sameLoader() {
        return TcpConfig.class.getClassLoader() == Holder.class.getClassLoader();
    }
}
