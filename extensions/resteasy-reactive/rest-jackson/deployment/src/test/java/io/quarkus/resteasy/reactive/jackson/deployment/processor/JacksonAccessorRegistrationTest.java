package io.quarkus.resteasy.reactive.jackson.deployment.processor;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.constant.ClassDesc;
import java.lang.reflect.ClassFileFormatVersion;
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
import io.quarkus.resteasy.reactive.jackson.deployment.test.LiveReloadDto;
import io.quarkus.resteasy.reactive.jackson.runtime.serialisers.GeneratedPropertyAccessorRegister;
import io.smallrye.classfile.ClassFile;
import io.smallrye.classfile.ClassTransform;
import tools.jackson.databind.PropertyName;
import tools.jackson.databind.deser.bean.BeanDeserializerBase;
import tools.jackson.databind.json.JsonMapper;

class JacksonAccessorRegistrationTest {
    @Test
    void bindsPublicMembersOfADtoInASealedDependencyPackage(@TempDir Path directory) throws Exception {
        var output = ClassOutput.fileWriter(directory);
        Gizmo.create(output).class_("sealed.Dto", cc -> {
            cc.public_();
            cc.defaultConstructor();
            cc.field("value", f -> {
                f.public_();
                f.setType(int.class);
            });
        });
        var manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().put(Attributes.Name.SEALED, "true");
        var dependency = directory.resolve("dto.jar");
        try (var jar = new JarOutputStream(Files.newOutputStream(dependency), manifest)) {
            jar.putNextEntry(new JarEntry("sealed/Dto.class"));
            Files.copy(directory.resolve("sealed/Dto.class"), jar);
            jar.closeEntry();
        }

        var indexer = new Indexer();
        try (var bytes = Files.newInputStream(directory.resolve("sealed/Dto.class"))) {
            indexer.index(bytes);
        }
        var index = indexer.complete();
        var groups = new JacksonPropertyAccessorFactory(output, index).generateAccessors(index.getKnownClasses());
        var previous = Thread.currentThread().getContextClassLoader();
        try (var loader = new URLClassLoader(new URL[] { dependency.toUri().toURL(), directory.toUri().toURL() }, previous)) {
            Thread.currentThread().setContextClassLoader(loader);
            Class<?> type = loader.loadClass("sealed.Dto");
            assertThat(type.getPackage().isSealed()).isTrue();
            assertGeneratedRoundTrip(groups, type);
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
        Gizmo.create(output).class_("optional.MissingBase", cc -> {
            cc.public_();
            cc.field("inherited", field -> {
                field.public_();
                field.setType(int.class);
            });
        });
        var indexer = new Indexer();
        indexer.indexClass(LiveReloadDto.class);
        var baseFile = directory.resolve("optional/MissingBase.class");
        try (var bytes = Files.newInputStream(baseFile)) {
            indexer.index(bytes);
        }
        try (var bytes = Files.newInputStream(directory.resolve("optional/Unavailable.class"))) {
            indexer.index(bytes);
        }
        Files.delete(baseFile);
        if (superclassIsInterface) {
            Gizmo.create(output).interface_("optional.MissingBase", cc -> cc.public_());
        }
        var index = indexer.complete();
        var factory = new JacksonPropertyAccessorFactory(output, index);
        var beans = factory.generateAccessors(
                List.of(index.getClassByName(LiveReloadDto.class.getName()), index.getClassByName("optional.Unavailable")));
        assertThat(beans).containsExactly(List.of(LiveReloadDto.class.getName(), "optional.Unavailable"));

        assertAvailableRoundTrip(directory, beans);
    }

    @Test
    void skipsDtoCompiledForANewerJvmAndBindsNextDtoInSameGroup(@TempDir Path directory) throws Exception {
        var output = ClassOutput.fileWriter(directory);
        Gizmo.create(output).class_("future.Dto", cc -> {
            cc.public_();
            cc.defaultConstructor();
            cc.field("value", field -> {
                field.public_();
                field.setType(int.class);
            });
        });
        var dto = directory.resolve("future/Dto.class");
        var classFile = ClassFile.of();
        int newerVersion = ClassFileFormatVersion.latest().major() + 1;
        Files.write(dto, classFile.transformClass(classFile.parse(dto),
                ClassTransform.endHandler(builder -> builder.withVersion(newerVersion, 0))));

        var indexer = new Indexer();
        try (var bytes = Files.newInputStream(dto)) {
            indexer.index(bytes);
        }
        indexer.indexClass(LiveReloadDto.class);
        var index = indexer.complete();
        var beans = new JacksonPropertyAccessorFactory(output, index).generateAccessors(index.getKnownClasses());
        assertThat(beans).containsExactly(List.of("future.Dto", LiveReloadDto.class.getName()));
        assertAvailableRoundTrip(directory, beans);
    }

    private static void assertAvailableRoundTrip(Path directory, List<List<String>> beans) throws Exception {
        var previous = Thread.currentThread().getContextClassLoader();
        try (var loader = new URLClassLoader(new URL[] { directory.toUri().toURL() }, previous)) {
            Thread.currentThread().setContextClassLoader(loader);
            var mapper = register(beans);
            var bean = mapper.readValue("{\"label\":\"ok\"}", LiveReloadDto.class);
            assertThat(mapper.writeValueAsString(bean)).isEqualTo("{\"label\":\"ok/generated/generated/generated\"}");
        } finally {
            GeneratedPropertyAccessorRegister.clear();
            Thread.currentThread().setContextClassLoader(previous);
        }
    }

    private static JsonMapper register(List<List<String>> groups) {
        GeneratedPropertyAccessorRegister.setPropertyAccessors(groups);
        var builder = JsonMapper.builder();
        new GeneratedPropertyAccessorRegister().customize(builder);
        return builder.build();
    }

    private static void assertGeneratedRoundTrip(List<List<String>> groups, Class<?> type) {
        var mapper = register(groups);
        var writer = mapper._serializationContext().findRootValueSerializer(type).properties().next();
        assertThat(writer.getClass().getName()).contains("GeneratedPropertyWriters");
        var deserializer = (BeanDeserializerBase) mapper._deserializationContext()
                .findRootValueDeserializer(mapper.constructType(type));
        assertThat(deserializer.findProperty(PropertyName.construct("value")).getClass().getName())
                .contains("GeneratedSettableProperties");
        assertThat(mapper.writeValueAsString(mapper.readValue("{\"value\":42}", type))).isEqualTo("{\"value\":42}");
    }

}
