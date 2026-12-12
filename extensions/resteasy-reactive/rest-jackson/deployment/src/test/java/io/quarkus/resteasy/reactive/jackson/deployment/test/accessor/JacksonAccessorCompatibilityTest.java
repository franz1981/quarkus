package io.quarkus.resteasy.reactive.jackson.deployment.test.accessor;

import static io.quarkus.resteasy.reactive.jackson.deployment.test.accessor.AccessorFixtures.takeCalls;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

import jakarta.inject.Inject;

import org.apache.commons.lang3.mutable.MutableObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.fasterxml.jackson.annotation.PropertyAccessor;

import io.quarkus.resteasy.reactive.jackson.deployment.test.accessor.AccessorFixtures.AddB;
import io.quarkus.resteasy.reactive.jackson.deployment.test.accessor.AccessorFixtures.Annotated;
import io.quarkus.resteasy.reactive.jackson.deployment.test.accessor.AccessorFixtures.Any;
import io.quarkus.resteasy.reactive.jackson.deployment.test.accessor.AccessorFixtures.Bean;
import io.quarkus.resteasy.reactive.jackson.deployment.test.accessor.AccessorFixtures.Conflict;
import io.quarkus.resteasy.reactive.jackson.deployment.test.accessor.AccessorFixtures.Created;
import io.quarkus.resteasy.reactive.jackson.deployment.test.accessor.AccessorFixtures.Fields;
import io.quarkus.resteasy.reactive.jackson.deployment.test.accessor.AccessorFixtures.FilteredCount;
import io.quarkus.resteasy.reactive.jackson.deployment.test.accessor.AccessorFixtures.Hidden;
import io.quarkus.resteasy.reactive.jackson.deployment.test.accessor.AccessorFixtures.HideA;
import io.quarkus.resteasy.reactive.jackson.deployment.test.accessor.AccessorFixtures.Inherited;
import io.quarkus.resteasy.reactive.jackson.deployment.test.accessor.AccessorFixtures.Integers;
import io.quarkus.resteasy.reactive.jackson.deployment.test.accessor.AccessorFixtures.Mixed;
import io.quarkus.resteasy.reactive.jackson.deployment.test.accessor.AccessorFixtures.Numbers;
import io.quarkus.resteasy.reactive.jackson.deployment.test.accessor.AccessorFixtures.Primitives;
import io.quarkus.resteasy.reactive.jackson.deployment.test.accessor.AccessorFixtures.Priority;
import io.quarkus.resteasy.reactive.jackson.deployment.test.accessor.AccessorFixtures.Renamed;
import io.quarkus.resteasy.reactive.jackson.deployment.test.accessor.AccessorFixtures.SetterOnly;
import io.quarkus.resteasy.reactive.jackson.deployment.test.accessor.other.InheritedSetter;
import io.quarkus.resteasy.reactive.jackson.runtime.serialisers.GeneratedPropertyAccessor;
import io.quarkus.resteasy.reactive.jackson.runtime.serialisers.GeneratedPropertyAccessorRegister;
import io.quarkus.resteasy.reactive.jackson.runtime.serialisers.GeneratedPropertyMutatorModifier;
import io.quarkus.resteasy.reactive.jackson.runtime.serialisers.GeneratedPropertyWriterModifier;
import io.quarkus.resteasy.reactive.jackson.runtime.serialisers.GeneratedPropertyWriters;
import io.quarkus.resteasy.reactive.jackson.runtime.serialisers.GeneratedSettableProperties;
import io.quarkus.resteasy.reactive.jackson.runtime.serialisers.SharedPropertyGetters;
import io.quarkus.test.QuarkusExtensionTest;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.core.exc.InputCoercionException;
import tools.jackson.core.util.JsonParserDelegate;
import tools.jackson.databind.BeanDescription;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.DeserializationConfig;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.PropertyName;
import tools.jackson.databind.SerializationConfig;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.deser.BeanDeserializerBuilder;
import tools.jackson.databind.deser.DeserializationProblemHandler;
import tools.jackson.databind.deser.ValueDeserializerModifier;
import tools.jackson.databind.deser.ValueInstantiator;
import tools.jackson.databind.deser.bean.BeanDeserializerBase;
import tools.jackson.databind.deser.impl.MethodProperty;
import tools.jackson.databind.deser.impl.ObjectIdReferenceProperty;
import tools.jackson.databind.deser.std.StdValueInstantiator;
import tools.jackson.databind.exc.InvalidDefinitionException;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.module.SimpleValueInstantiators;
import tools.jackson.databind.ser.BeanPropertyWriter;
import tools.jackson.databind.ser.ValueSerializerModifier;
import tools.jackson.databind.ser.std.ToStringSerializer;
import tools.jackson.databind.util.NameTransformer;

/**
 * Compares stock Jackson with the same mapper configuration and the accessors produced by Quarkus augmentation.
 * DTO methods record which path called them. For direct field reads, {@code writer(...)} records the installed
 * property writer and each test also checks the serialized value.
 * The visibility, mix-in and overload tests adapt Jackson's
 * <a href=
 * "https://github.com/FasterXML/jackson-databind/blob/jackson-databind-3.1.9/src/test/java/tools/jackson/databind/introspect/TestAutoDetect.java">TestAutoDetect</a>,
 * <a href=
 * "https://github.com/FasterXML/jackson-databind/blob/jackson-databind-3.1.9/src/test/java/tools/jackson/databind/mixins/TestMixinSerForFields.java">TestMixinSerForFields</a>,
 * <a href=
 * "https://github.com/FasterXML/jackson-databind/blob/jackson-databind-3.1.9/src/test/java/tools/jackson/databind/mixins/TestMixinDeserForMethods.java">TestMixinDeserForMethods</a>
 * and <a href=
 * "https://github.com/FasterXML/jackson-databind/blob/jackson-databind-3.1.9/src/test/java/tools/jackson/databind/introspect/SetterConflictTest.java">SetterConflictTest</a>.
 */
public class JacksonAccessorCompatibilityTest {
    @RegisterExtension
    static final QuarkusExtensionTest APP = new QuarkusExtensionTest()
            .withApplicationRoot(
                    jar -> jar.addClasses(AccessorFixtures.class).addClasses(AccessorFixtures.class.getDeclaredClasses())
                            .addPackage(InheritedSetter.class.getPackage()))
            .overrideConfigKey("quarkus.rest.jackson.optimization.enable-reflection-free-serializers", "true");

    @Inject
    GeneratedPropertyAccessorRegister register;

    @Inject
    ObjectMapper applicationMapper;

    @Test
    void applicationMapperInstallsBothModifiers() {
        assertGeneratedAccess(applicationMapper);
    }

    public static class ByteField {
        public byte value;
    }

    public static class BoundFields {
        public int number;
        public String text;
    }

    @Test
    void preservesPreviouslyBoundPrimitiveAndReferenceSetters() {
        var accessor = new GeneratedPropertyAccessor(BoundFields.class, 0, null, null) {
            @Override
            public int indexOfSetter(String memberKey) {
                throw new AssertionError("Already bound: " + memberKey);
            }

            @Override
            public int kindOf(int index) {
                throw new AssertionError(index);
            }
        };
        var generated = new GeneratedPropertyMutatorModifier(Map.of(BoundFields.class, accessor));
        var module = new SimpleModule().setDeserializerModifier(new ValueDeserializerModifier() {
            @Override
            public BeanDeserializerBuilder updateBuilder(DeserializationConfig config,
                    BeanDescription.Supplier description, BeanDeserializerBuilder builder) {
                if (description.getBeanClass() == BoundFields.class) {
                    for (String name : List.of("number", "text")) {
                        var property = (MethodProperty) builder.findProperty(PropertyName.construct(name));
                        builder.addOrReplaceProperty(property.withValueSetter((ctxt, bean, value) -> {
                            var fields = (BoundFields) bean;
                            if ("number".equals(name)) {
                                fields.number = 1 + (int) value;
                            } else {
                                fields.text = "bound " + value;
                            }
                            return true;
                        }), true);
                    }
                }
                return generated.updateBuilder(config, description, builder);
            }
        });
        var result = JsonMapper.builder().addModule(module).build()
                .readValue("{\"number\":7,\"text\":\"abc\"}", BoundFields.class);
        assertThat(result.number).isEqualTo(8);
        assertThat(result.text).isEqualTo("bound abc");
    }

    @Test
    void fieldWriterReadsThroughTheBoundAccessor() {
        var key = GeneratedPropertyAccessor.memberKey(ByteField.class.getName(), "value", "B");
        var getters = new SharedPropertyGetters() {
            @Override
            public byte byteGetter(Object bean, int beanIndex, int index) {
                assertThat(beanIndex).isEqualTo(3);
                assertThat(index).isEqualTo(7);
                return 42;
            }
        };
        var accessor = new GeneratedPropertyAccessor(ByteField.class, 3, getters, null) {
            @Override
            public int indexOf(String memberKey) {
                return key.equals(memberKey) ? 7 : -1;
            }

            @Override
            public int kindOf(int index) {
                return KIND_BYTE;
            }

        };
        var module = new SimpleModule()
                .setSerializerModifier(new GeneratedPropertyWriterModifier(Map.of(ByteField.class, accessor)));
        var mapper = JsonMapper.builder().addModule(module).build();
        var bean = new ByteField();
        assertThat(mapper.readTree(mapper.writeValueAsString(bean)).get("value").asInt()).isEqualTo(42);
        var arrayMapper = mapper.rebuild().withConfigOverride(ByteField.class,
                o -> o.setFormat(JsonFormat.Value.forShape(JsonFormat.Shape.ARRAY))).build();
        assertThat(arrayMapper.readTree(arrayMapper.writeValueAsString(bean)).get(0).asInt()).isEqualTo(42);
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void serializerModifierSeesJacksonWriterAndLeavesReadsOptimized(boolean rebuild) {
        var module = new SimpleModule().setSerializerModifier(new ValueSerializerModifier() {
            @Override
            public List<BeanPropertyWriter> changeProperties(SerializationConfig config, BeanDescription.Supplier description,
                    List<BeanPropertyWriter> properties) {
                if (description.getBeanClass() == Bean.class) {
                    properties.replaceAll(writer -> writer.getClass() == BeanPropertyWriter.class
                            ? writer.rename(NameTransformer.simpleTransformer("projected_", ""))
                            : writer);
                }
                return properties;
            }
        });
        var mapper = withModifier(module, rebuild);
        takeCalls();
        assertThat(mapper.writeValueAsString(new Bean())).isEqualTo("{\"projected_value\":2}");
        assertThat(mapper.readValue("{\"value\":7}", Priority.class).value).isEqualTo(7);
        assertThat(takeCalls()).containsExactly("getValue=jackson", "int=generated");
    }

    private JsonMapper withModifier(SimpleModule module, boolean rebuild) {
        var builder = JsonMapper.builder();
        if (rebuild) {
            register.customize(builder);
            return builder.build().rebuild().addModule(module).build();
        }
        builder.addModule(module);
        register.customize(builder);
        return builder.build();
    }

    @Test
    void staticContainerWriterAcceptsDeclaringClassOfInheritedField() {
        var receiver = new Fields();
        receiver.a = "declaring";
        assertThat(compareWithDatabind(b -> b.enable(MapperFeature.USE_STATIC_TYPING), m -> {
            var type = m.getTypeFactory().constructCollectionType(List.class, Inherited.class);
            var arrays = m.rebuild().withConfigOverride(Inherited.class,
                    c -> c.setFormat(JsonFormat.Value.forShape(JsonFormat.Shape.ARRAY))).build();
            return List.of(m.writerFor(type).writeValueAsString(List.of(receiver)),
                    arrays.writerFor(type).writeValueAsString(List.of(receiver)));
        })).isEqualTo(List.of("[{\"a\":\"declaring\"}]", "[[\"declaring\"]]"));
    }

    @Test
    void writesSelfReferenceAsNullWithOneGetterCall() {
        assertThat(compareWithDatabind(b -> b.disable(SerializationFeature.FAIL_ON_SELF_REFERENCES)
                .enable(SerializationFeature.WRITE_SELF_REFERENCES_AS_NULL),
                m -> m.writeValueAsString(new AccessorFixtures.SelfReference()), "getSelf=generated"))
                .isEqualTo("{\"self\":null}");
    }

    @Test
    void propertyBasedIdUsesPublicGetAndWritesThroughGeneratedGetter() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Bean.class, AccessorFixtures.PropertyId.class), m -> {
            var bean = new Bean();
            return m.writeValueAsString(List.of(bean, bean));
        }, "getValue=jackson", "getValue=generated")).isEqualTo("[{\"value\":2},2]");
    }

    @Test
    void referenceGetterUsesJacksonTypeIdsForPropertyAndElement() {
        var bean = new Bean() {
            @Override
            public Number getValue() {
                super.getValue(); // records each invocation
                return 42L;
            }
        };
        assertThat(compareWithDatabind(b -> b.addMixIn(Bean.class, AccessorFixtures.TypedValue.class), m -> {
            var arrays = m.rebuild().withConfigOverride(Bean.class,
                    c -> c.setFormat(JsonFormat.Value.forShape(JsonFormat.Shape.ARRAY))).build();
            return List.of(m.writerFor(Bean.class).writeValueAsString(bean),
                    arrays.writerFor(Bean.class).writeValueAsString(bean));
        }, "getValue=generated", "getValue=generated"))
                .isEqualTo(List.of("{\"value\":[\"java.lang.Long\",42]}", "[[\"java.lang.Long\",42]]"));
    }

    @Test
    void nullStringUsesTheResolvedWriterAndCallsTheGetterOnce() {
        var command = new AccessorFixtures.Command(1, "x");
        assertThat(compareWithDatabind(m -> m.writeValueAsString(command), "getOptions=generated").toString())
                .contains("\"options\":null");
        assertThat(
                compareWithDatabind(b -> b.addMixIn(AccessorFixtures.Command.class, AccessorFixtures.CustomNullOptions.class),
                        m -> m.writeValueAsString(command), "getOptions=generated").toString())
                .contains("\"options\":\"missing\"");
    }

    @Test
    void getterCastFailureDoesNotRetryTheGetter() {
        var receiver = new Bean() {
            @Override
            public Number getValue() {
                super.getValue(); // records each invocation
                throw new ClassCastException("getter cast failed");
            }
        };
        compareWithDatabind(m -> {
            var arrays = m.rebuild().withConfigOverride(Bean.class,
                    c -> c.setFormat(JsonFormat.Value.forShape(JsonFormat.Shape.ARRAY))).build();
            return List.of(m, arrays).stream().map(mapper -> {
                var error = assertThrows(DatabindException.class,
                        () -> mapper.writerFor(Bean.class).writeValueAsString(receiver));
                assertThat(error.getOriginalMessage()).contains("getter cast failed");
                return failure(error);
            }).toList();
        }, "getValue=generated", "getValue=generated");
    }

    @Test
    void bindsBothDirectionsForNestedDtoFromUnindexedDependency() {
        var type = applicationMapper.constructType(MutableObject.class);
        var writer = applicationMapper._serializationContext().findRootValueSerializer(type).properties().next();
        assertThat(writer.getName()).isEqualTo("value");
        assertThat(writer.getClass().getEnclosingClass()).isEqualTo(GeneratedPropertyWriters.class);
        var deserializer = (BeanDeserializerBase) applicationMapper._deserializationContext().findRootValueDeserializer(type);
        var setter = deserializer.findProperty(PropertyName.construct("value"));
        assertThat(setter).isInstanceOfSatisfying(MethodProperty.class,
                property -> assertThat(property.hasValueSetter()).as("generated reference setter").isTrue());
        var bean = new MutableObject<Object>() {
            @Override
            public void setValue(Object value) {
                AccessorFixtures.hit("setValue");
                super.setValue(value);
            }
        };
        takeCalls();
        applicationMapper.readerFor(type).withValueToUpdate(bean).readValue("{\"value\":\"nested\"}");
        assertThat(takeCalls()).containsExactly("setValue=generated");
        assertThat(bean.getValue()).isEqualTo("nested");
    }

    @Test
    void innerClassRequiresAnEnclosingInstance() throws Exception {
        var deserializer = (BeanDeserializerBase) applicationMapper._deserializationContext()
                .findRootValueDeserializer(applicationMapper.constructType(AccessorFixtures.Inner.class));
        assertThat(deserializer.getValueInstantiator()).isExactlyInstanceOf(StdValueInstantiator.class);
        assertThat(deserializer.getValueInstantiator().canCreateUsingDefault()).isFalse();
    }

    @ParameterizedTest(name = "generated access after mapper restore, used before serialization = {0}")
    @ValueSource(booleans = { false, true })
    void javaSerializedMapperRebindsAccessors(boolean usedBeforeSerialization) throws Exception {
        var builder = JsonMapper.builder();
        register.customize(builder);
        var mapper = builder.build();
        if (usedBeforeSerialization) {
            assertGeneratedAccess(mapper);
        }
        var bytes = new ByteArrayOutputStream();
        try (var out = new ObjectOutputStream(bytes)) {
            out.writeObject(mapper);
        }
        try (var in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            assertGeneratedAccess((ObjectMapper) in.readObject());
        }
    }

    private static void assertGeneratedAccess(ObjectMapper mapper) {
        takeCalls();
        try {
            assertThat(mapper.writeValueAsString(new Bean())).isEqualTo("{\"value\":2}");
            assertThat(mapper.readValue("{\"value\":42}", Priority.class).value).isEqualTo(42);
            assertThat(takeCalls()).containsExactly("getValue=generated", "int=generated");
        } finally {
            takeCalls();
        }
    }

    record Failure(String type, String message, String parser, String location, List<String> path, List<String> causes) {
    }

    private static Failure failure(JacksonException error) {
        List<String> causes = new ArrayList<>();
        for (Throwable cause = error.getCause(); cause != null; cause = cause.getCause()) {
            causes.add(cause.getClass().getName() + ": " + cause.getMessage());
        }
        return new Failure(error.getClass().getName(), error.getOriginalMessage(),
                error.processor() == null ? null : error.processor().getClass().getName(), String.valueOf(error.getLocation()),
                error.getPath().stream().map(Object::toString).toList(), causes);
    }

    private Object compareWithDatabind(Function<JsonMapper, ?> operation, String... expectedAccess) {
        return compareWithDatabind(builder -> {
        }, operation, expectedAccess);
    }

    private Object compareWithDatabind(Consumer<JsonMapper.Builder> configure, Function<JsonMapper, ?> operation,
            String... expectedAccess) {
        takeCalls();
        try {
            var stock = JsonMapper.builder();
            configure.accept(stock);
            var expected = operation.apply(stock.build());
            assertThat(takeCalls()).as("stock Jackson access").containsExactlyInAnyOrderElementsOf(
                    Arrays.stream(expectedAccess).map(call -> call.replace("=generated", "=jackson")).toList());

            var optimized = JsonMapper.builder();
            configure.accept(optimized);
            register.customize(optimized);
            var actual = operation.apply(optimized.build());
            assertThat(takeCalls()).as("Quarkus access").containsExactlyInAnyOrder(expectedAccess);
            assertThat(actual).as("result with generated access").isEqualTo(expected);
            return actual;
        } finally {
            takeCalls();
        }
    }

    @Test
    void discoversBothPayloadsOfTheSameGenericEndpointType() {
        var resource = new AccessorFixtures.Resource();
        assertThat(
                compareWithDatabind(mapper -> mapper.writeValueAsString(List.of(resource.firstPage(), resource.secondPage())),
                        "first=generated", "second=generated"))
                .isEqualTo("[{\"result\":{\"count\":1}},{\"result\":{\"count\":2}}]");
    }

    @Test
    void usesDefaultConstructor() {
        assertThat(compareWithDatabind(m -> m.readValue("{}", Created.class).source, "constructor=generated"))
                .isEqualTo("constructor");
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void deserializerModifierSeesJacksonSetterAndCreatorAndLeavesWritesOptimized(boolean rebuild) {
        var module = new SimpleModule().setDeserializerModifier(new ValueDeserializerModifier() {
            @Override
            public BeanDeserializerBuilder updateBuilder(DeserializationConfig config,
                    BeanDescription.Supplier description, BeanDeserializerBuilder builder) {
                if (description.getBeanClass() == Created.class
                        && builder.getValueInstantiator().getClass() == StdValueInstantiator.class) {
                    var factory = description.getClassInfo().getFactoryMethods().stream()
                            .filter(method -> method.getName().equals("make")).findFirst().orElseThrow();
                    ((StdValueInstantiator) builder.getValueInstantiator())
                            .configureFromObjectSettings(factory, null, null, null, null, null);
                } else if (description.getBeanClass() == Priority.class) {
                    var setter = builder.findProperty(PropertyName.construct("value"));
                    if (setter.getClass() == MethodProperty.class) {
                        builder.addOrReplaceProperty(setter.withValueDeserializer(new ValueDeserializer<Integer>() {
                            @Override
                            public Integer deserialize(JsonParser parser, DeserializationContext context) {
                                return parser.getIntValue() + 100;
                            }
                        }), true);
                    }
                }
                return builder;
            }
        });
        var mapper = withModifier(module, rebuild);
        takeCalls();
        assertThat(mapper.readValue("{\"value\":7}", Priority.class).value).isEqualTo(107);
        assertThat(mapper.readValue("{}", Created.class).source).isEqualTo("factory");
        assertThat(mapper.writeValueAsString(new Bean())).isEqualTo("{\"value\":2}");
        assertThat(takeCalls()).containsExactly("int=jackson", "factory=jackson", "getValue=generated");
    }

    @Test
    void mixInSelectsDefaultFactory() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Created.class, AccessorFixtures.SelectFactory.class),
                m -> m.readValue("{}", Created.class).source, "factory=generated")).isEqualTo("factory");
    }

    @Test
    void privateDefaultFactoryFallsBackToJackson() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Created.class, AccessorFixtures.SelectPrivateFactory.class),
                m -> m.readValue("{}", Created.class).source, "private factory=jackson")).isEqualTo("private factory");
    }

    // databind #3938
    @Test
    void buffersRecordSetterBeforeConstruction() {
        compareWithDatabind(m -> {
            var error = assertThrows(DatabindException.class,
                    () -> m.readValue("{\"id\":2,\"options\":\"x\"}", AccessorFixtures.Command.class));
            assertThat(error.getOriginalMessage()).contains("options rejected");
            return failure(error);
        }, "options=jackson");
    }

    @Test
    void invokesThrowingDefaultFactoryOnce() {
        compareWithDatabind(b -> b.addMixIn(Created.class, AccessorFixtures.SelectThrowingFactory.class),
                m -> failure(assertThrows(DatabindException.class, () -> m.readValue("{}", Created.class))),
                "throwing factory=generated");
    }

    @Test
    void problemHandlerRecoversFromDefaultFactoryFailure() {
        assertThat(compareWithDatabind(b -> b
                .addMixIn(Created.class, AccessorFixtures.SelectThrowingFactory.class)
                .addHandler(new DeserializationProblemHandler() {
                    @Override
                    public Object handleInstantiationProblem(DeserializationContext ctxt, Class<?> type,
                            Object argument, Throwable cause) {
                        return type == Created.class ? Created.make() : NOT_HANDLED;
                    }
                }), m -> m.readValue("{}", Created.class).source, "throwing factory=generated", "factory=jackson"))
                .isEqualTo("factory");
    }

    @Test
    void respectsCustomValueInstantiator() {
        assertThat(
                compareWithDatabind(b -> b.addModule(new SimpleModule().setValueInstantiators(new SimpleValueInstantiators() {
                    @Override
                    public ValueInstantiator modifyValueInstantiator(DeserializationConfig config,
                            BeanDescription.Supplier bean, ValueInstantiator original) {
                        if (bean.getBeanClass() != Created.class) {
                            return original;
                        }
                        return new StdValueInstantiator((StdValueInstantiator) original) {
                            @Override
                            public Object createUsingDefault(DeserializationContext ctxt) {
                                return Created.make();
                            }
                        };
                    }
                })), m -> m.readValue("{}", Created.class).source, "factory=jackson")).isEqualTo("factory");
    }

    // TestMixinSerForFields
    @Test
    void fieldMixInChangesVisibleFields() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Fields.class, AddB.class), m -> writeFields(m, new Fields()),
                "writer(a)=generated", "writer(banana)=jackson")).isEqualTo("{\"a\":\"1\",\"banana\":\"2\"}");
    }

    // TestMixinSerForFields
    @Test
    void inheritedFieldMixInChangesVisibleFields() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Inherited.class, AddB.class).addMixIn(Fields.class, HideA.class),
                m -> writeFields(m, new Inherited()), "writer(banana)=jackson")).isEqualTo("{\"banana\":\"2\"}");
    }

    // databind #1033
    @Test
    void prefersPrimitiveSetterOverBeanOverload() {
        assertThat(compareWithDatabind(m -> m.readValue("{\"value\":42}", Priority.class).value, "int=generated"))
                .isEqualTo(42);
    }

    @Test
    void resolvedSetterRetainsJacksonPropertyIndex() {
        assertThat(compareWithDatabind(m -> {
            var deserializer = (BeanDeserializerBase) m._deserializationContext()
                    .findRootValueDeserializer(m.constructType(Priority.class));
            var property = deserializer.findProperty(PropertyName.construct("value"));
            assertThat(property.getPropertyIndex()).isNotNegative();
            assertThat(deserializer.findProperty(property.getPropertyIndex())).isSameAs(property);
            return m.readValue("{\"value\":42}", Priority.class).value;
        }, "int=generated")).isEqualTo(42);
    }

    @Test
    void objectIdWrapperRetainsJacksonPropertyIndex() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Fields.class, AccessorFixtures.IdentifiedField.class), m -> {
            var deserializer = (BeanDeserializerBase) m._deserializationContext()
                    .findRootValueDeserializer(m.constructType(Fields.class));
            var property = deserializer.findProperty(PropertyName.construct("a"));
            assertThat(property).isInstanceOf(ObjectIdReferenceProperty.class);
            assertThat(deserializer.findProperty(0)).isSameAs(property);
            return property.getPropertyIndex();
        })).isEqualTo(0);
    }

    @Test
    void quotedIntegerUsesJacksonCoercion() {
        assertThat(compareWithDatabind(m -> m.readValue("{\"value\":\"7\"}", Priority.class).value, "int=jackson"))
                .isEqualTo(7);
    }

    @Test
    void nullIntegerUsesConfiguredDefault() {
        assertThat(compareWithDatabind(b -> b.disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES),
                m -> m.readValue("{\"value\":null}", Priority.class).value, "int=jackson")).isEqualTo(0);
    }

    @Test
    void activeViewControlsIntegerAssignment() {
        assertThat(compareWithDatabind(b -> b.enable(MapperFeature.DEFAULT_VIEW_INCLUSION),
                m -> m.readerWithView(Priority.class).forType(Priority.class)
                        .<Priority> readValue("{\"value\":7}").value,
                "int=jackson")).isEqualTo(7);
    }

    @Test
    void propertyModifierCanAssignView() {
        assertThat(compareWithDatabind(b -> b.enable(MapperFeature.DEFAULT_VIEW_INCLUSION)
                .addModule(new SimpleModule().setDeserializerModifier(new ValueDeserializerModifier() {
                    @Override
                    public BeanDeserializerBuilder updateBuilder(DeserializationConfig config,
                            BeanDescription.Supplier description, BeanDeserializerBuilder builder) {
                        if (description.getBeanClass() == Priority.class) {
                            builder.findProperty(PropertyName.construct("value"))
                                    .setViews(new Class<?>[] { Priority.class });
                        }
                        return builder;
                    }
                })), m -> m.readerWithView(Bean.class).forType(Priority.class)
                        .<Priority> readValue("{\"value\":7}").value))
                .isEqualTo(0);
    }

    @Test
    void valueCodecsKeepGeneratedAccessEligible() {
        var module = new SimpleModule()
                .addSerializer(Integer.class, ToStringSerializer.instance)
                .addDeserializer(int.class, new ValueDeserializer<Integer>() {
                    @Override
                    public Integer deserialize(JsonParser p, DeserializationContext ctxt) {
                        return p.getIntValue() * 10;
                    }
                });
        assertThat(compareWithDatabind(b -> b.addModule(module), m -> List.of(
                m.writeValueAsString(new Bean()), m.readValue("{\"value\":7}", Priority.class).value,
                m.readValue("{}", Created.class).source), "getValue=generated", "int=jackson", "constructor=generated"))
                .isEqualTo(List.of("{\"value\":\"2\"}", 70, "constructor"));
    }

    @Test
    void readsNativeLongBooleanAndDoubleTokens() {
        assertThat(compareWithDatabind(m -> readPrimitives(m, "{\"count\":12345678901,\"enabled\":true,\"ratio\":0.5}"),
                "long=generated", "boolean=generated", "double=generated")).isEqualTo(List.of(12345678901L, true, 0.5d));
    }

    @Test
    void readsFalseBooleanToken() {
        assertThat(compareWithDatabind(m -> m.readValue("{\"enabled\":false}", Primitives.class).enabled, "boolean=generated"))
                .isEqualTo(false);
    }

    @Test
    void quotedLongBooleanAndDoubleUseJacksonCoercion() {
        assertThat(compareWithDatabind(m -> readPrimitives(m, "{\"count\":\"7\",\"enabled\":\"true\",\"ratio\":\"0.5\"}"),
                "long=jackson", "boolean=jackson", "double=jackson")).isEqualTo(List.of(7L, true, 0.5d));
    }

    @Test
    void nullPrimitivesUseConfiguredDefaults() {
        assertThat(compareWithDatabind(b -> b.disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES),
                m -> readPrimitives(m, "{\"count\":null,\"enabled\":null,\"ratio\":null}"), "long=jackson", "boolean=jackson",
                "double=jackson")).isEqualTo(List.of(0L, false, 0.0d));
    }

    @Test
    void doubleRespectsConfiguredIntegerCoercion() {
        assertThat(compareWithDatabind(b -> b.enable(MapperFeature.DEFAULT_VIEW_INCLUSION).withCoercionConfig(double.class,
                c -> c.setCoercion(CoercionInputShape.Integer, CoercionAction.AsEmpty)),
                m -> m.readValue("{\"ratio\":7}", Primitives.class).ratio, "double=jackson")).isEqualTo(0.0d);
    }

    @Test
    void readsByteShortFloatAndChar() {
        assertThat(compareWithDatabind(m -> {
            var bean = m.readValue("{\"octet\":255,\"small\":-32768,\"fraction\":1.0000000596046448,\"letter\":\"λ\"}",
                    Primitives.class);
            return List.of(bean.octet, bean.small, Float.floatToRawIntBits(bean.fraction), bean.letter);
        }, "byte=generated", "short=generated", "float=generated", "char=generated"))
                .isEqualTo(List.of((byte) -1, Short.MIN_VALUE, 0x3f800001, 'λ'));
    }

    @Test
    void coercesQuotedByteAndShortAndNumericChar() {
        assertThat(compareWithDatabind(m -> {
            var bean = m.readValue("{\"octet\":\"255\",\"small\":\"32767\",\"letter\":955}", Primitives.class);
            return List.of(bean.octet, bean.small, bean.letter);
        }, "byte=jackson", "short=jackson", "char=jackson")).isEqualTo(List.of((byte) -1, Short.MAX_VALUE, 'λ'));
    }

    @Test
    void rejectsByteOverflow() {
        compareWithDatabind(m -> failure(assertThrows(InputCoercionException.class,
                () -> m.readValue("{\"octet\":256}", Primitives.class))));
    }

    @Test
    void surrogatePairFailsAfterOneStringRead() {
        compareWithDatabind(m -> {
            try (var parser = new JsonParserDelegate(m.createParser("{\"letter\":\"😀\"}")) {
                int stringReads;

                @Override
                public String getString() {
                    if (hasToken(JsonToken.VALUE_STRING)) {
                        stringReads++;
                    }
                    return super.getString();
                }
            }) {
                var error = assertThrows(DatabindException.class, () -> m.readValue(parser, Primitives.class));
                assertThat(parser.stringReads).isOne();
                return failure(error);
            }
        });
    }

    @Test
    void recursiveUnwrappedWriterResolvesNestedScalarFormat() {
        assertThat(compareWithDatabind(m -> {
            var root = new AccessorFixtures.Recursive();
            root.value = 1;
            root.next = new AccessorFixtures.Recursive();
            root.next.value = 2;
            return m.writeValueAsString(root);
        }, "getValue=jackson", "getValue=jackson")).isEqualTo("{\"nested.value\":\"2\",\"value\":\"1\"}");
    }

    @Test
    void writesByteShortAndCharFields() {
        assertThat(compareWithDatabind(m -> {
            var bean = new Primitives();
            bean.octet = -1;
            bean.small = Short.MIN_VALUE;
            bean.letter = 'λ';
            var json = m.readTree(writeFields(m, bean));
            return List.of(json.get("octet").toString(), json.get("small").toString(), json.get("letter").toString());
        }, "getFraction=generated", "writer(count)=generated",
                "writer(enabled)=generated", "writer(ratio)=generated", "writer(fraction)=generated",
                "writer(octet)=generated", "writer(small)=generated", "writer(letter)=generated"))
                .isEqualTo(List.of("-1", "-32768", "\"λ\""));
    }

    @Test
    void writesMixedPrimitivesInArrayShape() {
        assertThat(compareWithDatabind(b -> b.withConfigOverride(Primitives.class,
                o -> o.setFormat(JsonFormat.Value.forShape(JsonFormat.Shape.ARRAY))), m -> {
                    var bean = new Primitives();
                    bean.count = 42L;
                    bean.enabled = true;
                    bean.fraction = 0.1f;
                    bean.letter = 'λ';
                    bean.octet = -1;
                    bean.ratio = 1.25;
                    bean.small = Short.MIN_VALUE;
                    return writeFields(m, bean);
                }, "getFraction=generated", "writer(count)=generated",
                "writer(enabled)=generated", "writer(fraction)=generated", "writer(letter)=generated",
                "writer(octet)=generated", "writer(ratio)=generated", "writer(small)=generated"))
                .isEqualTo("[42,true,0.1,\"λ\",-1,1.25,-32768]");
    }

    @Test
    void preservesFloatWireSpelling() {
        assertThat(compareWithDatabind(m -> {
            var bean = new Primitives();
            bean.fraction = 0.1f;
            return m.readTree(m.writeValueAsString(bean)).get("fraction").toString();
        }, "getFraction=generated")).isEqualTo("0.1");
    }

    @Test
    void floatRespectsIntegerCoercionAndStringOutputShape() {
        assertThat(compareWithDatabind(b -> b
                .withCoercionConfig(float.class, c -> c.setCoercion(CoercionInputShape.Integer, CoercionAction.AsEmpty))
                .withConfigOverride(Float.class, o -> o.setFormat(JsonFormat.Value.forShape(JsonFormat.Shape.STRING))), m -> {
                    var bean = m.readValue("{\"fraction\":7}", Primitives.class);
                    return m.readTree(m.writeValueAsString(bean)).get("fraction").toString();
                }, "float=jackson", "getFraction=jackson")).isEqualTo("\"0.0\"");
    }

    // databind #2979
    @Test
    void prefersAnnotatedSetter() {
        assertThat(compareWithDatabind(m -> m.readValue("{\"bloop\":true}", Annotated.class).stored, "object=jackson"))
                .isEqualTo(true);
    }

    // databind #3125
    @Test
    void prefersStringSetter() {
        assertThat(compareWithDatabind(m -> m.readValue("{\"value\":\"foo\"}", SetterOnly.class).stored, "string=jackson"))
                .isEqualTo("foo");
    }

    // databind #1347
    @Test
    void respectsSetterVisibilityOverride() {
        assertThat(compareWithDatabind(b -> b.withConfigOverride(Priority.class,
                o -> o.setVisibility(
                        JsonAutoDetect.Value.construct(PropertyAccessor.SETTER, JsonAutoDetect.Visibility.NONE))),
                m -> {
                    var property = ((BeanDeserializerBase) m._deserializationContext()
                            .findRootValueDeserializer(m.constructType(Priority.class)))
                            .findProperty(PropertyName.construct("value"));
                    assertThat(property.getClass().getEnclosingClass()).isNotEqualTo(GeneratedSettableProperties.class);
                    return m.readValue("{\"value\":3}", Priority.class).value;
                })).isEqualTo(3);
    }

    // databind #1347
    @Test
    void respectsGetterVisibilityOverride() {
        assertThat(compareWithDatabind(b -> b.withConfigOverride(Bean.class,
                o -> o.setVisibility(
                        JsonAutoDetect.Value.construct(PropertyAccessor.GETTER, JsonAutoDetect.Visibility.NONE)))
                .disable(SerializationFeature.FAIL_ON_EMPTY_BEANS), m -> m.writeValueAsString(new Bean()))).isEqualTo("{}");
    }

    @Test
    void customFilterHandlesPrimitiveIntGetter() {
        assertThat(compareWithDatabind(m -> {
            var bean = new FilteredCount();
            String included = m.writeValueAsString(bean);
            bean.count = 7;
            return List.of(included, m.writeValueAsString(bean));
        }, "getCount=jackson", "getCount=jackson")).isEqualTo(List.of("{\"count\":0}", "{}"));
    }

    @Test
    void suppressedPrimitiveKeepsItsArrayPosition() {
        assertThat(compareWithDatabind(b -> b.withConfigOverride(FilteredCount.class,
                o -> o.setFormat(JsonFormat.Value.forShape(JsonFormat.Shape.ARRAY))), m -> {
                    var bean = new FilteredCount();
                    String included = m.writeValueAsString(bean);
                    bean.count = 7;
                    return List.of(included, m.writeValueAsString(bean));
                }, "getCount=jackson", "getCount=jackson")).isEqualTo(List.of("[0]", "[null]"));
    }

    @Test
    void writesPrimitiveFieldWithStringFormat() {
        assertThat(compareWithDatabind(b -> b.withConfigOverride(int.class,
                o -> o.setFormat(JsonFormat.Value.forShape(JsonFormat.Shape.STRING))), m -> writeFields(m, new Priority()),
                "writer(value)=generated")).isEqualTo("{\"value\":\"0\"}");
    }

    @Test
    void runtimeMixInRenamesBothDirections() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Priority.class, AccessorFixtures.RenamedInt.class), m -> {
            var bean = m.readValue("{\"total\":42}", Priority.class);
            return List.of(bean.value, writeFields(m, bean));
        }, "int=generated", "writer(total)=generated")).isEqualTo(List.of(42, "{\"total\":42}"));
    }

    @Test
    void inaccessibleInheritedSetterParameterFallsBackToJackson() {
        assertThat(compareWithDatabind(
                m -> m.writeValueAsString(m.readValue("{\"payload\":{\"count\":7}}", AccessorFixtures.Child.class)),
                "setPayload=jackson", "getPayload=generated")).isEqualTo("{\"payload\":{\"count\":7}}");
    }

    @Test
    void usesGeneratedPublicGetter() {
        assertThat(compareWithDatabind(m -> m.writeValueAsString(new Bean()), "getValue=generated")).isEqualTo("{\"value\":2}");
    }

    @Test
    void renamedGetterKeepsGeneratedAccessor() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Bean.class, Renamed.class), m -> m.writeValueAsString(new Bean()),
                "getValue=generated")).isEqualTo("{\"renamed\":2}");
    }

    @Test
    void mixInSelectsJsonValueMethod() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Bean.class, AccessorFixtures.AsValue.class),
                m -> m.writeValueAsString(new Bean()), "secret=jackson")).isEqualTo("\"s\"");
    }

    @Test
    void mixInSelectsAnyGetter() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Bean.class, AccessorFixtures.ExtraKeys.class),
                m -> m.readValue(m.writeValueAsBytes(new Bean()), Map.class), "anyGetter=jackson", "getValue=generated"))
                .isEqualTo(Map.of("label", "x", "value", 2));
    }

    @Test
    void usesAnnotationSelectedConverter() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Bean.class, AccessorFixtures.Converted.class),
                m -> m.writeValueAsString(new Bean()), "getValue=generated")).isEqualTo("{\"value\":\"number-2\"}");
    }

    @Test
    void mixesGeneratedAndNonPublicGetters() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Bean.class, Mixed.class),
                m -> m.readTree(m.writeValueAsBytes(new Bean())).toString(), "getValue=generated", "secret=jackson"))
                .isEqualTo("{\"secret\":\"s\",\"value\":2}");
    }

    @Test
    void nonPublicBeanFallsBackToJackson() {
        assertThat(compareWithDatabind(m -> m.writeValueAsString(new Hidden()), "hiddenGetter=jackson"))
                .isEqualTo("{\"name\":\"x\"}");
    }

    @Test
    void mixInSelectsNumberOverload() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Bean.class, Numbers.class),
                m -> m.readValue("{\"value\":7}", Bean.class).stored(), "setNumber=generated")).isEqualTo(-7);
    }

    @Test
    void mixInSelectsIntegerOverload() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Bean.class, Integers.class),
                m -> m.readValue("{\"value\":7}", Bean.class).stored(), "setInteger=jackson")).isEqualTo(7);
    }

    @Test
    void updatesExistingBeanInPlace() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Bean.class, Numbers.class), m -> {
            var existing = new Bean();
            Object result = m.readerForUpdating(existing).readValue("{\"value\":7}");
            return List.of(result == existing, existing.stored());
        }, "setNumber=generated")).isEqualTo(List.of(true, -7));
    }

    @Test
    void unwrappedNestedWriterKeepsGeneratedAccessorAfterRenaming() {
        assertThat(compareWithDatabind(m -> {
            var wrapper = new AccessorFixtures.UnwrappedBean();
            wrapper.bean = new Bean();
            return m.writeValueAsString(wrapper);
        }, "getValue=generated")).isEqualTo("{\"nested.value\":2}");
    }

    @Test
    void unwrappedSetterFailureUsesBufferedParser() {
        compareWithDatabind(b -> b.addMixIn(Bean.class, Numbers.class), m -> {
            var error = assertThrows(DatabindException.class,
                    () -> m.readValue("{\"nested.value\":13}", AccessorFixtures.UnwrappedBean.class));
            return failure(error);
        }, "setNumber=generated");
    }

    @Test
    void propagatesPrimitiveSetterFailure() {
        compareWithDatabind(m -> {
            var error = assertThrows(DatabindException.class, () -> m.readValue("{\"value\":-1}", Priority.class));
            assertThat(error.getOriginalMessage()).contains("negative");
            return failure(error);
        }, "int=generated");
    }

    @Test
    void rejectsIncompatibleDeserializerResultForUnwrappedProperty() {
        compareWithDatabind(b -> b.addMixIn(Bean.class, AccessorFixtures.WrongNumberDeserializer.class),
                m -> failure(assertThrows(DatabindException.class,
                        () -> m.readValue("{\"nested.value\":\"text\"}", AccessorFixtures.UnwrappedBean.class))));
    }

    @Test
    void rejectsIncompatibleUpdateReceiver() {
        compareWithDatabind(m -> failure(assertThrows(DatabindException.class,
                () -> m.readerFor(Priority.class).withValueToUpdate(new Fields()).readValue("{\"value\":1}"))));
    }

    @Test
    void acceptsDeclaringClassForInheritedFieldUpdate() {
        assertThat(compareWithDatabind(m -> {
            var receiver = new Fields();
            m.readerFor(Inherited.class).withValueToUpdate(receiver).readValue("{\"a\":\"updated\"}");
            return receiver.a;
        })).isEqualTo("updated");
    }

    @Test
    void invokesSetterThrowingClassCastExceptionOnce() {
        compareWithDatabind(b -> b.addMixIn(Bean.class, Numbers.class),
                m -> failure(assertThrows(DatabindException.class, () -> m.readValue("{\"value\":14}", Bean.class))),
                "setNumber=generated");
    }

    @Test
    void preservesSetterFailurePath() {
        compareWithDatabind(b -> b.addMixIn(Bean.class, Numbers.class), m -> {
            var error = assertThrows(DatabindException.class,
                    () -> m.readValue("{\"value\":13}", Bean.class));
            assertThat(error.getOriginalMessage()).contains("rejected value");
            assertThat(error.getPath()).extracting(r -> r.getPropertyName()).containsExactly("value");
            return failure(error);
        }, "setNumber=generated");
    }

    @Test
    void nullStringTextSkipsAssignment() {
        assertThat(compareWithDatabind(b -> b.enable(MapperFeature.DEFAULT_VIEW_INCLUSION).withConfigOverride(String.class,
                o -> o.setNullHandling(JsonSetter.Value.forValueNulls(Nulls.SKIP))), m -> {
                    try (var parser = new JsonParserDelegate(m.createParser("{\"a\":\"text\"}")) {
                        @Override
                        public String getString() {
                            return hasToken(JsonToken.VALUE_STRING) ? null : super.getString();
                        }
                    }) {
                        return m.readValue(parser, Fields.class).a;
                    }
                })).isEqualTo("1");
    }

    @Test
    void assignsExplicitNull() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Bean.class, AccessorFixtures.NullableNumbers.class),
                m -> m.readValue("{\"value\":null}", Bean.class).stored(), "setNumber=generated")).isNull();
    }

    @Test
    void assignsPolymorphicNullWithNullsSkip() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Bean.class, AccessorFixtures.TypedNumbers.class),
                m -> m.readValue("{\"value\":{\"kind\":\"unknown\"}}", Bean.class).stored(), "setNumber=generated"))
                .isNull();
    }

    @Test
    void skipsExplicitNull() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Bean.class, Numbers.class),
                m -> m.readValue("{\"value\":null}", Bean.class).stored())).isEqualTo(2);
    }

    @Test
    void mixInSelectsAnySetter() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Bean.class, Any.class),
                m -> m.readValue("{\"extraKey\":\"x\"}", Bean.class).extra, "anySetter=jackson")).isEqualTo("extraKey=x");
    }

    // databind #3125
    @Test
    void reportsConflictingSetters() {
        compareWithDatabind(m -> {
            var error = assertThrows(InvalidDefinitionException.class,
                    () -> m.readValue("{\"value\":1}", Conflict.class));
            assertThat(error.getOriginalMessage()).contains("Conflicting setter definitions");
            assertThat(error.getPath()).isEmpty();
            return failure(error);
        });
    }

    private static List<?> readPrimitives(JsonMapper mapper, String json) {
        var bean = mapper.readValue(json, Primitives.class);
        return List.of(bean.count, bean.enabled, bean.ratio);
    }

    // Direct field loads have no Java frame to sample. Report the installed writer and serialize distinct field values.
    private static String writeFields(JsonMapper mapper, Object bean) {
        mapper._serializationContext().findRootValueSerializer(bean.getClass()).properties().forEachRemaining(
                writer -> AccessorFixtures.binding(writer.getName(),
                        writer.getClass().getEnclosingClass() == GeneratedPropertyWriters.class));
        return mapper.writeValueAsString(bean);
    }
}
