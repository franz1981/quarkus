package io.quarkus.resteasy.reactive.jackson.runtime.serialisers;

import java.util.List;
import java.util.Map;

import tools.jackson.databind.BeanDescription;
import tools.jackson.databind.SerializationConfig;
import tools.jackson.databind.introspect.AnnotatedMember;
import tools.jackson.databind.ser.BeanPropertyWriter;
import tools.jackson.databind.ser.ValueSerializerModifier;

/**
 * Replaces the {@link BeanPropertyWriter}s of the beans that have a generated {@link GeneratedPropertyAccessor} with
 * {@link GeneratedPropertyWriters}; properties the generator did not cover keep Jackson's own writer.
 */
public class GeneratedPropertyWriterModifier extends ValueSerializerModifier {

    private final Map<Class<?>, GeneratedPropertyAccessor> accessors;

    public GeneratedPropertyWriterModifier(Map<Class<?>, GeneratedPropertyAccessor> accessors) {
        this.accessors = accessors;
    }

    @Override
    public List<BeanPropertyWriter> changeProperties(SerializationConfig config, BeanDescription.Supplier beanDesc,
            List<BeanPropertyWriter> beanProperties) {
        GeneratedPropertyAccessor accessor = accessors.get(beanDesc.getBeanClass());
        if (accessor == null) {
            return beanProperties;
        }
        for (int i = 0; i < beanProperties.size(); i++) {
            BeanPropertyWriter writer = beanProperties.get(i);
            if (writer.getClass() != BeanPropertyWriter.class) {
                // specialised writers (e.g. UnwrappingBeanPropertyWriter for @JsonUnwrapped) keep their behaviour
                continue;
            }
            AnnotatedMember member = writer.getMember();
            if (member == null) {
                continue;
            }
            String key = GeneratedPropertyAccessor.memberKey(member.getMember());
            if (key == null) {
                continue;
            }
            int index = accessor.indexOf(key);
            if (index < 0) {
                continue;
            }
            int kind = accessor.kindOf(index);
            if (!GeneratedPropertyAccessor.kindMatches(kind, writer.getType().getRawClass())) {
                continue;
            }
            beanProperties.set(i, GeneratedPropertyWriters.create(writer, accessor, index, kind));
        }
        return beanProperties;
    }
}
