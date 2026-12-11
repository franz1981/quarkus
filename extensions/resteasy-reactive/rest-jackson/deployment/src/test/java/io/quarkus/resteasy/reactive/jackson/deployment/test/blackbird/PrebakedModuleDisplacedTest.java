package io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.logging.Level;

import jakarta.enterprise.inject.Produces;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.arc.All;
import io.quarkus.jackson.JsonMapperBuilderCustomizer;
import io.quarkus.resteasy.reactive.jackson.runtime.serialisers.PrebakedBlackbirdCustomizer;
import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.module.blackbird.BlackbirdModule;

/**
 * Positive control for the startup warning of {@link PrebakedBlackbirdCustomizer}: the application produces its own
 * mapper, applies every customizer (the prebaked module included) and then discovers the modules on the class path.
 * Blackbird's discovered module has the registration id of {@link BlackbirdModule}, so Jackson keeps it instead of
 * the module with the prebaked codecs: the warning must say so, once. The JSON is still correct.
 */
public class PrebakedModuleDisplacedTest {

    @RegisterExtension
    static final QuarkusExtensionTest TEST = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(Resource.class, Dto.class, UserMapperProducer.class))
            .overrideConfigKey("quarkus.rest.jackson.optimization.enable-reflection-free-serializers", "true")
            .setLogRecordPredicate(record -> record.getLoggerName().equals(PrebakedBlackbirdCustomizer.class.getName())
                    && record.getLevel().intValue() >= Level.WARNING.intValue())
            .assertLogRecords(records -> {
                records.forEach(record -> System.out.println("DISPLACED-WARN " + record.getMessage() + " "
                        + Arrays.toString(record.getParameters())));
                assertThat(records).hasSize(1);
                assertThat(records.get(0).getMessage())
                        .contains("does not use the Blackbird module with the prebaked codecs");
            });

    @Inject
    JsonMapper mapper;

    @Test
    void warnsAndStillServesCorrectJson() {
        String body = RestAssured.given().contentType(ContentType.JSON).body("{\"name\":\"ada\",\"count\":2}")
                .post("/displaced/echo").then().statusCode(200).extract().asString();
        assertThat(body).isEqualTo("{\"count\":2,\"name\":\"ada\"}");
        List<String> modules = mapper.registeredModules().stream()
                .map(module -> module.getClass().getName()
                        + (module instanceof BlackbirdModule blackbird ? "(provider=" + blackbird.prebakedCodecs() + ")" : ""))
                .toList();
        System.out.println("DISPLACED-MODULES " + modules);
        assertThat(mapper.registeredModules()).noneMatch(
                module -> module instanceof BlackbirdModule blackbird && blackbird.prebakedCodecs() != null);
        assertThat(modules).anyMatch(module -> module.startsWith("tools.jackson.module.blackbird."));
    }

    @Singleton
    public static class UserMapperProducer {
        @Produces
        @Singleton
        JsonMapper userMapper(@All List<JsonMapperBuilderCustomizer> customizers) {
            List<JsonMapperBuilderCustomizer> sorted = new ArrayList<>(customizers);
            Collections.sort(sorted);
            JsonMapper.Builder builder = JsonMapper.builder();
            sorted.forEach(customizer -> customizer.customize(builder));
            return builder.findAndAddModules().build();
        }
    }

    @Path("/displaced")
    public static class Resource {
        @POST
        @Path("/echo")
        public Dto echo(Dto dto) {
            return dto;
        }
    }

    public static class Dto {
        public String name;
        public int count;
    }
}
