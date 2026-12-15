package io.quarkus.resteasy.reactive.jackson.deployment.processor;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jboss.jandex.Indexer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.quarkus.gizmo2.Const;
import io.quarkus.gizmo2.Gizmo;
import io.quarkus.gizmo2.desc.ConstructorDesc;
import io.quarkus.resteasy.reactive.jackson.runtime.serialisers.GeneratedPropertyAccessor;
import io.quarkus.resteasy.reactive.jackson.runtime.serialisers.GeneratedPropertyAccessorRegister;
import io.smallrye.classfile.ClassFile;
import io.smallrye.classfile.attribute.CodeAttribute;
import tools.jackson.databind.PropertyName;
import tools.jackson.databind.deser.bean.BeanDeserializerBase;
import tools.jackson.databind.deser.std.StdValueInstantiator;
import tools.jackson.databind.json.JsonMapper;

class JacksonPropertyAccessorSizeTest {
    @ParameterizedTest
    @CsvSource({ "2000, false", "2000, true", "2001, false" })
    void wideBeanGetsAVerifiableAccessorOrFallsBack(int fieldCount, boolean collidingNames) throws Exception {
        String name = getClass().getPackageName() + ".Wide" + fieldCount + (collidingNames ? "Collisions" : "");
        List<String> fields = new ArrayList<>();
        for (int i = 0; i < fieldCount; i++) {
            fields.add(collidingNames ? collidingName(i) : "p" + i);
        }
        List<byte[]> dtoBytes = new ArrayList<>();
        Gizmo.create((path, bytes) -> dtoBytes.add(bytes)).class_(name, cc -> {
            cc.public_();
            cc.defaultConstructor();
            for (int i = 0; i < fields.size(); i++) {
                String field = fields.get(i);
                var descriptor = cc.field(field, fc -> {
                    fc.public_();
                    fc.setType(int.class);
                    if (collidingNames && field.equals(fields.get(0))) {
                        fc.final_();
                    }
                });
                if (!collidingNames) {
                    cc.method("setP" + i, mc -> {
                        mc.public_();
                        var value = mc.parameter("value", int.class);
                        mc.body(b -> {
                            b.set(cc.this_().field(descriptor), value);
                            b.return_();
                        });
                    });
                }
            }
        });
        var lookup = MethodHandles.lookup();
        Class<?> dto = lookup.defineClass(dtoBytes.get(0));
        var indexer = new Indexer();
        indexer.index(new ByteArrayInputStream(dtoBytes.get(0)));
        var index = indexer.complete();
        var classes = new HashMap<String, byte[]>();
        var factory = new JacksonPropertyAccessorFactory(classes::put, index);
        var generated = factory.generateAccessors(List.of(index.getClassByName(name)));
        if (fieldCount > 2000) {
            assertThat(generated).isEmpty();
            assertThat(classes).isEmpty();
            return;
        }
        assertThat(generated).containsExactly(List.of(name));
        // HotSpot skips huge methods by default. Check both the dispatchers and their slot groups.
        for (String type : List.of("SharedGetters0", "SharedSetters0")) {
            for (var method : ClassFile.of().parse(classes.get("io/quarkus/generated/jackson/" + type + ".class")).methods()) {
                String methodName = method.methodName().stringValue();
                if (methodName.startsWith("intGetter") || methodName.startsWith("intSetter")) {
                    assertThat(((CodeAttribute) method.code().orElseThrow()).codeLength()).as(methodName).isLessThan(8000);
                }
            }
        }
        var accessor = loadAccessor(dto, classes);
        Object bean = dto.getConstructor().newInstance();
        for (int i = 0; i < fields.size(); i++) {
            String key = collidingNames ? GeneratedPropertyAccessor.memberKey(name, fields.get(i), "I")
                    : GeneratedPropertyAccessor.memberKey(name, "setP" + i, "(I)V");
            int slot = accessor.indexOfSetter(key);
            if (collidingNames && i == 0) {
                assertThat(slot).isEqualTo(-1);
            } else {
                accessor.setters().intSetter(bean, 0, slot, i + 1);
            }
        }
        for (int i = 0; i < fields.size(); i++) {
            String field = fields.get(i);
            String key = GeneratedPropertyAccessor.memberKey(name, field, "I");
            int expected = collidingNames && i == 0 ? 0 : i + 1;
            assertThat(dto.getField(field).getInt(bean)).as(field).isEqualTo(expected);
            int slot = accessor.indexOf(key);
            assertThat(accessor.kindOf(slot)).as(field).isEqualTo(GeneratedPropertyAccessor.KIND_INT);
            assertThat(accessor.getters().intGetter(bean, 0, slot)).as(field).isEqualTo(expected);
        }
        String missing = GeneratedPropertyAccessor.memberKey(name, collidingNames ? collidingName(fieldCount) : "missing", "I");
        assertThat(accessor.indexOf(missing)).isEqualTo(-1);
        assertThat(accessor.indexOfSetter(missing)).isEqualTo(-1);
    }

    @Test
    void factoriesOnBothSidesOfASwitchBoundaryRetainTheirOwnIds() throws Exception {
        String name = getClass().getPackageName() + ".ManyFactories";
        List<byte[]> bytes = new ArrayList<>();
        Gizmo.create((path, data) -> bytes.add(data)).class_(name, cc -> {
            cc.public_();
            cc.defaultConstructor();
            var marker = cc.field("marker", f -> {
                f.public_();
                f.setType(int.class);
            });
            for (int i = 0; i < 65; i++) {
                int value = i;
                cc.staticMethod("factory" + i, m -> {
                    m.public_();
                    m.returning(cc.type());
                    m.body(b -> {
                        var dto = b.localVar("dto", b.new_(ConstructorDesc.of(cc.type())));
                        b.set(dto.field(marker), Const.of(value));
                        b.return_(dto);
                    });
                });
            }
        });
        var dto = MethodHandles.lookup().defineClass(bytes.get(0));
        var indexer = new Indexer();
        indexer.index(new ByteArrayInputStream(bytes.get(0)));
        var index = indexer.complete();
        var classes = new HashMap<String, byte[]>();
        new JacksonPropertyAccessorFactory(classes::put, index).generateAccessors(List.of(index.getClassByName(name)));
        var accessor = loadAccessor(dto, classes);
        var original = new StdValueInstantiator(null, null);
        for (int i = 0; i < 65; i++) {
            String key = GeneratedPropertyAccessor.memberKey(name, "factory" + i, "()" + dto.descriptorString());
            Object created = accessor.bindCreator(key, original).createUsingDefault(null);
            assertThat(dto.getField("marker").getInt(created)).isEqualTo(i);
        }
    }

    @Test
    void beanIdsRemainValidAcrossSharedDispatcherGroups() throws Exception {
        var classes = new HashMap<String, byte[]>();
        var gizmo = Gizmo.create(classes::put);
        var indexer = new Indexer();
        for (int id = 0; id <= 128; id++) {
            var name = "example.Bean" + (1000 + id);
            gizmo.class_(name, cc -> {
                cc.public_();
                cc.defaultConstructor();
                // Mix wide factories with default constructors to exercise the argument budget in the creator switch.
                cc.staticMethod("of", m -> {
                    m.public_();
                    m.returning(cc.type());
                    for (int i = 0; i < 16; i++) {
                        m.parameter("arg" + i, int.class);
                    }
                    m.body(b -> b.return_(b.new_(ConstructorDesc.of(cc.type()))));
                });
                for (String fieldName : List.of("first", "second")) {
                    cc.field(fieldName, field -> {
                        field.public_();
                        field.setType(cc.type());
                    });
                }
                cc.field("value", field -> {
                    field.public_();
                    field.setType(int.class);
                });
            });
            indexer.index(new ByteArrayInputStream(classes.get(name.replace('.', '/') + ".class")));
        }
        var index = indexer.complete();
        var factory = new JacksonPropertyAccessorFactory(classes::put, index);
        var groups = factory.generateAccessors(index.getKnownClasses());
        assertThat(groups).hasSizeGreaterThan(1);
        var beans = groups.stream().flatMap(List::stream).toList();
        assertThat(beans).hasSize(129);

        for (var entry : classes.entrySet()) {
            if (entry.getKey().startsWith("io/quarkus/generated/jackson/Shared")) {
                for (var method : ClassFile.of().parse(entry.getValue()).methods()) {
                    assertThat(((CodeAttribute) method.code().orElseThrow()).codeLength())
                            .as("%s.%s", entry.getKey(), method.methodName()).isLessThan(8000);
                }
            }
        }

        var loader = classLoader(getClass().getClassLoader(), classes);
        var previous = Thread.currentThread().getContextClassLoader();
        try {
            Thread.currentThread().setContextClassLoader(loader);
            GeneratedPropertyAccessorRegister.setPropertyAccessors(groups);
            var builder = JsonMapper.builder();
            new GeneratedPropertyAccessorRegister().customize(builder);
            var mapper = builder.build();
            int boundary = groups.get(0).size();
            for (int id : List.of(0, boundary - 1, boundary, beans.size() - 1)) {
                var type = loader.loadClass(beans.get(id));
                var writer = mapper._serializationContext().findRootValueSerializer(type).properties();
                assertThat(writer).toIterable()
                        .allSatisfy(p -> assertThat(p.getClass().getName()).contains("GeneratedPropertyWriters"));
                var deserializer = (BeanDeserializerBase) mapper._deserializationContext()
                        .findRootValueDeserializer(mapper.constructType(type));
                assertThat(deserializer.getValueInstantiator().getClass().getSimpleName()).isEqualTo("SharedBeanCreator");
                assertThat(deserializer.findProperty(PropertyName.construct("value")).getClass().getName())
                        .contains("GeneratedSettableProperties");
                var bean = mapper.readValue("{\"value\":" + id + "}", type);
                assertThat(mapper.readTree(mapper.writeValueAsBytes(bean)).get("value").intValue()).isEqualTo(id);
            }
        } finally {
            GeneratedPropertyAccessorRegister.clear();
            Thread.currentThread().setContextClassLoader(previous);
        }
    }

    private static GeneratedPropertyAccessor loadAccessor(Class<?> dto, Map<String, byte[]> classes)
            throws Exception {
        var loader = classLoader(dto.getClassLoader(), classes);
        return loader.loadClass("io.quarkus.generated.jackson.Bindings0")
                .asSubclass(GeneratedPropertyAccessor.class)
                .getConstructor(Class.class, int.class).newInstance(dto, 0);
    }

    private static ClassLoader classLoader(ClassLoader parent, Map<String, byte[]> classes) {
        return new ClassLoader(parent) {
            @Override
            protected Class<?> findClass(String name) throws ClassNotFoundException {
                byte[] bytes = classes.get(name.replace('.', '/') + ".class");
                if (bytes == null) {
                    throw new ClassNotFoundException(name);
                }
                return defineClass(name, bytes, 0, bytes.length);
            }
        };
    }

    private static String collidingName(int value) {
        // "Aa" and "BB" have the same String hash code. Eleven pairs give us 2,048 distinct colliding keys.
        StringBuilder name = new StringBuilder();
        for (int bit = 0; bit < 11; bit++) {
            name.append((value & (1 << bit)) == 0 ? "Aa" : "BB");
        }
        return name.toString();
    }
}
