package io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;

import org.junit.jupiter.api.Test;

import io.quarkus.jackson.JsonMapperBuilderCustomizer;
import io.quarkus.resteasy.reactive.jackson.runtime.serialisers.PrebakedBlackbirdCustomizer;
import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.module.blackbird.BlackbirdModule;
import tools.jackson.module.blackbird.CodecProvider;
import tools.jackson.module.blackbird.PrebakedCodecs;

/**
 * With a {@code quarkus.jackson.*} setting that can change how Jackson plans a bean, the build-time mapper must plan
 * the DTOs like the run-time mapper: the DTOs use prebaked codecs (Blackbird's lookup record says HIT), and the
 * output equals stock Jackson configured the same way (all customizers but the prebaked Blackbird one). One subclass
 * per setting, as each needs its own build.
 */
public abstract class AbstractJacksonConfigPrebakedTest {

    static QuarkusExtensionTest withConfig(String key, String value) {
        return new QuarkusExtensionTest()
                .withApplicationRoot(jar -> jar.addClasses(Resource.class, Dto.class, Item.class, Color.class,
                        AbstractJacksonConfigPrebakedTest.class))
                .overrideConfigKey("quarkus.rest.jackson.optimization.enable-reflection-free-serializers", "true")
                .overrideConfigKey(key, value);
    }

    @Inject
    JsonMapper mapper;

    @Inject
    @Any
    Instance<JsonMapperBuilderCustomizer> customizers;

    @Test
    void dtosUsePrebakedCodecsAndOutputEqualsStock() {
        JsonMapper stock = stockMapper();
        String json = stock.writeValueAsString(Dto.sample());
        String body = RestAssured.given().contentType(ContentType.JSON).body(json).post("/config/echo")
                .then().statusCode(200).extract().asString();
        System.out.println("CONFIG-PREBAKED " + getClass().getSimpleName() + " body=" + body);
        assertThat(body).isEqualTo(stock.writeValueAsString(stock.readValue(json, Dto.class)));
        checkBody(body);

        List<PrebakedCodecs.Lookup> lookups = prebakedCodecs().lookups().stream()
                .filter(lookup -> lookup.beanClassName().equals(Dto.class.getName())
                        || lookup.beanClassName().equals(Item.class.getName()))
                .toList();
        System.out.println("CONFIG-PREBAKED " + getClass().getSimpleName() + " " + lookups);
        assertThat(lookups).extracting(PrebakedCodecs.Lookup::outcome).containsOnly(PrebakedCodecs.Outcome.HIT);
        assertThat(lookups).extracting(lookup -> lookup.beanClassName() + "/" + lookup.direction())
                .contains(Dto.class.getName() + "/" + CodecProvider.Direction.SERIALIZER,
                        Dto.class.getName() + "/" + CodecProvider.Direction.DESERIALIZER,
                        Item.class.getName() + "/" + CodecProvider.Direction.SERIALIZER,
                        Item.class.getName() + "/" + CodecProvider.Direction.DESERIALIZER);
    }

    /** A check of the body against the setting itself, not only against stock Jackson configured the same way. */
    void checkBody(String body) {
    }

    private PrebakedCodecs prebakedCodecs() {
        return mapper.registeredModules().stream().filter(BlackbirdModule.class::isInstance)
                .map(module -> ((BlackbirdModule) module).codecProvider()).map(PrebakedCodecs.class::cast)
                .findFirst().orElseThrow();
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
        sorted.forEach(customizer -> customizer.customize(builder));
        return builder.build();
    }

    @Path("/config")
    public static class Resource {
        @POST
        @Path("/echo")
        public Dto echo(Dto dto) {
            return dto;
        }
    }

    public enum Color {
        RED,
        GREEN
    }

    public static class Item {
        public String label;
    }

    public static class Dto {
        public String firstName;
        public String nickname;
        public Color color;
        public Item item;
        public final String code;
        private final List<String> tags = new ArrayList<>();

        public Dto() {
            this.code = "default";
        }

        public List<String> getTags() {
            return tags;
        }

        static Dto sample() {
            Dto dto = new Dto();
            dto.firstName = "Ada";
            dto.color = Color.GREEN;
            dto.item = new Item();
            dto.item.label = "first";
            dto.tags.add("x");
            return dto;
        }
    }
}

class SerializationInclusionPrebakedTest extends AbstractJacksonConfigPrebakedTest {
    @org.junit.jupiter.api.extension.RegisterExtension
    static final QuarkusExtensionTest TEST = withConfig("quarkus.jackson.serialization-inclusion", "non-null");
}

class PropertyNamingStrategyPrebakedTest extends AbstractJacksonConfigPrebakedTest {
    @org.junit.jupiter.api.extension.RegisterExtension
    static final QuarkusExtensionTest TEST = withConfig("quarkus.jackson.property-naming-strategy", "SNAKE_CASE");

    @Override
    void checkBody(String body) {
        assertThat(body).contains("\"first_name\":\"Ada\"").doesNotContain("firstName");
    }
}

class DefaultViewInclusionPrebakedTest extends AbstractJacksonConfigPrebakedTest {
    @org.junit.jupiter.api.extension.RegisterExtension
    static final QuarkusExtensionTest TEST = withConfig("quarkus.jackson.default-view-inclusion", "true");
}

class CaseInsensitiveEnumsPrebakedTest extends AbstractJacksonConfigPrebakedTest {
    @org.junit.jupiter.api.extension.RegisterExtension
    static final QuarkusExtensionTest TEST = withConfig("quarkus.jackson.accept-case-insensitive-enums", "true");
}

class GettersAsSettersPrebakedTest extends AbstractJacksonConfigPrebakedTest {
    @org.junit.jupiter.api.extension.RegisterExtension
    static final QuarkusExtensionTest TEST = withConfig("quarkus.jackson.use-getters-as-setters", "true");
}

class FinalFieldsAsMutatorsPrebakedTest extends AbstractJacksonConfigPrebakedTest {
    @org.junit.jupiter.api.extension.RegisterExtension
    static final QuarkusExtensionTest TEST = withConfig("quarkus.jackson.allow-final-fields-as-mutators", "true");
}
