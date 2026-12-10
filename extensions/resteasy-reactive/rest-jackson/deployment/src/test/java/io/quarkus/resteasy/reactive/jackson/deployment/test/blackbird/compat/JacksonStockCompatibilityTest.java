package io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.compat;

import static io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.compat.CompatFixtures.takeCalls;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.fasterxml.jackson.annotation.PropertyAccessor;

import io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.compat.CompatFixtures.AddB;
import io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.compat.CompatFixtures.Annotated;
import io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.compat.CompatFixtures.Any;
import io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.compat.CompatFixtures.Bean;
import io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.compat.CompatFixtures.Conflict;
import io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.compat.CompatFixtures.Created;
import io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.compat.CompatFixtures.Fields;
import io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.compat.CompatFixtures.FilteredCount;
import io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.compat.CompatFixtures.Hidden;
import io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.compat.CompatFixtures.HideA;
import io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.compat.CompatFixtures.Inherited;
import io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.compat.CompatFixtures.Integers;
import io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.compat.CompatFixtures.Mixed;
import io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.compat.CompatFixtures.Numbers;
import io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.compat.CompatFixtures.Primitives;
import io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.compat.CompatFixtures.Priority;
import io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.compat.CompatFixtures.Renamed;
import io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.compat.CompatFixtures.SetterOnly;
import io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.compat.other.InheritedSetter;
import io.quarkus.resteasy.reactive.jackson.runtime.serialisers.PrebakedBlackbirdCustomizer;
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

/**
 * Compares stock Jackson with the same mapper configuration plus the Blackbird codecs prebaked by Quarkus augmentation
 * ({@link PrebakedBlackbirdCustomizer}). Results, failures and the DTO members called (and how often) must be equal.
 * DTO methods record whether a prebaked codec ({@code prebaked}) or databind ({@code jackson}) called them; the
 * {@code COMPAT} lines show it per test. Which beans get a codec is Blackbird's decision and is not asserted.
 * Ported from the accessor attempt (commit a984a6411ea) without its accessor-specific tests and expected routes.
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
public class JacksonStockCompatibilityTest {
    @RegisterExtension
    static final QuarkusExtensionTest APP = new QuarkusExtensionTest()
            .withApplicationRoot(
                    jar -> jar.addClasses(CompatFixtures.class).addClasses(CompatFixtures.class.getDeclaredClasses())
                            .addPackage(InheritedSetter.class.getPackage()))
            .overrideConfigKey("quarkus.rest.jackson.optimization.enable-reflection-free-serializers", "true");

    @Inject
    ObjectMapper applicationMapper;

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
                m -> m.writeValueAsString(new CompatFixtures.SelfReference())))
                .isEqualTo("{\"self\":null}");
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
        });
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

    private Object compareWithDatabind(Function<JsonMapper, ?> operation) {
        return compareWithDatabind(builder -> {
        }, operation);
    }

    private Object compareWithDatabind(Consumer<JsonMapper.Builder> configure, Function<JsonMapper, ?> operation) {
        takeCalls();
        try {
            var stock = JsonMapper.builder();
            configure.accept(stock);
            var expected = operation.apply(stock.build());
            var stockCalls = takeCalls();

            var optimized = JsonMapper.builder();
            configure.accept(optimized);
            new PrebakedBlackbirdCustomizer().customize(optimized);
            var actual = operation.apply(optimized.build());
            var optimizedCalls = takeCalls();
            System.out.println("COMPAT " + testName() + " stock=" + stockCalls + " optimized=" + optimizedCalls);
            assertThat(members(optimizedCalls)).as("members called, and how often, compared with stock Jackson")
                    .containsExactlyInAnyOrderElementsOf(members(stockCalls));
            assertThat(actual).as("result with Blackbird prebaked codecs").isEqualTo(expected);
            return actual;
        } finally {
            takeCalls();
        }
    }

    @Test
    void discoversBothPayloadsOfTheSameGenericEndpointType() {
        var resource = new CompatFixtures.Resource();
        assertThat(
                compareWithDatabind(mapper -> mapper.writeValueAsString(List.of(resource.firstPage(), resource.secondPage()))))
                .isEqualTo("[{\"result\":{\"count\":1}},{\"result\":{\"count\":2}}]");
    }

    @Test
    void usesDefaultConstructor() {
        assertThat(compareWithDatabind(m -> m.readValue("{}", Created.class).source))
                .isEqualTo("constructor");
    }

    @Test
    void mixInSelectsDefaultFactory() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Created.class, CompatFixtures.SelectFactory.class),
                m -> m.readValue("{}", Created.class).source)).isEqualTo("factory");
    }

    @Test
    void privateDefaultFactoryFallsBackToJackson() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Created.class, CompatFixtures.SelectPrivateFactory.class),
                m -> m.readValue("{}", Created.class).source)).isEqualTo("private factory");
    }

    // databind #3938
    @Test
    void buffersRecordSetterBeforeConstruction() {
        compareWithDatabind(m -> {
            var error = assertThrows(DatabindException.class,
                    () -> m.readValue("{\"id\":2,\"options\":\"x\"}", CompatFixtures.Command.class));
            assertThat(error.getOriginalMessage()).contains("options rejected");
            return failure(error);
        });
    }

    @Test
    void invokesThrowingDefaultFactoryOnce() {
        compareWithDatabind(b -> b.addMixIn(Created.class, CompatFixtures.SelectThrowingFactory.class),
                m -> failure(assertThrows(DatabindException.class, () -> m.readValue("{}", Created.class))));
    }

    @Test
    void problemHandlerRecoversFromDefaultFactoryFailure() {
        assertThat(compareWithDatabind(b -> b
                .addMixIn(Created.class, CompatFixtures.SelectThrowingFactory.class)
                .addHandler(new DeserializationProblemHandler() {
                    @Override
                    public Object handleInstantiationProblem(DeserializationContext ctxt, Class<?> type,
                            Object argument, Throwable cause) {
                        return type == Created.class ? Created.make() : NOT_HANDLED;
                    }
                }), m -> m.readValue("{}", Created.class).source))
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
                })), m -> m.readValue("{}", Created.class).source)).isEqualTo("factory");
    }

    // TestMixinSerForFields
    @Test
    void fieldMixInChangesVisibleFields() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Fields.class, AddB.class), m -> writeFields(m, new Fields())))
                .isEqualTo("{\"a\":\"1\",\"banana\":\"2\"}");
    }

    // TestMixinSerForFields
    @Test
    void inheritedFieldMixInChangesVisibleFields() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Inherited.class, AddB.class).addMixIn(Fields.class, HideA.class),
                m -> writeFields(m, new Inherited()))).isEqualTo("{\"banana\":\"2\"}");
    }

    // databind #1033
    @Test
    void prefersPrimitiveSetterOverBeanOverload() {
        assertThat(compareWithDatabind(m -> m.readValue("{\"value\":42}", Priority.class).value))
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
        })).isEqualTo(42);
    }

    @Test
    void objectIdWrapperRetainsJacksonPropertyIndex() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Fields.class, CompatFixtures.IdentifiedField.class), m -> {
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
        assertThat(compareWithDatabind(m -> m.readValue("{\"value\":\"7\"}", Priority.class).value))
                .isEqualTo(7);
    }

    @Test
    void nullIntegerUsesConfiguredDefault() {
        assertThat(compareWithDatabind(b -> b.disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES),
                m -> m.readValue("{\"value\":null}", Priority.class).value)).isEqualTo(0);
    }

    @Test
    void activeViewControlsIntegerAssignment() {
        assertThat(compareWithDatabind(b -> b.enable(MapperFeature.DEFAULT_VIEW_INCLUSION),
                m -> m.readerWithView(Priority.class).forType(Priority.class)
                        .<Priority> readValue("{\"value\":7}").value))
                .isEqualTo(7);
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
                m.readValue("{}", Created.class).source)))
                .isEqualTo(List.of("{\"value\":\"2\"}", 70, "constructor"));
    }

    @Test
    void readsNativeLongBooleanAndDoubleTokens() {
        assertThat(compareWithDatabind(m -> readPrimitives(m, "{\"count\":12345678901,\"enabled\":true,\"ratio\":0.5}")))
                .isEqualTo(List.of(12345678901L, true, 0.5d));
    }

    @Test
    void readsFalseBooleanToken() {
        assertThat(compareWithDatabind(m -> m.readValue("{\"enabled\":false}", Primitives.class).enabled))
                .isEqualTo(false);
    }

    @Test
    void quotedLongBooleanAndDoubleUseJacksonCoercion() {
        assertThat(compareWithDatabind(m -> readPrimitives(m, "{\"count\":\"7\",\"enabled\":\"true\",\"ratio\":\"0.5\"}")))
                .isEqualTo(List.of(7L, true, 0.5d));
    }

    @Test
    void nullPrimitivesUseConfiguredDefaults() {
        assertThat(compareWithDatabind(b -> b.disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES),
                m -> readPrimitives(m, "{\"count\":null,\"enabled\":null,\"ratio\":null}")))
                .isEqualTo(List.of(0L, false, 0.0d));
    }

    @Test
    void doubleRespectsConfiguredIntegerCoercion() {
        assertThat(compareWithDatabind(b -> b.enable(MapperFeature.DEFAULT_VIEW_INCLUSION).withCoercionConfig(double.class,
                c -> c.setCoercion(CoercionInputShape.Integer, CoercionAction.AsEmpty)),
                m -> m.readValue("{\"ratio\":7}", Primitives.class).ratio)).isEqualTo(0.0d);
    }

    @Test
    void readsByteShortFloatAndChar() {
        assertThat(compareWithDatabind(m -> {
            var bean = m.readValue("{\"octet\":255,\"small\":-32768,\"fraction\":1.0000000596046448,\"letter\":\"λ\"}",
                    Primitives.class);
            return List.of(bean.octet, bean.small, Float.floatToRawIntBits(bean.fraction), bean.letter);
        }))
                .isEqualTo(List.of((byte) -1, Short.MIN_VALUE, 0x3f800001, 'λ'));
    }

    @Test
    void coercesQuotedByteAndShortAndNumericChar() {
        assertThat(compareWithDatabind(m -> {
            var bean = m.readValue("{\"octet\":\"255\",\"small\":\"32767\",\"letter\":955}", Primitives.class);
            return List.of(bean.octet, bean.small, bean.letter);
        })).isEqualTo(List.of((byte) -1, Short.MAX_VALUE, 'λ'));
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
            var root = new CompatFixtures.Recursive();
            root.value = 1;
            root.next = new CompatFixtures.Recursive();
            root.next.value = 2;
            return m.writeValueAsString(root);
        })).isEqualTo("{\"nested.value\":\"2\",\"value\":\"1\"}");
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
        }))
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
                }))
                .isEqualTo("[42,true,0.1,\"λ\",-1,1.25,-32768]");
    }

    @Test
    void preservesFloatWireSpelling() {
        assertThat(compareWithDatabind(m -> {
            var bean = new Primitives();
            bean.fraction = 0.1f;
            return m.readTree(m.writeValueAsString(bean)).get("fraction").toString();
        })).isEqualTo("0.1");
    }

    @Test
    void floatRespectsIntegerCoercionAndStringOutputShape() {
        assertThat(compareWithDatabind(b -> b
                .withCoercionConfig(float.class, c -> c.setCoercion(CoercionInputShape.Integer, CoercionAction.AsEmpty))
                .withConfigOverride(Float.class, o -> o.setFormat(JsonFormat.Value.forShape(JsonFormat.Shape.STRING))), m -> {
                    var bean = m.readValue("{\"fraction\":7}", Primitives.class);
                    return m.readTree(m.writeValueAsString(bean)).get("fraction").toString();
                })).isEqualTo("\"0.0\"");
    }

    // databind #2979
    @Test
    void prefersAnnotatedSetter() {
        assertThat(compareWithDatabind(m -> m.readValue("{\"bloop\":true}", Annotated.class).stored))
                .isEqualTo(true);
    }

    // databind #3125
    @Test
    void prefersStringSetter() {
        assertThat(compareWithDatabind(m -> m.readValue("{\"value\":\"foo\"}", SetterOnly.class).stored))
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
        })).isEqualTo(List.of("{\"count\":0}", "{}"));
    }

    @Test
    void suppressedPrimitiveKeepsItsArrayPosition() {
        assertThat(compareWithDatabind(b -> b.withConfigOverride(FilteredCount.class,
                o -> o.setFormat(JsonFormat.Value.forShape(JsonFormat.Shape.ARRAY))), m -> {
                    var bean = new FilteredCount();
                    String included = m.writeValueAsString(bean);
                    bean.count = 7;
                    return List.of(included, m.writeValueAsString(bean));
                })).isEqualTo(List.of("[0]", "[null]"));
    }

    @Test
    void writesPrimitiveFieldWithStringFormat() {
        assertThat(compareWithDatabind(b -> b.withConfigOverride(int.class,
                o -> o.setFormat(JsonFormat.Value.forShape(JsonFormat.Shape.STRING))), m -> writeFields(m, new Priority())))
                .isEqualTo("{\"value\":\"0\"}");
    }

    @Test
    void runtimeMixInRenamesBothDirections() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Priority.class, CompatFixtures.RenamedInt.class), m -> {
            var bean = m.readValue("{\"total\":42}", Priority.class);
            return List.of(bean.value, writeFields(m, bean));
        })).isEqualTo(List.of(42, "{\"total\":42}"));
    }

    @Test
    void inaccessibleInheritedSetterParameterFallsBackToJackson() {
        assertThat(compareWithDatabind(
                m -> m.writeValueAsString(m.readValue("{\"payload\":{\"count\":7}}", CompatFixtures.Child.class))))
                .isEqualTo("{\"payload\":{\"count\":7}}");
    }

    @Test
    void usesGeneratedPublicGetter() {
        assertThat(compareWithDatabind(m -> m.writeValueAsString(new Bean()))).isEqualTo("{\"value\":2}");
    }

    @Test
    void renamedGetterKeepsGeneratedAccessor() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Bean.class, Renamed.class), m -> m.writeValueAsString(new Bean())))
                .isEqualTo("{\"renamed\":2}");
    }

    @Test
    void mixInSelectsJsonValueMethod() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Bean.class, CompatFixtures.AsValue.class),
                m -> m.writeValueAsString(new Bean()))).isEqualTo("\"s\"");
    }

    @Test
    void mixInSelectsAnyGetter() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Bean.class, CompatFixtures.ExtraKeys.class),
                m -> m.readValue(m.writeValueAsBytes(new Bean()), Map.class)))
                .isEqualTo(Map.of("label", "x", "value", 2));
    }

    @Test
    void usesAnnotationSelectedConverter() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Bean.class, CompatFixtures.Converted.class),
                m -> m.writeValueAsString(new Bean()))).isEqualTo("{\"value\":\"number-2\"}");
    }

    @Test
    void mixesGeneratedAndNonPublicGetters() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Bean.class, Mixed.class),
                m -> m.readTree(m.writeValueAsBytes(new Bean())).toString()))
                .isEqualTo("{\"secret\":\"s\",\"value\":2}");
    }

    @Test
    void nonPublicBeanFallsBackToJackson() {
        assertThat(compareWithDatabind(m -> m.writeValueAsString(new Hidden())))
                .isEqualTo("{\"name\":\"x\"}");
    }

    @Test
    void mixInSelectsNumberOverload() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Bean.class, Numbers.class),
                m -> m.readValue("{\"value\":7}", Bean.class).stored())).isEqualTo(-7);
    }

    @Test
    void mixInSelectsIntegerOverload() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Bean.class, Integers.class),
                m -> m.readValue("{\"value\":7}", Bean.class).stored())).isEqualTo(7);
    }

    @Test
    void updatesExistingBeanInPlace() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Bean.class, Numbers.class), m -> {
            var existing = new Bean();
            Object result = m.readerForUpdating(existing).readValue("{\"value\":7}");
            return List.of(result == existing, existing.stored());
        })).isEqualTo(List.of(true, -7));
    }

    @Test
    void unwrappedNestedWriterKeepsGeneratedAccessorAfterRenaming() {
        assertThat(compareWithDatabind(m -> {
            var wrapper = new CompatFixtures.UnwrappedBean();
            wrapper.bean = new Bean();
            return m.writeValueAsString(wrapper);
        })).isEqualTo("{\"nested.value\":2}");
    }

    @Test
    void unwrappedSetterFailureUsesBufferedParser() {
        compareWithDatabind(b -> b.addMixIn(Bean.class, Numbers.class), m -> {
            var error = assertThrows(DatabindException.class,
                    () -> m.readValue("{\"nested.value\":13}", CompatFixtures.UnwrappedBean.class));
            return failure(error);
        });
    }

    @Test
    void propagatesPrimitiveSetterFailure() {
        compareWithDatabind(m -> {
            var error = assertThrows(DatabindException.class, () -> m.readValue("{\"value\":-1}", Priority.class));
            assertThat(error.getOriginalMessage()).contains("negative");
            return failure(error);
        });
    }

    @Test
    void rejectsIncompatibleDeserializerResultForUnwrappedProperty() {
        compareWithDatabind(b -> b.addMixIn(Bean.class, CompatFixtures.WrongNumberDeserializer.class),
                m -> failure(assertThrows(DatabindException.class,
                        () -> m.readValue("{\"nested.value\":\"text\"}", CompatFixtures.UnwrappedBean.class))));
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
                m -> failure(assertThrows(DatabindException.class, () -> m.readValue("{\"value\":14}", Bean.class))));
    }

    @Test
    void preservesSetterFailurePath() {
        compareWithDatabind(b -> b.addMixIn(Bean.class, Numbers.class), m -> {
            var error = assertThrows(DatabindException.class,
                    () -> m.readValue("{\"value\":13}", Bean.class));
            assertThat(error.getOriginalMessage()).contains("rejected value");
            assertThat(error.getPath()).extracting(r -> r.getPropertyName()).containsExactly("value");
            return failure(error);
        });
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
        assertThat(compareWithDatabind(b -> b.addMixIn(Bean.class, CompatFixtures.NullableNumbers.class),
                m -> m.readValue("{\"value\":null}", Bean.class).stored())).isNull();
    }

    @Test
    void assignsPolymorphicNullWithNullsSkip() {
        assertThat(compareWithDatabind(b -> b.addMixIn(Bean.class, CompatFixtures.TypedNumbers.class),
                m -> m.readValue("{\"value\":{\"kind\":\"unknown\"}}", Bean.class).stored()))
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
                m -> m.readValue("{\"extraKey\":\"x\"}", Bean.class).extra)).isEqualTo("extraKey=x");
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

    private static List<String> members(List<String> calls) {
        return calls.stream().map(call -> call.substring(0, call.lastIndexOf('='))).toList();
    }

    private static String testName() {
        return StackWalker.getInstance().walk(frames -> frames
                .filter(frame -> frame.getClassName().equals(JacksonStockCompatibilityTest.class.getName()))
                .map(StackWalker.StackFrame::getMethodName)
                .filter(name -> !name.equals("compareWithDatabind") && !name.startsWith("lambda$"))
                .findFirst()).orElse("?");
    }

    private static List<?> readPrimitives(JsonMapper mapper, String json) {
        var bean = mapper.readValue(json, Primitives.class);
        return List.of(bean.count, bean.enabled, bean.ratio);
    }

    private static String writeFields(JsonMapper mapper, Object bean) {
        return mapper.writeValueAsString(bean);
    }
}
