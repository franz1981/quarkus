package io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.dependency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import tools.jackson.databind.json.JsonMapper;

/**
 * A bean class of a dependency jar, reached only through a property of an application class: in test mode it is
 * loaded by another class loader than the application classes, and its prebaked codecs must be found there.
 */
public class DependencyBeanTest {

    static final String JSON = "{\"name\":\"n\",\"tcp\":{\"soLinger\":5,\"reuseAddress\":false}}";

    @RegisterExtension
    static final QuarkusExtensionTest TEST = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(DependencyBeanResource.class, DependencyBeanResource.Holder.class))
            .overrideConfigKey("quarkus.rest.jackson.optimization.enable-reflection-free-serializers", "true");

    @Test
    void dependencyBeanUsesPrebakedCodecs() {
        // the case under test: the dependency class and the application class have different class loaders
        RestAssured.get("/dependency-bean/same-loader").then().statusCode(200).body(is("false"));
        assertRoundTripAndLookups();
    }

    static void assertRoundTripAndLookups() {
        String body = RestAssured.given().contentType(ContentType.JSON).body(JSON).post("/dependency-bean").then()
                .statusCode(200).extract().asString();
        JsonMapper stock = JsonMapper.builder().build();
        assertThat(body).isEqualTo(stock.writeValueAsString(stock.readValue(JSON, DependencyBeanResource.Holder.class)));
        assertThat(RestAssured.get("/dependency-bean/lookups").then().statusCode(200).extract().jsonPath()
                .getList("$", String.class)).containsExactly("DESERIALIZER true", "SERIALIZER true");
    }
}
