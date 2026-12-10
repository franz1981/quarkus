package io.quarkus.resteasy.reactive.jackson.runtime.serialisers;

import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.PropertyName;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.ser.BeanPropertyWriter;
import tools.jackson.databind.ser.impl.PropertySerializerMap;
import tools.jackson.databind.ser.jdk.BooleanSerializer;
import tools.jackson.databind.ser.jdk.NumberSerializers;
import tools.jackson.databind.ser.jdk.StringSerializer;
import tools.jackson.databind.ser.std.ToStringSerializer;

/**
 * {@link BeanPropertyWriter}s that read the property through a {@link GeneratedPropertyAccessor} instead of
 * reflection and write scalars straight to the generator when the property uses Jackson's default serializer, no
 * inclusion filtering and no type serializer; every other case follows {@code BeanPropertyWriter#serializeAsProperty}
 * exactly, with the value coming from the accessor.
 */
public final class GeneratedPropertyWriters {

    private GeneratedPropertyWriters() {
    }

    public static BeanPropertyWriter create(BeanPropertyWriter base, GeneratedPropertyAccessor accessor, int index,
            int kind) {
        return switch (kind) {
            case GeneratedPropertyAccessor.KIND_STRING, GeneratedPropertyAccessor.KIND_BYTE,
                    GeneratedPropertyAccessor.KIND_SHORT, GeneratedPropertyAccessor.KIND_CHAR,
                    GeneratedPropertyAccessor.KIND_INT, GeneratedPropertyAccessor.KIND_LONG,
                    GeneratedPropertyAccessor.KIND_BOOLEAN, GeneratedPropertyAccessor.KIND_FLOAT,
                    GeneratedPropertyAccessor.KIND_DOUBLE, GeneratedPropertyAccessor.KIND_OBJECT ->
                new KindWriter(base, accessor, index, kind);
            default -> base;
        };
    }

    abstract static class GeneratedPropertyWriter extends BeanPropertyWriter {
        protected final Class<?> beanClass;
        protected final SharedPropertyGetters getters;
        protected final int beanIndex;
        protected final int index;

        GeneratedPropertyWriter(BeanPropertyWriter base, GeneratedPropertyAccessor accessor, int index) {
            super(base);
            this.beanClass = accessor.beanClass();
            this.getters = accessor.getters();
            this.beanIndex = accessor.beanIndex;
            this.index = index;
        }

        GeneratedPropertyWriter(GeneratedPropertyWriter base, PropertyName name) {
            super(base, name);
            this.beanClass = base.beanClass;
            this.getters = base.getters;
            this.beanIndex = base.beanIndex;
            this.index = base.index;
        }

        /** {@code BeanPropertyWriter#serializeAsProperty} from the point where the value has been read. */
        protected final void writeValue(Object bean, Object value, JsonGenerator gen, SerializationContext prov)
                throws Exception {
            if (value == null) {
                if ((_suppressableValue != null) && prov.includeFilterSuppressNulls(_suppressableValue)) {
                    return;
                }
                if (_nullSerializer != null) {
                    gen.writeName(_name);
                    _nullSerializer.serialize(null, gen, prov);
                }
                return;
            }
            writeNonNullValue(bean, value, gen, prov, false);
        }

        /** {@code BeanPropertyWriter#serializeAsElement} from the point where the value has been read. */
        protected final void writeElement(Object bean, Object value, JsonGenerator gen, SerializationContext prov)
                throws Exception {
            if (value == null) {
                if (_nullSerializer != null) {
                    _nullSerializer.serialize(null, gen, prov);
                } else {
                    // an element cannot be suppressed: the array position has to be filled
                    gen.writeNull();
                }
                return;
            }
            writeNonNullValue(bean, value, gen, prov, true);
        }

        private void writeNonNullValue(Object bean, Object value, JsonGenerator gen, SerializationContext prov,
                boolean asElement) throws Exception {
            ValueSerializer<Object> ser = _serializer;
            if (ser == null) {
                Class<?> cls = value.getClass();
                PropertySerializerMap m = _dynamicSerializers;
                ser = m.serializerFor(cls);
                if (ser == null) {
                    ser = _findAndAddDynamic(m, cls, prov);
                }
            }
            if (_suppressableValue != null && (MARKER_FOR_EMPTY == _suppressableValue
                    ? ser.isEmpty(prov, value)
                    : _suppressableValue.equals(value))) {
                if (asElement) {
                    serializeAsOmittedElement(bean, gen, prov);
                }
                return;
            }
            if (value == bean && _handleSelfReference(bean, gen, prov, ser)) {
                return;
            }
            if (!asElement) {
                gen.writeName(_name);
            }
            if (_typeSerializer == null) {
                ser.serialize(value, gen, prov);
            } else {
                ser.serializeWithType(value, gen, prov, _typeSerializer);
            }
        }

        protected final boolean plain(Class<?> defaultSerializer) {
            // An unresolved writer must still look up the runtime serializer for the value.
            return _suppressableValue == null && _typeSerializer == null
                    && _serializer != null && _serializer.getClass() == defaultSerializer;
        }
    }

    // Jackson sees the same writer type at its call site for every generated property.
    static final class KindWriter extends GeneratedPropertyWriter {
        private final int kind;

        KindWriter(BeanPropertyWriter base, GeneratedPropertyAccessor accessor, int index, int kind) {
            super(base, accessor, index);
            this.kind = kind;
        }

        private KindWriter(KindWriter base, PropertyName name) {
            super(base, name);
            this.kind = base.kind;
        }

        @Override
        protected BeanPropertyWriter _new(PropertyName name) {
            return new KindWriter(this, name);
        }

        @Override
        public void serializeAsProperty(Object bean, JsonGenerator gen, SerializationContext prov) throws Exception {
            try {
                switch (kind) {
                    case GeneratedPropertyAccessor.KIND_STRING -> writeStringProperty(bean, gen, prov);
                    case GeneratedPropertyAccessor.KIND_BYTE -> writeByteProperty(bean, gen, prov);
                    case GeneratedPropertyAccessor.KIND_SHORT -> writeShortProperty(bean, gen, prov);
                    case GeneratedPropertyAccessor.KIND_CHAR -> writeCharProperty(bean, gen, prov);
                    case GeneratedPropertyAccessor.KIND_INT -> writeIntProperty(bean, gen, prov);
                    case GeneratedPropertyAccessor.KIND_LONG -> writeLongProperty(bean, gen, prov);
                    case GeneratedPropertyAccessor.KIND_BOOLEAN -> writeBooleanProperty(bean, gen, prov);
                    case GeneratedPropertyAccessor.KIND_FLOAT -> writeFloatProperty(bean, gen, prov);
                    case GeneratedPropertyAccessor.KIND_DOUBLE -> writeDoubleProperty(bean, gen, prov);
                    case GeneratedPropertyAccessor.KIND_OBJECT -> writeObjectProperty(bean, gen, prov);
                    default -> throw new IllegalStateException("Unknown property kind " + kind);
                }
            } catch (ClassCastException e) {
                // The generated receiver cast precedes the getter. A failure inside a valid getter must propagate.
                if (beanClass.isInstance(bean)) {
                    throw e;
                }
                super.serializeAsProperty(bean, gen, prov);
            }
        }

        private void writeStringProperty(Object bean, JsonGenerator gen, SerializationContext prov) throws Exception {
            String value = getters.stringGetter(bean, beanIndex, index);
            if (value == null || !plain(StringSerializer.class)) {
                writeValue(bean, value, gen, prov);
                return;
            }
            gen.writeName(_name);
            gen.writeString(value);
        }

        private void writeByteProperty(Object bean, JsonGenerator gen, SerializationContext prov) throws Exception {
            byte value = getters.byteGetter(bean, beanIndex, index);
            if (!plain(NumberSerializers.IntLikeSerializer.class)) {
                writeValue(bean, value, gen, prov);
                return;
            }
            gen.writeName(_name);
            gen.writeNumber((int) value);
        }

        private void writeShortProperty(Object bean, JsonGenerator gen, SerializationContext prov) throws Exception {
            short value = getters.shortGetter(bean, beanIndex, index);
            if (!plain(NumberSerializers.ShortSerializer.class)) {
                writeValue(bean, value, gen, prov);
                return;
            }
            gen.writeName(_name);
            gen.writeNumber(value);
        }

        private void writeCharProperty(Object bean, JsonGenerator gen, SerializationContext prov) throws Exception {
            char value = getters.charGetter(bean, beanIndex, index);
            if (!plain(ToStringSerializer.class)) {
                writeValue(bean, value, gen, prov);
                return;
            }
            gen.writeName(_name);
            gen.writeString(Character.toString(value));
        }

        private void writeIntProperty(Object bean, JsonGenerator gen, SerializationContext prov) throws Exception {
            int value = getters.intGetter(bean, beanIndex, index);
            if (!plain(NumberSerializers.IntegerSerializer.class)) {
                writeValue(bean, value, gen, prov);
                return;
            }
            gen.writeName(_name);
            gen.writeNumber(value);
        }

        private void writeLongProperty(Object bean, JsonGenerator gen, SerializationContext prov) throws Exception {
            long value = getters.longGetter(bean, beanIndex, index);
            if (!plain(NumberSerializers.LongSerializer.class)) {
                writeValue(bean, value, gen, prov);
                return;
            }
            gen.writeName(_name);
            gen.writeNumber(value);
        }

        private void writeBooleanProperty(Object bean, JsonGenerator gen, SerializationContext prov) throws Exception {
            boolean value = getters.booleanGetter(bean, beanIndex, index);
            if (!plain(BooleanSerializer.class)) {
                writeValue(bean, value, gen, prov);
                return;
            }
            gen.writeName(_name);
            gen.writeBoolean(value);
        }

        private void writeFloatProperty(Object bean, JsonGenerator gen, SerializationContext prov) throws Exception {
            float value = getters.floatGetter(bean, beanIndex, index);
            if (!plain(NumberSerializers.FloatSerializer.class)) {
                writeValue(bean, value, gen, prov);
                return;
            }
            gen.writeName(_name);
            gen.writeNumber(value);
        }

        private void writeDoubleProperty(Object bean, JsonGenerator gen, SerializationContext prov) throws Exception {
            double value = getters.doubleGetter(bean, beanIndex, index);
            if (!plain(NumberSerializers.DoubleSerializer.class)) {
                writeValue(bean, value, gen, prov);
                return;
            }
            gen.writeName(_name);
            gen.writeNumber(value);
        }

        private void writeObjectProperty(Object bean, JsonGenerator gen, SerializationContext prov) throws Exception {
            writeValue(bean, getters.objectGetter(bean, beanIndex, index), gen, prov);
        }

        @Override
        public void serializeAsElement(Object bean, JsonGenerator gen, SerializationContext prov) throws Exception {
            try {
                switch (kind) {
                    case GeneratedPropertyAccessor.KIND_STRING -> writeStringElement(bean, gen, prov);
                    case GeneratedPropertyAccessor.KIND_BYTE -> writeByteElement(bean, gen, prov);
                    case GeneratedPropertyAccessor.KIND_SHORT -> writeShortElement(bean, gen, prov);
                    case GeneratedPropertyAccessor.KIND_CHAR -> writeCharElement(bean, gen, prov);
                    case GeneratedPropertyAccessor.KIND_INT -> writeIntElement(bean, gen, prov);
                    case GeneratedPropertyAccessor.KIND_LONG -> writeLongElement(bean, gen, prov);
                    case GeneratedPropertyAccessor.KIND_BOOLEAN -> writeBooleanElement(bean, gen, prov);
                    case GeneratedPropertyAccessor.KIND_FLOAT -> writeFloatElement(bean, gen, prov);
                    case GeneratedPropertyAccessor.KIND_DOUBLE -> writeDoubleElement(bean, gen, prov);
                    case GeneratedPropertyAccessor.KIND_OBJECT -> writeObjectElement(bean, gen, prov);
                    default -> throw new IllegalStateException("Unknown property kind " + kind);
                }
            } catch (ClassCastException e) {
                if (beanClass.isInstance(bean)) {
                    throw e;
                }
                super.serializeAsElement(bean, gen, prov);
            }
        }

        private void writeStringElement(Object bean, JsonGenerator gen, SerializationContext prov) throws Exception {
            String value = getters.stringGetter(bean, beanIndex, index);
            if (value == null || !plain(StringSerializer.class)) {
                writeElement(bean, value, gen, prov);
                return;
            }
            gen.writeString(value);
        }

        private void writeByteElement(Object bean, JsonGenerator gen, SerializationContext prov) throws Exception {
            byte value = getters.byteGetter(bean, beanIndex, index);
            if (!plain(NumberSerializers.IntLikeSerializer.class)) {
                writeElement(bean, value, gen, prov);
                return;
            }
            gen.writeNumber((int) value);
        }

        private void writeShortElement(Object bean, JsonGenerator gen, SerializationContext prov) throws Exception {
            short value = getters.shortGetter(bean, beanIndex, index);
            if (!plain(NumberSerializers.ShortSerializer.class)) {
                writeElement(bean, value, gen, prov);
                return;
            }
            gen.writeNumber(value);
        }

        private void writeCharElement(Object bean, JsonGenerator gen, SerializationContext prov) throws Exception {
            char value = getters.charGetter(bean, beanIndex, index);
            if (!plain(ToStringSerializer.class)) {
                writeElement(bean, value, gen, prov);
                return;
            }
            gen.writeString(Character.toString(value));
        }

        private void writeIntElement(Object bean, JsonGenerator gen, SerializationContext prov) throws Exception {
            int value = getters.intGetter(bean, beanIndex, index);
            if (!plain(NumberSerializers.IntegerSerializer.class)) {
                writeElement(bean, value, gen, prov);
                return;
            }
            gen.writeNumber(value);
        }

        private void writeLongElement(Object bean, JsonGenerator gen, SerializationContext prov) throws Exception {
            long value = getters.longGetter(bean, beanIndex, index);
            if (!plain(NumberSerializers.LongSerializer.class)) {
                writeElement(bean, value, gen, prov);
                return;
            }
            gen.writeNumber(value);
        }

        private void writeBooleanElement(Object bean, JsonGenerator gen, SerializationContext prov) throws Exception {
            boolean value = getters.booleanGetter(bean, beanIndex, index);
            if (!plain(BooleanSerializer.class)) {
                writeElement(bean, value, gen, prov);
                return;
            }
            gen.writeBoolean(value);
        }

        private void writeFloatElement(Object bean, JsonGenerator gen, SerializationContext prov) throws Exception {
            float value = getters.floatGetter(bean, beanIndex, index);
            if (!plain(NumberSerializers.FloatSerializer.class)) {
                writeElement(bean, value, gen, prov);
                return;
            }
            gen.writeNumber(value);
        }

        private void writeDoubleElement(Object bean, JsonGenerator gen, SerializationContext prov) throws Exception {
            double value = getters.doubleGetter(bean, beanIndex, index);
            if (!plain(NumberSerializers.DoubleSerializer.class)) {
                writeElement(bean, value, gen, prov);
                return;
            }
            gen.writeNumber(value);
        }

        private void writeObjectElement(Object bean, JsonGenerator gen, SerializationContext prov) throws Exception {
            writeElement(bean, getters.objectGetter(bean, beanIndex, index), gen, prov);
        }
    }
}
