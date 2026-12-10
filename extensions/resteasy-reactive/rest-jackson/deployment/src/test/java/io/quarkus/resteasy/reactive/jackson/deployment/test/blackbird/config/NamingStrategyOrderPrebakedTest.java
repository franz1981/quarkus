package io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import jakarta.inject.Inject;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.module.blackbird.BlackbirdModule;
import tools.jackson.module.blackbird.PrebakedCodecs;

/**
 * A naming strategy that changes the order of alphabetically sorted properties: {@code userId} sorts before
 * {@code username}, but {@code USERNAME} before {@code USER_ID}. A build-time mapper without the configured strategy
 * would plan the serializer with the other order, and Blackbird would not use the prebaked codec at run time (plan
 * differs). With the strategy, the body has the configured names in the configured order and the codecs are hits.
 */
public class NamingStrategyOrderPrebakedTest {

    @RegisterExtension
    static final QuarkusExtensionTest TEST = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(Resource.class, Account.class))
            .overrideConfigKey("quarkus.rest.jackson.optimization.enable-reflection-free-serializers", "true")
            .overrideConfigKey("quarkus.jackson.property-naming-strategy", "UPPER_SNAKE_CASE");

    @Inject
    JsonMapper mapper;

    @Test
    void configuredNamesAndOrderAreServedByPrebakedCodecs() {
        Account account = new Account();
        account.userId = "u1";
        account.username = "ada";
        // the order without the strategy
        assertThat(JsonMapper.builder().build().writeValueAsString(account))
                .isEqualTo("{\"userId\":\"u1\",\"username\":\"ada\"}");

        String body = RestAssured.given().contentType(ContentType.JSON).body("{\"USER_ID\":\"u1\",\"USERNAME\":\"ada\"}")
                .post("/naming/echo").then().statusCode(200).extract().asString();
        List<String> lookups = mapper.registeredModules().stream().filter(BlackbirdModule.class::isInstance)
                .map(module -> (PrebakedCodecs) ((BlackbirdModule) module).codecProvider())
                .flatMap(codecs -> codecs.lookups().stream())
                .filter(lookup -> lookup.beanClassName().equals(Account.class.getName()))
                .map(lookup -> lookup.direction() + ":" + lookup.outcome()).sorted().toList();
        System.out.println("NAMING-ORDER body=" + body + " lookups=" + lookups);
        assertThat(body).isEqualTo("{\"USERNAME\":\"ada\",\"USER_ID\":\"u1\"}");
        assertThat(lookups).containsExactly("DESERIALIZER:HIT", "SERIALIZER:HIT");
    }

    @Path("/naming")
    public static class Resource {
        @POST
        @Path("/echo")
        public Account echo(Account account) {
            return account;
        }
    }

    @JsonPropertyOrder(alphabetic = true)
    public static class Account {
        public String userId;
        public String username;
    }
}
