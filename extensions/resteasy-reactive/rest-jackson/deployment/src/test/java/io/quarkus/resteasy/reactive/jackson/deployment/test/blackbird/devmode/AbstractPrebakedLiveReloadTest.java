package io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.devmode;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.ws.rs.core.MediaType;

import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.junit.jupiter.api.Test;

import io.quarkus.test.QuarkusDevModeTest;
import io.restassured.path.json.JsonPath;

/**
 * Live reload with a DTO that changes shape: a property is added, one renamed, one retyped. After each reload the
 * new shape must be served with the same JSON as stock Jackson, and (flag on) by prebaked codecs of the new
 * application instance: generated classes defined by the class loader of the reloaded DTO, found by the codec
 * provider of the new application through that class loader, and Blackbird's lookups for the DTO all hits.
 */
public abstract class AbstractPrebakedLiveReloadTest {

    static final String GENERATED = "tools.jackson.module.blackbird.generated.";

    static QuarkusDevModeTest devModeTest(boolean enabled) {
        return new QuarkusDevModeTest()
                .withApplicationRoot(jar -> jar.addClasses(LiveReloadProbeDto.class, LiveReloadProbeResource.class)
                        .addAsResource(new StringAsset(
                                "quarkus.rest.jackson.optimization.enable-reflection-free-serializers=" + enabled + "\n"
                                        + "quarkus.log.category.\"io.quarkus.resteasy.reactive.jackson.runtime.serialisers.PrebakedBlackbirdCustomizer\".level=DEBUG\n"
                                        + "quarkus.log.category.\"io.quarkus.resteasy.reactive.jackson.deployment.processor.ResteasyReactiveJacksonProcessor\".level=DEBUG\n"),
                                "application.properties"));
    }

    abstract QuarkusDevModeTest test();

    abstract boolean prebaked();

    @Test
    public void changedDtoIsServedAfterEachLiveReload() {
        Map<String, String> before = roundTrip("initial", "{\"label\":\"hello\",\"count\":3}",
                Map.of("label", "hello", "count", 3));

        test().modifySourceFile(LiveReloadProbeDto.class, source -> source.replace("    private int count;\n",
                "    private int count;\n\n    private String extra;\n\n"
                        + "    public String getExtra() {\n        return extra;\n    }\n\n"
                        + "    public void setExtra(String extra) {\n        this.extra = extra;\n    }\n"));
        before = afterReload(before, roundTrip("added", "{\"label\":\"hello\",\"count\":3,\"extra\":\"x\"}",
                Map.of("label", "hello", "count", 3, "extra", "x")));

        test().modifySourceFile(LiveReloadProbeDto.class, source -> source.replace("Label", "Title").replace("label", "title"));
        before = afterReload(before, roundTrip("renamed", "{\"title\":\"hello\",\"count\":3,\"extra\":\"x\"}",
                Map.of("title", "hello", "count", 3, "extra", "x")));

        test().modifySourceFile(LiveReloadProbeDto.class,
                source -> source.replace("int count", "String count").replace("int getCount", "String getCount"));
        afterReload(before, roundTrip("retyped", "{\"title\":\"hello\",\"count\":\"three\",\"extra\":\"x\"}",
                Map.of("title", "hello", "count", "three", "extra", "x")));
    }

    private Map<String, String> afterReload(Map<String, String> before, Map<String, String> after) {
        // the application was restarted: the DTO is a class of a new class loader
        assertThat(after.get("dto.loader")).isNotEqualTo(before.get("dto.loader"));
        return after;
    }

    private Map<String, String> roundTrip(String step, String body, Map<String, Object> expected) {
        String served = given().contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON).body(body)
                .post("/live-reload-probe").then().statusCode(200).extract().body().asString();
        System.out.println("LIVE-RELOAD " + getClass().getSimpleName() + " " + step + " body=" + served);
        assertThat(JsonPath.from(served).getMap("$")).isEqualTo(expected);

        String text = given().get("/live-reload-probe/report").then().statusCode(200).extract().body().asString();
        Map<String, String> report = new LinkedHashMap<>();
        for (String line : text.split("\n")) {
            System.out.println("LIVE-RELOAD " + getClass().getSimpleName() + " " + step + " " + line);
            int equals = line.indexOf('=');
            report.put(line.substring(0, equals), line.substring(equals + 1));
        }
        assertThat(report.get("json.equal")).as("served JSON equals stock Jackson's").isEqualTo("true");
        String dtoLoader = report.get("dto.loader");
        if (prebaked()) {
            assertThat(report.get("getter")).startsWith(GENERATED);
            assertThat(report.get("setter")).startsWith(GENERATED);
            assertThat(report.get("ser")).startsWith(GENERATED);
            assertThat(report.get("deser")).startsWith(GENERATED);
            // the codecs, and the index the provider read them from, belong to this application instance
            assertThat(report.get("ser.loader")).isEqualTo(dtoLoader);
            assertThat(report.get("deser.loader")).isEqualTo(dtoLoader);
            assertThat(report.get("provider.loader")).isEqualTo(dtoLoader);
            assertThat(report.get("indexes")).endsWith(" in " + dtoLoader + "]").doesNotContain(", ");
            assertThat(report.get("lookups")).isEqualTo("[DESERIALIZER:HIT, SERIALIZER:HIT]");
        } else {
            assertThat(report.get("getter")).doesNotStartWith(GENERATED);
            assertThat(report.get("setter")).doesNotStartWith(GENERATED);
            assertThat(report.get("ser")).doesNotStartWith(GENERATED);
            assertThat(report.get("deser")).doesNotStartWith(GENERATED);
            assertThat(report.get("provider")).isEqualTo("none");
        }
        return report;
    }
}
