package io.quarkus.resteasy.reactive.jackson.deployment.test.generated;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.resteasy.reactive.jackson.runtime.serialisers.GeneratedPropertyWriters;
import io.quarkus.test.QuarkusExtensionTest;
import tools.jackson.databind.ObjectMapper;

public class UnsupportedAnnotationWithReflectionFreeSerializersTest extends AbstractUnsupportedAnnotationTest {

    @RegisterExtension
    static final QuarkusExtensionTest test = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(UnsupportedAnnotationResource.class, AutoDetectBean.class))
            .overrideConfigKey("quarkus.rest.jackson.optimization.enable-reflection-free-serializers", "true");

    @Inject
    ObjectMapper mapper;

    @Test
    void autoDetectKeepsPrivateFieldReflectiveAndBindsPublicField() {
        var generated = new ArrayList<String>();
        mapper._serializationContext().findRootValueSerializer(AutoDetectBean.class).properties()
                .forEachRemaining(writer -> {
                    if (writer.getClass().getEnclosingClass() == GeneratedPropertyWriters.class) {
                        generated.add(writer.getName());
                    }
                });
        assertThat(generated).containsExactly("count");
    }
}
