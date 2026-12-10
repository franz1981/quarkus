package io.quarkus.resteasy.reactive.jackson.deployment.processor;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import io.quarkus.resteasy.reactive.jackson.deployment.test.LiveReloadDto;

@Path("/dispatch")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class NativeDispatchResource {
    @POST
    public Values echo(Values values) {
        return values;
    }

    public static class Values {
        public Affected affected;
        public LiveReloadDto healthy;
    }

    public static class Affected extends LiveReloadDto {
    }
}
