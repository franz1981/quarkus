package io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.RestAssured;
import tools.jackson.databind.json.JsonMapper;

/**
 * A REST round trip must produce what stock Jackson produces, AND the DTO's accessors must have been called by a
 * prebaked Blackbird codec class (so that a silent fallback to stock Jackson fails the test).
 */
public class PrebakedBlackbirdCodecTest {

    static final String CODEC_PACKAGE = "tools.jackson.module.blackbird.generated.";

    @RegisterExtension
    static QuarkusExtensionTest test = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(Greeting.class, GreetingResource.class)
                    .addAsResource(new StringAsset(
                            "quarkus.rest.jackson.optimization.enable-reflection-free-serializers=true\n"),
                            "application.properties"));

    @Inject
    JsonMapper mapper;

    static final JsonMapper STOCK = JsonMapper.builder().build();

    @Test
    void serializationUsesPrebakedCodec() {
        String body = RestAssured.get("/blackbird/greeting").then().statusCode(200).extract().asString();
        String getterCaller = Greeting.lastGetterCaller;
        assertEquals(STOCK.writeValueAsString(GreetingResource.greeting()), body);
        Class<?> serializer = mapper._serializationContext().findTypedValueSerializer(Greeting.class, true).getClass();
        System.out.println("PREBAKED-CHECK getter called by " + getterCaller + ", serializer " + serializer.getName());
        assertPrebaked(getterCaller);
        assertPrebaked(serializer.getName());
        assertFalse(serializer.isHidden());
    }

    @Test
    void deserializationUsesPrebakedCodec() {
        String json = "{\"count\":3,\"message\":\"hi\"}";
        String body = RestAssured.given().contentType(MediaType.APPLICATION_JSON).body(json)
                .post("/blackbird/greeting").then().statusCode(200).extract().asString();
        String setterCaller = Greeting.lastSetterCaller;
        assertEquals(STOCK.writeValueAsString(STOCK.readValue(json, Greeting.class)), body);
        Class<?> deserializer = mapper._deserializationContext()
                .findRootValueDeserializer(mapper.constructType(Greeting.class)).getClass();
        System.out.println("PREBAKED-CHECK setter called by " + setterCaller + ", deserializer " + deserializer.getName());
        assertPrebaked(setterCaller);
        assertPrebaked(deserializer.getName());
        assertFalse(deserializer.isHidden());
    }

    /** Control: the same checks must reject stock Jackson, otherwise the two tests above prove nothing. */
    @Test
    void checksRejectStockJackson() {
        STOCK.readValue(STOCK.writeValueAsString(GreetingResource.greeting()), Greeting.class);
        System.out.println("PREBAKED-CHECK control (stock mapper): getter called by " + Greeting.lastGetterCaller
                + ", setter called by " + Greeting.lastSetterCaller);
        assertFalse(Greeting.lastGetterCaller.startsWith(CODEC_PACKAGE), Greeting.lastGetterCaller);
        assertFalse(Greeting.lastSetterCaller.startsWith(CODEC_PACKAGE), Greeting.lastSetterCaller);
        assertFalse(STOCK._serializationContext().findTypedValueSerializer(Greeting.class, true).getClass().getName()
                .startsWith(CODEC_PACKAGE));
    }

    static void assertPrebaked(String className) {
        assertTrue(className.startsWith(CODEC_PACKAGE), className);
    }

    public static class Greeting {
        public static volatile String lastGetterCaller;
        public static volatile String lastSetterCaller;

        private String message;
        private int count;

        // no other constructor: with -parameters, Jackson 3 would use a (message, count) constructor as creator
        // and never call the setters this test watches
        public Greeting() {
        }

        public String getMessage() {
            lastGetterCaller = caller();
            return message;
        }

        public void setMessage(String message) {
            lastSetterCaller = caller();
            this.message = message;
        }

        public int getCount() {
            return count;
        }

        public void setCount(int count) {
            this.count = count;
        }

        // frame 0 is caller(), frame 1 the accessor, frame 2 whoever called the accessor
        private static String caller() {
            return StackWalker.getInstance().walk(s -> s.skip(2).findFirst()).orElseThrow().getClassName();
        }
    }

    @Path("/blackbird/greeting")
    public static class GreetingResource {

        static Greeting greeting() {
            Greeting greeting = new Greeting();
            greeting.setMessage("hello");
            greeting.setCount(42);
            return greeting;
        }

        @GET
        @Produces(MediaType.APPLICATION_JSON)
        public Greeting get() {
            return greeting();
        }

        @POST
        @Consumes(MediaType.APPLICATION_JSON)
        @Produces(MediaType.APPLICATION_JSON)
        public Greeting echo(Greeting greeting) {
            return greeting;
        }
    }
}
