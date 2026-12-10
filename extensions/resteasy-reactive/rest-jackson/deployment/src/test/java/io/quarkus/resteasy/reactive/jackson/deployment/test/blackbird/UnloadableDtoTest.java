package io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.RestAssured;

/**
 * A DTO reached from an endpoint signature that cannot be loaded at build time (here its superclass is not part of the
 * application, as with a type of an absent optional dependency) is skipped with a debug message; the build does not
 * fail and the other endpoints work.
 */
public class UnloadableDtoTest {

    @RegisterExtension
    static final QuarkusExtensionTest TEST = new QuarkusExtensionTest()
            // OptionalBase is deliberately left out of the application
            .withApplicationRoot(jar -> jar.addClasses(Resource.class, Holder.class, Unloadable.class, Loadable.class))
            .overrideConfigKey("quarkus.rest.jackson.optimization.enable-reflection-free-serializers", "true")
            .overrideConfigKey(
                    "quarkus.log.category.\"io.quarkus.resteasy.reactive.jackson.deployment.processor\".level", "DEBUG")
            .setLogRecordPredicate(record -> record.getMessage() != null
                    && record.getMessage().contains("cannot be loaded at build time"))
            .assertLogRecords(records -> assertThat(records)
                    .anySatisfy(record -> assertThat(record.getMessage()).contains(Unloadable.class.getName())));

    @Test
    void otherEndpointsWork() {
        RestAssured.get("/unloadable/loadable").then().statusCode(200).body("name", org.hamcrest.Matchers.is("ok"));
    }

    @Path("/unloadable")
    public static class Resource {
        @GET
        @Path("holder")
        public Holder holder() {
            return new Holder();
        }

        @GET
        @Path("loadable")
        public Loadable loadable() {
            return new Loadable();
        }
    }

    public static class Holder {
        public Unloadable unloadable;
    }

    public static class OptionalBase {
        public String base;
    }

    public static class Unloadable extends OptionalBase {
        public String name;
    }

    public static class Loadable {
        public String name = "ok";
    }
}
