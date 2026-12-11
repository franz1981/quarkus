package io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.devmode;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;

import jakarta.ws.rs.core.MediaType;

import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusDevModeTest;
import io.restassured.path.json.JsonPath;

/**
 * Live reload with a DTO that changes shape (a property is added, then one is retyped): after each reload the new shape
 * is served with the JSON of stock Jackson, by prebaked codecs defined by the class loader of the reloaded DTO.
 */
public class PrebakedLiveReloadTest {

    static final String GENERATED = "tools.jackson.module.blackbird.generated.";

    @RegisterExtension
    static final QuarkusDevModeTest TEST = new QuarkusDevModeTest()
            .withApplicationRoot(jar -> jar.addClasses(LiveReloadProbeDto.class, LiveReloadProbeResource.class)
                    .addAsResource(
                            new StringAsset("quarkus.rest.jackson.optimization.enable-reflection-free-serializers=true\n"),
                            "application.properties"));

    @Test
    public void changedDtoIsServedAfterEachLiveReload() {
        String loader = roundTrip("{\"label\":\"hello\",\"count\":3}", Map.of("label", "hello", "count", 3));

        TEST.modifySourceFile(LiveReloadProbeDto.class, source -> source.replace("    private int count;\n",
                "    private int count;\n\n    private String extra;\n\n"
                        + "    public String getExtra() {\n        return extra;\n    }\n\n"
                        + "    public void setExtra(String extra) {\n        this.extra = extra;\n    }\n"));
        loader = afterReload(loader, roundTrip("{\"label\":\"hello\",\"count\":3,\"extra\":\"x\"}",
                Map.of("label", "hello", "count", 3, "extra", "x")));

        TEST.modifySourceFile(LiveReloadProbeDto.class,
                source -> source.replace("int count", "String count").replace("int getCount", "String getCount"));
        afterReload(loader, roundTrip("{\"label\":\"hello\",\"count\":\"three\",\"extra\":\"x\"}",
                Map.of("label", "hello", "count", "three", "extra", "x")));
    }

    private static String afterReload(String before, String after) {
        // the application was restarted: the DTO is a class of a new class loader
        assertThat(after).isNotEqualTo(before);
        return after;
    }

    /** Returns the class loader of the DTO that served the request. */
    private static String roundTrip(String body, Map<String, Object> expected) {
        String served = given().contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON).body(body)
                .post("/live-reload-probe").then().statusCode(200).extract().body().asString();
        assertThat(JsonPath.from(served).getMap("$")).isEqualTo(expected);

        Map<String, String> report = new HashMap<>();
        for (String line : given().get("/live-reload-probe/report").then().statusCode(200).extract().body().asString()
                .split("\n")) {
            int equals = line.indexOf('=');
            report.put(line.substring(0, equals), line.substring(equals + 1));
        }
        assertThat(report.get("json.equal")).as("served JSON equals stock Jackson's").isEqualTo("true");
        assertThat(report.get("getter")).startsWith(GENERATED);
        assertThat(report.get("setter")).startsWith(GENERATED);
        assertThat(report.get("ser")).startsWith(GENERATED);
        assertThat(report.get("deser")).startsWith(GENERATED);
        // the codecs belong to this application instance
        String dtoLoader = report.get("dto.loader");
        assertThat(report.get("ser.loader")).isEqualTo(dtoLoader);
        assertThat(report.get("deser.loader")).isEqualTo(dtoLoader);
        assertThat(report.get("lookups")).isEqualTo("[DESERIALIZER found, SERIALIZER found]");
        return dtoLoader;
    }
}
