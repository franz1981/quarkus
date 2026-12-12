package io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird;

import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import jakarta.inject.Inject;
import jakarta.ws.rs.BeanParam;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.RestAssured;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.module.blackbird.BlackbirdModule;
import tools.jackson.module.blackbird.PrebakedCodecs;

/**
 * A method parameter makes its type a candidate for prebaked codecs when the resource model reads it from the request
 * entity, whatever the HTTP method: the body of a DELETE method is one, while the path, query and bean parameters of a
 * POST method are not. The endpoints return plain text, so that no type here is a candidate as a return type.
 */
public class RequestEntityCandidatesTest {

    @RegisterExtension
    static QuarkusExtensionTest test = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(Created.class, Removed.class, Token.class, Filter.class,
                    EntityResource.class))
            .overrideConfigKey("quarkus.rest.jackson.optimization.enable-reflection-free-serializers", "true");

    @Inject
    JsonMapper mapper;

    @Test
    void onlyTypesReadFromTheRequestEntityHavePrebakedCodecs() {
        RestAssured.given().contentType(MediaType.APPLICATION_JSON).body("{\"name\":\"new\"}")
                .post("/entities/7?token=t&sort=asc").then().statusCode(200).body(is("new 7 t asc"));
        RestAssured.given().contentType(MediaType.APPLICATION_JSON).body("{\"name\":\"old\"}")
                .delete("/entities").then().statusCode(200).body(is("old"));
        // per type, whether Blackbird's lookups found a prebaked codec, after both sides are resolved
        Map<String, Set<Boolean>> found = new TreeMap<>();
        List<PrebakedCodecs.Lookup> lookups = new ArrayList<>();
        for (Class<?> type : List.of(Created.class, Removed.class, Token.class, Filter.class)) {
            mapper._deserializationContext().findRootValueDeserializer(mapper.constructType(type));
            mapper._serializationContext().findTypedValueSerializer(type, true);
            for (PrebakedCodecs.Lookup lookup : lookups(type)) {
                found.computeIfAbsent(type.getSimpleName(), name -> new TreeSet<>()).add(lookup.found());
                lookups.add(lookup);
            }
        }
        assertEquals(Map.of("Created", Set.of(true), "Removed", Set.of(true), "Token", Set.of(false),
                "Filter", Set.of(false)), found, () -> "Blackbird lookups: " + lookups);
    }

    private List<PrebakedCodecs.Lookup> lookups(Class<?> type) {
        return mapper.registeredModules().stream().filter(BlackbirdModule.class::isInstance)
                .flatMap(module -> ((BlackbirdModule) module).prebakedCodecs().lookups().stream())
                .filter(lookup -> lookup.beanClassName().equals(type.getName())).toList();
    }

    public static class Created {
        public String name;
    }

    public static class Removed {
        public String name;
    }

    /** A path and query parameter type, converted from text by RESTEasy Reactive. */
    public static class Token {
        private final String value;

        public Token(String value) {
            this.value = value;
        }

        public String getValue() {
            return value;
        }
    }

    public static class Filter {
        @QueryParam("sort")
        public String sort;
    }

    @Path("/entities")
    public static class EntityResource {

        @POST
        @Path("{id}")
        @Consumes(MediaType.APPLICATION_JSON)
        @Produces(MediaType.TEXT_PLAIN)
        public String create(@PathParam("id") Token id, @QueryParam("token") Token token, @BeanParam Filter filter,
                Created created) {
            return created.name + " " + id.getValue() + " " + token.getValue() + " " + filter.sort;
        }

        @DELETE
        @Consumes(MediaType.APPLICATION_JSON)
        @Produces(MediaType.TEXT_PLAIN)
        public String remove(Removed removed) {
            return removed.name;
        }
    }
}
