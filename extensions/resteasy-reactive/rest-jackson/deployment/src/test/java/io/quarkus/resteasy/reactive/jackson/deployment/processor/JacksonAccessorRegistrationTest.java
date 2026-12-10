package io.quarkus.resteasy.reactive.jackson.deployment.processor;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.constant.ClassDesc;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import org.jboss.jandex.Indexer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.quarkus.gizmo2.ClassOutput;
import io.quarkus.gizmo2.Gizmo;
import io.quarkus.resteasy.reactive.jackson.runtime.serialisers.GeneratedPropertyAccessorRegister;
import tools.jackson.databind.json.JsonMapper;

class JacksonAccessorRegistrationTest {
    public static class Available {
        public int value;
    }

    @Test
    void skipsAccessorFromOutsideASealedDependencyPackage(@TempDir Path directory) throws Exception {
        Gizmo.create(ClassOutput.fileWriter(directory)).class_("sealed.Dto", cc -> cc.public_());
        var manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().put(Attributes.Name.SEALED, "true");
        var dependency = directory.resolve("dto.jar");
        try (var jar = new JarOutputStream(Files.newOutputStream(dependency), manifest)) {
            jar.putNextEntry(new JarEntry("sealed/Dto.class"));
            Files.copy(directory.resolve("sealed/Dto.class"), jar);
            jar.closeEntry();
        }

        var previous = Thread.currentThread().getContextClassLoader();
        try (var loader = new URLClassLoader(new URL[] { dependency.toUri().toURL() }, previous)) {
            Thread.currentThread().setContextClassLoader(loader);
            assertThat(loader.loadClass("sealed.Dto").getPackage().isSealed()).isTrue();
            GeneratedPropertyAccessorRegister.setPropertyAccessors(List.of("sealed.Dto$quarkusjacksonaccessor"),
                    List.of("sealed.Dto"));
            var builder = JsonMapper.builder();
            new GeneratedPropertyAccessorRegister().customize(builder);
            assertThat(builder.build().registeredModules()).isEmpty();
        } finally {
            GeneratedPropertyAccessorRegister.clear();
            Thread.currentThread().setContextClassLoader(previous);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void unavailableSuperclassOfAnotherCandidateDoesNotPreventRegistration(boolean superclassIsInterface,
            @TempDir Path directory) throws Exception {
        var output = ClassOutput.fileWriter(directory);
        Gizmo.create(output).class_("optional.Unavailable", cc -> {
            cc.public_();
            cc.extends_(ClassDesc.of("optional.MissingBase"));
            cc.field("value", field -> {
                field.public_();
                field.setType(int.class);
            });
        });
        if (superclassIsInterface) {
            Gizmo.create(output).interface_("optional.MissingBase", cc -> cc.public_());
        }
        var indexer = new Indexer();
        indexer.indexClass(Available.class);
        try (var bytes = Files.newInputStream(directory.resolve("optional/Unavailable.class"))) {
            indexer.index(bytes);
        }
        var index = indexer.complete();
        var beans = new JacksonPropertyAccessorFactory(output, index).generateAccessors(index.getKnownClasses());
        assertThat(beans).containsExactlyInAnyOrder(Available.class.getName(), "optional.Unavailable");

        var previous = Thread.currentThread().getContextClassLoader();
        try (var loader = new URLClassLoader(new URL[] { directory.toUri().toURL() }, previous)) {
            Thread.currentThread().setContextClassLoader(loader);
            GeneratedPropertyAccessorRegister.setPropertyAccessors(
                    beans.stream().map(name -> name + JacksonPropertyAccessorFactory.SUFFIX).toList(), beans);
            var builder = JsonMapper.builder();
            new GeneratedPropertyAccessorRegister().customize(builder);
            var mapper = builder.build();
            assertThat(mapper.registeredModules()).hasSize(1);
            assertThat(mapper.writeValueAsString(mapper.readValue("{\"value\":42}", Available.class)))
                    .isEqualTo("{\"value\":42}");
        } finally {
            GeneratedPropertyAccessorRegister.clear();
            Thread.currentThread().setContextClassLoader(previous);
        }
    }
}
