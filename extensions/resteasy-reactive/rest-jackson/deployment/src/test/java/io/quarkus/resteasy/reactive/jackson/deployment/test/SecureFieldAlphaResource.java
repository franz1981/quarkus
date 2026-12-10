package io.quarkus.resteasy.reactive.jackson.deployment.test;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import io.quarkus.resteasy.reactive.jackson.SecureField;

@Path("/alpha")
public class SecureFieldAlphaResource {
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public Alpha get() {
        return new Alpha();
    }

    public static class Alpha {
        public String name = "alpha";
        public String someField = "ALPHA";
        @SecureField(rolesAllowed = "admin")
        public String adminOnly = "alpha-admin-only";
    }
}
