package io.quarkus.resteasy.reactive.jackson.runtime.serialisers;

import java.io.Serializable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.inject.Singleton;

import org.jboss.logging.Logger;

import io.quarkus.jackson.JsonMapperBuilderCustomizer;
import tools.jackson.core.TokenStreamFactory;
import tools.jackson.databind.cfg.DeserializationContexts;
import tools.jackson.databind.cfg.MapperBuilder;
import tools.jackson.databind.cfg.SerializationContexts;
import tools.jackson.databind.cfg.SerializerFactoryConfig;
import tools.jackson.databind.deser.BeanDeserializerFactory;
import tools.jackson.databind.deser.DeserializerCache;
import tools.jackson.databind.deser.DeserializerFactory;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.BeanSerializerFactory;
import tools.jackson.databind.ser.SerializerCache;
import tools.jackson.databind.ser.SerializerFactory;

/**
 * Installs the build-time generated {@link GeneratedPropertyAccessor} into every {@code ObjectMapper}. The extension populates
 * the registry at static init and clears it on shutdown, so a generated accessor never outlives the
 * application it was generated for - which matters in dev mode, where this class is loaded by the base runtime
 * classloader and survives a live reload, while the accessor and the beans do not.
 * <p>
 * Jackson builds its own bean serializers and deserializers, while {@link GeneratedPropertyWriterModifier} and
 * {@link GeneratedPropertyMutatorModifier} replace their reflective property access with calls into the accessor.
 */
@Singleton
public class GeneratedPropertyAccessorRegister implements JsonMapperBuilderCustomizer {

    private static final Logger LOG = Logger.getLogger(GeneratedPropertyAccessorRegister.class);
    private static volatile Map<Class<?>, GeneratedPropertyAccessor> registered = Map.of();

    @Override
    public void customize(JsonMapper.Builder builder) {
        var accessors = registered;
        if (accessors.isEmpty()) {
            return;
        }
        if (builder.serializerFactory() == BeanSerializerFactory.instance) {
            builder.serializerFactory(UnmodifiedSerializerFactory.INITIAL);
        }
        builder.addModule(new AccessorModule(accessors));
    }

    private static final class AccessorModule extends SimpleModule {
        private static final long serialVersionUID = 1L;

        // A Java-serialized mapper must not carry generated classes from the originating application.
        private final transient Map<Class<?>, GeneratedPropertyAccessor> accessors;

        AccessorModule(Map<Class<?>, GeneratedPropertyAccessor> accessors) {
            this.accessors = accessors;
        }

        private Map<Class<?>, GeneratedPropertyAccessor> currentAccessors() {
            return accessors == null ? registered : accessors;
        }

        @Override
        public void setupModule(SetupContext context) {
            super.setupModule(context);
            if (!(context.getOwner() instanceof MapperBuilder<?, ?> builder)) {
                return;
            }
            // forMapper sees the final factory after every module has run, including modules added on rebuild().
            if (builder.serializationContexts().getClass() == SerializationContexts.DefaultImpl.class) {
                builder.serializationContexts(new SerializationContexts.DefaultImpl() {
                    @Override
                    public SerializationContexts forMapper(Object mapper, TokenStreamFactory streams,
                            SerializerFactory factory, SerializerCache cache) {
                        if (factory instanceof UnmodifiedSerializerFactory) {
                            factory = factory.withSerializerModifier(new GeneratedPropertyWriterModifier(currentAccessors()));
                        } else {
                            LOG.debug(
                                    "Using Jackson property writers for a mapper with a serializer modifier or custom factory");
                        }
                        return super.forMapper(mapper, streams, factory, cache);
                    }
                });
            }
            if (builder.deserializationContexts().getClass() == DeserializationContexts.DefaultImpl.class) {
                builder.deserializationContexts(new DeserializationContexts.DefaultImpl() {
                    @Override
                    public DeserializationContexts forMapper(Object mapper, TokenStreamFactory streams,
                            DeserializerFactory factory, DeserializerCache cache) {
                        if (factory.getClass() == BeanDeserializerFactory.class
                                && !((BeanDeserializerFactory) factory).getFactoryConfig().hasDeserializerModifiers()) {
                            factory = factory
                                    .withDeserializerModifier(new GeneratedPropertyMutatorModifier(currentAccessors()));
                        } else {
                            LOG.debug(
                                    "Using Jackson setters and creators for a mapper with a deserializer modifier or custom factory");
                        }
                        return super.forMapper(mapper, streams, factory, cache);
                    }
                });
            }
        }
    }

    // Unlike BeanDeserializerFactory, BeanSerializerFactory does not expose its configuration.
    // Track the standard factory through its immutable copies until a module adds a serializer modifier.
    private static final class UnmodifiedSerializerFactory extends BeanSerializerFactory {
        private static final long serialVersionUID = 1L;

        static final UnmodifiedSerializerFactory INITIAL = new UnmodifiedSerializerFactory(null);

        UnmodifiedSerializerFactory(SerializerFactoryConfig config) {
            super(config);
        }

        // A mapper saves its initial builder state. Jackson's default null-key serializer is not Java-serializable.
        private Object writeReplace() {
            return new SerializedFactory(this == INITIAL ? null : _factoryConfig);
        }

        private record SerializedFactory(SerializerFactoryConfig config) implements Serializable {
            private Object readResolve() {
                return config == null ? INITIAL : new UnmodifiedSerializerFactory(config);
            }
        }

        @Override
        public SerializerFactory withConfig(SerializerFactoryConfig config) {
            return config.hasSerializerModifiers() ? BeanSerializerFactory.instance.withConfig(config)
                    : new UnmodifiedSerializerFactory(config);
        }
    }

    public static void setPropertyAccessors(List<String> accessorNames, List<String> beanNames) {
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        Map<Class<?>, GeneratedPropertyAccessor> accessors = new HashMap<>();
        for (int i = 0; i < beanNames.size(); i++) {
            String beanName = beanNames.get(i);
            Class<?> bean;
            try {
                bean = loader.loadClass(beanName);
            } catch (ClassNotFoundException | NoClassDefFoundError | IncompatibleClassChangeError e) {
                // A discovered DTO can belong to an optional part of a library that Jackson never uses.
                LOG.debugf(e, "Skipping generated Jackson access for unavailable bean %s", beanName);
                continue;
            }

            if (!bean.getModule().isNamed() && bean.getPackage().isSealed()) {
                // Preserve eligibility for sealed dependency packages across dispatch variants.
                continue;
            }

            String accessorName = accessorNames.get(i);
            try {
                Class<? extends GeneratedPropertyAccessor> accessor = loader.loadClass(accessorName)
                        .asSubclass(GeneratedPropertyAccessor.class);
                accessors.put(bean, accessor.getConstructor(Class.class, int.class).newInstance(bean, i));
            } catch (NoClassDefFoundError | IncompatibleClassChangeError e) {
                // Verification of the accessor can also resolve types referenced by its members.
                LOG.debugf(e, "Skipping generated Jackson access for %s because a referenced type is unavailable", beanName);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Could not instantiate generated Jackson accessor " + accessorName, e);
            }
        }
        registered = Map.copyOf(accessors);
    }

    /**
     * Dev mode loads this class from the base runtime classloader, so it outlives the application whose accessor and
     * beans it points at; the recorder clears it on shutdown, as it does for its other static state.
     */
    public static void clear() {
        registered = Map.of();
    }

}
