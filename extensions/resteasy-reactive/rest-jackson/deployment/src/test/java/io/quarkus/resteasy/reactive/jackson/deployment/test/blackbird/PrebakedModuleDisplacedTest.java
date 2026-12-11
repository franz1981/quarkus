package io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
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
import tools.jackson.module.blackbird.PrebakedCodecs;

/**
 * The application produces its own mapper, applies every customizer (the prebaked module included) and then
 * discovers the modules on the class path. The module with the prebaked codecs has a registration id of its own, so
 * Jackson keeps it next to Blackbird's discovered module (which installs nothing next to it): the DTO must still use
 * the prebaked codecs, and the startup warning of {@link PrebakedBlackbirdCustomizer} must not fire. The JSON is
 * correct.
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
                assertThat(records).isEmpty();
            });

    @Inject
    JsonMapper mapper;

    @Test
    void prebakedCodecsStayInUseAfterFindAndAddModules() {
        String body = RestAssured.given().contentType(ContentType.JSON).body("{\"name\":\"ada\",\"count\":2}")
                .post("/displaced/echo").then().statusCode(200).extract().asString();
        assertThat(body).isEqualTo("{\"count\":2,\"name\":\"ada\"}");
        List<String> modules = mapper.registeredModules().stream()
                .map(module -> module.getClass().getName()
                        + (module instanceof BlackbirdModule blackbird ? "(provider=" + blackbird.prebakedCodecs() + ")" : ""))
                .toList();
        System.out.println("DISPLACED-MODULES " + modules);
        // discovery found Blackbird (otherwise this test would not exercise it), and the prebaked module stayed
        assertThat(mapper.registeredModules()).anyMatch(
                module -> module instanceof BlackbirdModule blackbird && blackbird.prebakedCodecs() == null);
        PrebakedCodecs codecs = mapper.registeredModules().stream().filter(BlackbirdModule.class::isInstance)
                .map(module -> ((BlackbirdModule) module).prebakedCodecs()).filter(Objects::nonNull)
                .findFirst().orElseThrow();
        List<PrebakedCodecs.Lookup> lookups = codecs.lookups().stream()
                .filter(lookup -> lookup.beanClassName().equals(Dto.class.getName())).toList();
        System.out.println("DISPLACED-LOOKUPS " + lookups);
        assertThat(lookups).extracting(PrebakedCodecs.Lookup::direction)
                .containsExactlyInAnyOrder(PrebakedCodecs.Direction.SERIALIZER, PrebakedCodecs.Direction.DESERIALIZER);
        assertThat(lookups).extracting(PrebakedCodecs.Lookup::found).containsOnly(true);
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
