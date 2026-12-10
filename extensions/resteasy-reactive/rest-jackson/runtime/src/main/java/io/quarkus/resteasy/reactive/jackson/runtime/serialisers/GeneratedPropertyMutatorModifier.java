package io.quarkus.resteasy.reactive.jackson.runtime.serialisers;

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
        // Databind recognizes a buffered record setter by its concrete MethodProperty type.
        if (accessor == null || beanDesc.getBeanClass().isRecord()) {
            return builder;
        }
        installDefaultCreator(builder, accessor);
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

    private static void installDefaultCreator(BeanDeserializerBuilder builder, GeneratedPropertyAccessor accessor) {
        var instantiator = builder.getValueInstantiator();
        if (instantiator.getClass() != StdValueInstantiator.class || !instantiator.canCreateUsingDefault()
                || instantiator.canCreateFromObjectWith() || instantiator.canCreateUsingDelegate()
                || instantiator.canCreateUsingArrayDelegate()) {
            return;
        }
        var creator = instantiator.getDefaultCreator();
        if (!(creator instanceof AnnotatedConstructor || creator instanceof AnnotatedMethod)
                || creator.getDeclaringClass() != accessor.beanClass() || creator.getParameterCount() != 0) {
            return;
        }
        Class<?> bean = accessor.beanClass();
        // The shared switch lives outside the bean's package. Keep module-restricted creators with Jackson.
        if (bean.getModule().isNamed() && !bean.getModule().isExported(bean.getPackageName())) {
            return;
        }
        var original = (StdValueInstantiator) instantiator;
        var bound = accessor.bindCreator(GeneratedPropertyAccessor.memberKey(creator.getMember()), original);
        if (bound != original) {
            builder.setValueInstantiator(bound);
        }
    }

    /** Base for the single generated instantiator class shared by the application's eligible creators. */
    public abstract static class DefaultCreator extends StdValueInstantiator {
        protected final int index;
        private final AnnotatedWithParams boundCreator;

        protected DefaultCreator(StdValueInstantiator original, int index) {
            super(original);
            this.index = index;
            this.boundCreator = getDefaultCreator();
        }

        @Override
        public final Object createUsingDefault(DeserializationContext ctxt) {
            // A later modifier can reconfigure the same instantiator after we bind its slot.
            if (getDefaultCreator() != boundCreator) {
                return super.createUsingDefault(ctxt);
            }
            try {
                return create();
            } catch (Exception failure) {
                return ctxt.handleInstantiationProblem(_valueClass, null, rewrapCtorProblem(ctxt, failure));
            }
        }

        protected abstract Object create() throws Exception;
    }
}
