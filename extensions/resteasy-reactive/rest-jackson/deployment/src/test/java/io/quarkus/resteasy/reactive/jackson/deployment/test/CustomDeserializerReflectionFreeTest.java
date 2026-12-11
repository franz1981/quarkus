package io.quarkus.resteasy.reactive.jackson.deployment.test;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.is;

import jakarta.inject.Singleton;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.jackson.JsonMapperBuilderCustomizer;
import io.quarkus.test.QuarkusExtensionTest;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;

/**
 * With the optimization enabled, a deserializer that a {@link JsonMapperBuilderCustomizer} registers on the mapper is
 * still used for the properties of a request body.
 */
public class CustomDeserializerReflectionFreeTest {

    @RegisterExtension
    static QuarkusExtensionTest test = new QuarkusExtensionTest()
            .overrideConfigKey("quarkus.rest.jackson.optimization.enable-reflection-free-serializers", "true")
            .withApplicationRoot(jar -> jar.addClasses(TestResource.class, TestDto.class, TrimmingCustomizer.class));

    @Test
    public void customDeserializerRegisteredOnTheMapperIsUsed() {
        given().contentType(MediaType.APPLICATION_JSON)
                .body("{\"nickname\":\"  nick  \"}")
                .post("/custom-deserializer")
                .then()
                .statusCode(200)
                .body("nickname", is("nick"));
    }

    @Path("/custom-deserializer")
    public static class TestResource {

        @POST
        @Consumes(MediaType.APPLICATION_JSON)
        @Produces(MediaType.APPLICATION_JSON)
        public TestDto echo(TestDto dto) {
            return dto;
        }
    }

    public static class TestDto {

        private String nickname;

        public String getNickname() {
            return nickname;
        }

        public void setNickname(String nickname) {
            this.nickname = nickname;
        }
    }

    @Singleton
    public static class TrimmingCustomizer implements JsonMapperBuilderCustomizer {

        @Override
        public void customize(JsonMapper.Builder builder) {
            SimpleModule module = new SimpleModule();
            module.addDeserializer(String.class, new ValueDeserializer<String>() {
                @Override
                public String deserialize(JsonParser p, DeserializationContext ctxt) {
                    return p.getString().trim();
                }
            });
            builder.addModule(module);
        }
    }
}
