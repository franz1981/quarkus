package io.quarkus.resteasy.reactive.jackson.deployment.test;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import jakarta.ws.rs.core.MediaType;

import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusDevModeTest;

/**
 * The generated accessor belongs to the application it was generated for, while the class that registers it lives in
 * the extension runtime jar, which dev mode keeps across restarts. After a live reload the beans of the new
 * application must still be matched to the accessor generated for them.
 */
public class ReflectionFreeAccessorLiveReloadTest {

    @RegisterExtension
    static final QuarkusDevModeTest TEST = new QuarkusDevModeTest()
            .withApplicationRoot(jar -> jar.addClasses(LiveReloadResource.class, LiveReloadDto.class)
                    .addAsResource(new StringAsset(
                            "quarkus.rest.jackson.optimization.enable-reflection-free-serializers=true"),
                            "application.properties"));

    @Test
    public void accessorIsStillUsedAfterLiveReload() {
        assertRoundTrip("label", "generated");

        // A DTO change forces reaugmentation and a new accessor for the renamed getter and setter.
        TEST.modifySourceFile(LiveReloadDto.class, source -> source.replace("Label", "Title").replace("label", "title")
                .replace("public static LiveReloadDto create()",
                        "@com.fasterxml.jackson.annotation.JsonCreator(mode = com.fasterxml.jackson.annotation.JsonCreator.Mode.PROPERTIES) public static LiveReloadDto create()"));

        assertRoundTrip("title", "factory/generated");
    }

    private static void assertRoundTrip(String property, String creator) {
        var response = given()
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(Map.of(property, "hello"))
                .post("/live-reload")
                .then()
                .statusCode(200)
                .extract().body().jsonPath().getMap("$");
        assertThat(response).isEqualTo(Map.of(property, "hello/generated/generated/" + creator));
    }
}
