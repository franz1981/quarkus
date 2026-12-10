package io.quarkus.resteasy.reactive.jackson.deployment.processor;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;

import org.jboss.jandex.Index;
import org.junit.jupiter.api.Test;

import io.quarkus.deployment.builditem.nativeimage.ReflectiveClassBuildItem;
import io.quarkus.deployment.builditem.nativeimage.ReflectiveClassConditionBuildItem;
import io.smallrye.classfile.ClassFile;
import io.smallrye.classfile.constantpool.ClassEntry;

class NativeJacksonAccessTest {
    @Test
    void generatedAccessorsOnlyLinkUnconditionallyRegisteredDeclarations() throws IOException {
        var index = Index.of(Endpoint.class, Library.class, OptionalDto.class);
        var eligible = new ResteasyReactiveJacksonProcessor().nativeJacksonAccess(List.of(
                ReflectiveClassBuildItem.builder(Endpoint.class, OptionalDto.class, Library.class).methods().fields()
                        .constructors().build(),
                ReflectiveClassBuildItem.builder(Library.class).weak().build()),
                List.of(new ReflectiveClassConditionBuildItem(OptionalDto.class, "org.acme.OptionalFeature")));
        var generated = new HashMap<String, byte[]>();
        var factory = new JacksonPropertyAccessorFactory(generated::put, index, eligible);

        assertThat(factory.generateAccessors(index.getKnownClasses())).containsExactly(List.of(Endpoint.class.getName()));
        for (byte[] bytes : generated.values()) {
            assertThat(ClassFile.of().parse(bytes).constantPool()).filteredOn(ClassEntry.class::isInstance)
                    .map(entry -> ((ClassEntry) entry).asInternalName())
                    .doesNotContain(Library.class.getName().replace('.', '/'), OptionalDto.class.getName().replace('.', '/'));
        }
    }

    public static class Library {
        public int field;

        public int getCount() {
            return field;
        }
    }

    public static class Endpoint extends Library {
        public String value;
    }

    public static class OptionalDto {
        public int value;
    }
}
