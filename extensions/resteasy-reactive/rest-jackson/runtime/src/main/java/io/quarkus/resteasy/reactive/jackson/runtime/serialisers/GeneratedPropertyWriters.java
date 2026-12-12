package io.quarkus.resteasy.reactive.jackson.runtime.serialisers;

import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.PropertyName;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.jsontype.TypeSerializer;
import tools.jackson.databind.ser.BeanPropertyWriter;
import tools.jackson.databind.ser.jdk.BooleanSerializer;
import tools.jackson.databind.ser.jdk.NumberSerializers;
import tools.jackson.databind.ser.jdk.StringSerializer;
import tools.jackson.databind.ser.std.NullSerializer;
import tools.jackson.databind.ser.std.ToStringSerializer;

/**
 * Writes default scalars directly to the generator. For other values Jackson handles the output,
 * using a generated getter for reference properties.
 */
public final class GeneratedPropertyWriters {

    private GeneratedPropertyWriters() {
    }

    public static BeanPropertyWriter create(BeanPropertyWriter base, GeneratedPropertyAccessor accessor, int index,
            int kind) {
        return switch (kind) {
            case GeneratedPropertyAccessor.KIND_OBJECT, GeneratedPropertyAccessor.KIND_STRING,
                    GeneratedPropertyAccessor.KIND_BYTE,
                    GeneratedPropertyAccessor.KIND_SHORT, GeneratedPropertyAccessor.KIND_CHAR,
                    GeneratedPropertyAccessor.KIND_INT, GeneratedPropertyAccessor.KIND_LONG,
                    GeneratedPropertyAccessor.KIND_BOOLEAN, GeneratedPropertyAccessor.KIND_FLOAT,
                    GeneratedPropertyAccessor.KIND_DOUBLE ->
                new KindWriter(base, accessor, index, kind);
            default -> base;
        };
    }

    // Jackson sees the same writer type at its call site for every generated property.
    static final class KindWriter extends BeanPropertyWriter {
        private final Class<?> beanClass;
        private final SharedPropertyGetters getters;
        private final int beanIndex;
        private final int index;

        private final int kind;
        private boolean direct;

        KindWriter(BeanPropertyWriter base, GeneratedPropertyAccessor accessor, int index, int kind) {
            super(base);
            beanClass = accessor.beanClass();
            getters = accessor.getters();
            beanIndex = accessor.beanIndex;
            this.index = index;
            this.kind = kind;
            direct = canWriteDirectly();
        }

        KindWriter(KindWriter base, PropertyName name) {
            super(base, name);
            beanClass = base.beanClass;
            getters = base.getters;
            beanIndex = base.beanIndex;
            index = base.index;
            kind = base.kind;
            direct = base.direct;
        }

        @Override
        protected BeanPropertyWriter _new(PropertyName name) {
            return new KindWriter(this, name);
        }

        // Jackson resolves serializers after changeProperties and may assign them through a view wrapper.
        @Override
        public void assignSerializer(ValueSerializer<Object> serializer) {
            super.assignSerializer(serializer);
            direct = canWriteDirectly();
        }

        @Override
        public void assignNullSerializer(ValueSerializer<Object> serializer) {
            super.assignNullSerializer(serializer);
            direct = canWriteDirectly();
        }

        @Override
        public void assignTypeSerializer(TypeSerializer serializer) {
            super.assignTypeSerializer(serializer);
            direct = canWriteDirectly();
        }

        @Override
        protected Object _getValue(Object bean) throws Exception {
            if (kind == GeneratedPropertyAccessor.KIND_OBJECT && beanClass.isInstance(bean)) {
                return getters.objectGetter(bean, beanIndex, index);
            }
            if (kind == GeneratedPropertyAccessor.KIND_STRING && beanClass.isInstance(bean)) {
                return getters.stringGetter(bean, beanIndex, index);
            }
            return super._getValue(bean);
        }

        private boolean canWriteDirectly() {
            // An unresolved writer must still look up the runtime serializer for the value.
            if (_serializer == null || _typeSerializer != null || _suppressableValue != null) {
                return false;
            }
            Class<?> ser = _serializer.getClass();
            return switch (kind) {
                case GeneratedPropertyAccessor.KIND_STRING -> ser == StringSerializer.class && !_suppressNulls
                        && _nullSerializer != null && _nullSerializer.getClass() == NullSerializer.class;
                case GeneratedPropertyAccessor.KIND_BYTE -> ser == NumberSerializers.IntLikeSerializer.class;
                case GeneratedPropertyAccessor.KIND_SHORT -> ser == NumberSerializers.ShortSerializer.class;
                case GeneratedPropertyAccessor.KIND_CHAR -> ser == ToStringSerializer.class;
                case GeneratedPropertyAccessor.KIND_INT -> ser == NumberSerializers.IntegerSerializer.class;
                case GeneratedPropertyAccessor.KIND_LONG -> ser == NumberSerializers.LongSerializer.class;
                case GeneratedPropertyAccessor.KIND_BOOLEAN -> ser == BooleanSerializer.class;
                case GeneratedPropertyAccessor.KIND_FLOAT -> ser == NumberSerializers.FloatSerializer.class;
                case GeneratedPropertyAccessor.KIND_DOUBLE -> ser == NumberSerializers.DoubleSerializer.class;
                default -> false;
            };
        }

        @Override
        public void serializeAsProperty(Object bean, JsonGenerator gen, SerializationContext ctxt) throws Exception {
            if (direct && beanClass.isInstance(bean)) {
                writeScalar(bean, gen, true);
            } else {
                super.serializeAsProperty(bean, gen, ctxt);
            }
        }

        @Override
        public void serializeAsElement(Object bean, JsonGenerator gen, SerializationContext ctxt) throws Exception {
            if (direct && beanClass.isInstance(bean)) {
                writeScalar(bean, gen, false);
            } else {
                super.serializeAsElement(bean, gen, ctxt);
            }
        }

        private void writeScalar(Object bean, JsonGenerator gen, boolean named) {
            switch (kind) {
                case GeneratedPropertyAccessor.KIND_STRING -> {
                    String value = getters.stringGetter(bean, beanIndex, index);
                    if (named) {
                        gen.writeName(_name);
                    }
                    if (value == null) {
                        gen.writeNull();
                    } else {
                        gen.writeString(value);
                    }
                }
                case GeneratedPropertyAccessor.KIND_BYTE -> {
                    byte value = getters.byteGetter(bean, beanIndex, index);
                    if (named) {
                        gen.writeName(_name);
                    }
                    gen.writeNumber((int) value);
                }
                case GeneratedPropertyAccessor.KIND_SHORT -> {
                    short value = getters.shortGetter(bean, beanIndex, index);
                    if (named) {
                        gen.writeName(_name);
                    }
                    gen.writeNumber(value);
                }
                case GeneratedPropertyAccessor.KIND_CHAR -> {
                    char value = getters.charGetter(bean, beanIndex, index);
                    if (named) {
                        gen.writeName(_name);
                    }
                    gen.writeString(Character.toString(value));
                }
                case GeneratedPropertyAccessor.KIND_INT -> {
                    int value = getters.intGetter(bean, beanIndex, index);
                    if (named) {
                        gen.writeName(_name);
                    }
                    gen.writeNumber(value);
                }
                case GeneratedPropertyAccessor.KIND_LONG -> {
                    long value = getters.longGetter(bean, beanIndex, index);
                    if (named) {
                        gen.writeName(_name);
                    }
                    gen.writeNumber(value);
                }
                case GeneratedPropertyAccessor.KIND_BOOLEAN -> {
                    boolean value = getters.booleanGetter(bean, beanIndex, index);
                    if (named) {
                        gen.writeName(_name);
                    }
                    gen.writeBoolean(value);
                }
                case GeneratedPropertyAccessor.KIND_FLOAT -> {
                    float value = getters.floatGetter(bean, beanIndex, index);
                    if (named) {
                        gen.writeName(_name);
                    }
                    gen.writeNumber(value);
                }
                case GeneratedPropertyAccessor.KIND_DOUBLE -> {
                    double value = getters.doubleGetter(bean, beanIndex, index);
                    if (named) {
                        gen.writeName(_name);
                    }
                    gen.writeNumber(value);
                }
                default -> throw new IllegalStateException("Unknown property kind " + kind);
            }
        }
    }
}
