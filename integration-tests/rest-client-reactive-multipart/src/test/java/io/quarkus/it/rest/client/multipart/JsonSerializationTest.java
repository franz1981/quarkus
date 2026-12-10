package io.quarkus.it.rest.client.multipart;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;

import io.quarkus.it.rest.client.multipart.model.CodecProbe;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import tools.jackson.databind.json.JsonMapper;

@QuarkusTest
public class JsonSerializationTest {

    @Test
    public void testEcho() {
        RestAssured
                .with()
                .body("{\"publicName\":\"Leo\",\"veterinarian\":{\"name\":\"Dolittle\"},\"age\":5}")
                .contentType("application/json; charset=utf-8")
                .post("/json-serialization/dog-echo")
                .then()
                .statusCode(200)
                .contentType("application/json")
                .body("publicName", Matchers.is("Leo"))
                .body("privateName", Matchers.nullValue())
                .body("age", Matchers.is(5))
                .body("veterinarian.name", Matchers.is("Dolittle"))
                .body("veterinarian.title", Matchers.nullValue());
    }

    @Test
    public void testInterface() {
        RestAssured
                .with()
                .get("/json-serialization/interface")
                .then()
                .statusCode(200)
                .body("nestedInterface.int", Matchers.is(42))
                .body("nestedInterface.character", Matchers.is("a"))
                .body("nestedInterface.string", Matchers.is("response"));
    }

    static final String CODEC_PACKAGE = "tools.jackson.module.blackbird.generated.";

    /**
     * The application is built with {@code quarkus.rest.jackson.optimization.enable-reflection-free-serializers=true}
     * (application.properties), so the probe's accessors must be called by prebaked Blackbird codec classes and the
     * mapper must resolve them as its codecs: a silent fallback to stock Jackson fails. Run with
     * {@code -Dcodec-probe.expect-stock=true} when the application is built with the optimization disabled; then the
     * same checks must see stock Jackson, which shows that they can tell the two apart.
     */
    @Test
    public void testCodecProbe() {
        boolean expectPrebaked = !Boolean.getBoolean("codec-probe.expect-stock");
        String json = "{\"count\":3,\"message\":\"hi\"}";
        String body = RestAssured.with().contentType("application/json; charset=utf-8").body(json)
                .post("/json-serialization/codec-probe").then().statusCode(200).extract().asString();
        String report = RestAssured.get("/json-serialization/codecs").then().statusCode(200).extract().asString();
        String dog = RestAssured.with().contentType("application/json; charset=utf-8")
                .body("{\"publicName\":\"Leo\",\"veterinarian\":{\"name\":\"Dolittle\"},\"age\":5}")
                .post("/json-serialization/dog-echo").then().statusCode(200).extract().asString();
        String container = RestAssured.get("/json-serialization/interface").then().statusCode(200).extract().asString();
        System.out.println("CODEC-PROBE expectPrebaked=" + expectPrebaked);
        System.out.println("CODEC-PROBE body codec-probe " + body);
        System.out.println("CODEC-PROBE body dog-echo " + dog);
        System.out.println("CODEC-PROBE body interface " + container);
        report.lines().forEach(line -> System.out.println("CODEC-PROBE " + line));

        JsonMapper stock = JsonMapper.builder().build();
        assertEquals(stock.writeValueAsString(stock.readValue(json, CodecProbe.class)), body);
        Map<String, String> entries = report.lines().map(line -> line.split("=", 2))
                .collect(Collectors.toMap(entry -> entry[0], entry -> entry[1]));
        for (String key : List.of("probe.getter", "probe.setter", "ser.CodecProbe", "deser.CodecProbe")) {
            assertEquals(expectPrebaked, entries.get(key).startsWith(CODEC_PACKAGE), key + "=" + entries.get(key));
        }
    }
}
