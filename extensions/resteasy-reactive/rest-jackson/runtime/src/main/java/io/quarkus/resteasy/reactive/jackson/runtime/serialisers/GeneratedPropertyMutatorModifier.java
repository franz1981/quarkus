package io.quarkus.resteasy.reactive.jackson.runtime.serialisers;

import java.lang.reflect.Executable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import tools.jackson.databind.BeanDescription;
import tools.jackson.databind.DeserializationConfig;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.BeanDeserializerBuilder;
import tools.jackson.databind.deser.SettableBeanProperty;
import tools.jackson.databind.deser.ValueDeserializerModifier;
import tools.jackson.databind.deser.impl.MethodProperty;
import tools.jackson.databind.deser.std.StdValueInstantiator;
import tools.jackson.databind.introspect.AnnotatedConstructor;
import tools.jackson.databind.introspect.AnnotatedMember;
import tools.jackson.databind.introspect.AnnotatedMethod;
import tools.jackson.databind.introspect.AnnotatedWithParams;

/**
 * Replaces the reflective {@link SettableBeanProperty}s of the beans that have a generated
 * {@link GeneratedPropertyAccessor} with {@link GeneratedSettableProperties}, so that the property write goes through
 * the accessor instead of {@code Method#invoke}. Jackson keeps building and driving the bean deserializer itself, and
 * properties the generator did not cover keep Jackson's own implementation.
 */
public class GeneratedPropertyMutatorModifier extends ValueDeserializerModifier {

    private final Map<Class<?>, GeneratedPropertyAccessor> accessors;

    public GeneratedPropertyMutatorModifier(Map<Class<?>, GeneratedPropertyAccessor> accessors) {
        this.accessors = accessors;
    }

    @Override
    public BeanDeserializerBuilder updateBuilder(DeserializationConfig config, BeanDescription.Supplier beanDesc,
            BeanDeserializerBuilder builder) {
        GeneratedPropertyAccessor accessor = accessors.get(beanDesc.getBeanClass());
        if (accessor == null) {
            return builder;
        }
        installCreator(builder, accessor);
        // Databind recognizes a buffered record setter by its concrete MethodProperty type.
        if (beanDesc.getBeanClass().isRecord()) {
            return builder;
        }
        List<SettableBeanProperty> replacements = new ArrayList<>();
        for (Iterator<SettableBeanProperty> it = builder.getProperties(); it.hasNext();) {
            SettableBeanProperty property = it.next();
            if (property.getClass() != MethodProperty.class) {
                continue;
            }
            AnnotatedMember member = property.getMember();
            if (member == null) {
                continue;
            }
            String key = GeneratedPropertyAccessor.memberKey(member.getMember());
            if (key == null) {
                continue;
            }
            int index = accessor.indexOfSetter(key);
            if (index < 0) {
                continue;
            }
            int kind = accessor.kindOf(index);
            if (!GeneratedPropertyAccessor.kindMatches(kind, property.getType().getRawClass())) {
                continue;
            }
            replacements.add(GeneratedSettableProperties.create(property, accessor, index, kind));
        }
        for (SettableBeanProperty replacement : replacements) {
            builder.addOrReplaceProperty(replacement, true);
        }
        return builder;
    }

    private static void installCreator(BeanDeserializerBuilder builder, GeneratedPropertyAccessor accessor) {
        var instantiator = builder.getValueInstantiator();
        if (instantiator.getClass() != StdValueInstantiator.class || instantiator.canCreateUsingDelegate()
                || instantiator.canCreateUsingArrayDelegate()) {
            return;
        }
        boolean properties = instantiator.canCreateFromObjectWith();
        var creator = properties ? instantiator.getWithArgsCreator() : instantiator.getDefaultCreator();
        if (!(creator instanceof AnnotatedConstructor || creator instanceof AnnotatedMethod)
                || creator.getDeclaringClass() != accessor.beanClass() || (creator.getParameterCount() > 0) != properties) {
            return;
        }
        // The shared switch lives outside the bean's package. Keep module-restricted creators with Jackson.
        var executable = (Executable) creator.getMember();
        if (executable.isVarArgs() || !exported(accessor.beanClass())) {
            return;
        }
        if (properties) {
            for (Class<?> type : executable.getParameterTypes()) {
                while (type.isArray()) {
                    type = type.getComponentType();
                }
                if (!type.isPrimitive() && !exported(type)) {
                    return;
                }
            }
        }
        var original = (StdValueInstantiator) instantiator;
        var bound = accessor.bindCreator(GeneratedPropertyAccessor.memberKey(creator.getMember()), original);
        if (bound != original) {
            builder.setValueInstantiator(bound);
        }
    }

    private static boolean exported(Class<?> type) {
        return !type.getModule().isNamed() || type.getModule().isExported(type.getPackageName());
    }

    /** Base for the single generated instantiator class shared by the application's eligible creators. */
    public abstract static class BeanCreator extends StdValueInstantiator {
        protected final int index;
        private final AnnotatedWithParams boundCreator;
        private final int parameterCount;

        protected BeanCreator(StdValueInstantiator original, int index) {
            super(original);
            this.index = index;
            this.boundCreator = canCreateFromObjectWith() ? getWithArgsCreator() : getDefaultCreator();
            this.parameterCount = canCreateFromObjectWith() ? boundCreator.getParameterCount() : 0;
        }

        @Override
        public final Object createUsingDefault(DeserializationContext ctxt) {
            // A later modifier can reconfigure the same instantiator after we bind its slot.
            if (getDefaultCreator() != boundCreator) {
                return super.createUsingDefault(ctxt);
            }
            try {
                return create(null, boundCreator);
            } catch (Exception failure) {
                return ctxt.handleInstantiationProblem(_valueClass, null, rewrapCtorProblem(ctxt, failure));
            }
        }

        @Override
        public final Object createFromObjectWith(DeserializationContext ctxt, Object[] args) {
            if (getWithArgsCreator() != boundCreator || args == null || args.length != parameterCount) {
                return super.createFromObjectWith(ctxt, args);
            }
            try {
                return create(args, boundCreator);
            } catch (Exception failure) {
                return ctxt.handleInstantiationProblem(_valueClass, args, rewrapCtorProblem(ctxt, failure));
            }
        }

        protected abstract Object create(Object[] args, AnnotatedWithParams fallback) throws Exception;
    }
}
