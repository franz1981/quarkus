package io.quarkus.resteasy.reactive.jackson.runtime.serialisers;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.core.json.ReaderBasedJsonParser;
import tools.jackson.core.json.UTF8DataInputJsonParser;
import tools.jackson.core.json.UTF8StreamJsonParser;
import tools.jackson.core.json.async.NonBlockingByteArrayJsonParser;
import tools.jackson.core.json.async.NonBlockingByteBufferJsonParser;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.SettableBeanProperty;
import tools.jackson.databind.deser.impl.NullsConstantProvider;
import tools.jackson.databind.deser.jdk.NumberDeserializers;
import tools.jackson.databind.deser.jdk.StringDeserializer;
import tools.jackson.databind.introspect.AnnotatedMethod;
import tools.jackson.databind.introspect.ObjectIdInfo;

/**
 * {@link SettableBeanProperty} implementations that write the value through a {@link GeneratedPropertyAccessor}
 * instead of reflection. A scalar is read straight from the parser only when Jackson picked its own default
 * deserializer for the property and there is no polymorphic type deserializer or view. For primitive properties,
 * the original Jackson property handles the entire read and assignment when the direct path does not apply.
 */
public final class GeneratedSettableProperties {

    private GeneratedSettableProperties() {
    }

    public static SettableBeanProperty create(SettableBeanProperty delegate, GeneratedPropertyAccessor accessor,
            int index, int kind) {
        return switch (kind) {
            case GeneratedPropertyAccessor.KIND_STRING -> new StringProperty(delegate, accessor, index);
            case GeneratedPropertyAccessor.KIND_BYTE -> new ByteProperty(delegate, accessor, index);
            case GeneratedPropertyAccessor.KIND_SHORT -> new ShortProperty(delegate, accessor, index);
            case GeneratedPropertyAccessor.KIND_CHAR -> new CharProperty(delegate, accessor, index);
            case GeneratedPropertyAccessor.KIND_INT -> new IntProperty(delegate, accessor, index);
            case GeneratedPropertyAccessor.KIND_LONG -> new LongProperty(delegate, accessor, index);
            case GeneratedPropertyAccessor.KIND_BOOLEAN -> new BooleanProperty(delegate, accessor, index);
            case GeneratedPropertyAccessor.KIND_FLOAT -> new FloatProperty(delegate, accessor, index);
            case GeneratedPropertyAccessor.KIND_DOUBLE -> new DoubleProperty(delegate, accessor, index);
            case GeneratedPropertyAccessor.KIND_OBJECT -> new ObjectProperty(delegate, accessor, index);
            default -> delegate;
        };
    }

    abstract static class GeneratedSettableProperty extends SettableBeanProperty.Delegating {

        protected final GeneratedPropertyAccessor accessor;
        protected final SharedPropertySetters setters;
        protected final int beanIndex;
        protected final int index;

        /** {@code MethodProperty#_skipNulls}: {@code @JsonSetter(nulls = Nulls.SKIP)} leaves the property untouched */
        protected final boolean skipNulls;
        protected final boolean hasDefaultScalarDeserializer;

        GeneratedSettableProperty(SettableBeanProperty delegate, GeneratedPropertyAccessor accessor, int index,
                Class<?> defaultValueDeserializer) {
            super(delegate);
            this.accessor = accessor;
            this.setters = accessor.setters();
            this.beanIndex = accessor.beanIndex;
            this.index = index;
            this.skipNulls = NullsConstantProvider.isSkipper(_nullProvider);
            this.hasDefaultScalarDeserializer = defaultValueDeserializer != null && _valueTypeDeserializer == null
                    && _valueDeserializer != null && _valueDeserializer.getClass() == defaultValueDeserializer;
        }

        // A later modifier can configure this wrapper. Delegating reads these settings from its delegate,
        // and Jackson's property copy constructors read the fields from the wrapper.
        @Override
        public void setViews(Class<?>[] views) {
            super.setViews(views);
            delegate.setViews(views);
        }

        @Override
        public void setManagedReferenceName(String name) {
            super.setManagedReferenceName(name);
            delegate.setManagedReferenceName(name);
        }

        @Override
        public void setObjectIdInfo(ObjectIdInfo info) {
            super.setObjectIdInfo(info);
            delegate.setObjectIdInfo(info);
        }

        @Override
        public void assignIndex(int index) {
            super.assignIndex(index);
            // ObjectIdReferenceProperty copies the field from this wrapper.
            _propertyIndex = index;
        }

        protected final boolean canReadScalarDirectly(DeserializationContext ctxt) {
            // A property can have a view matcher even when the reader has no active view.
            return hasDefaultScalarDeserializer && ctxt.getActiveView() == null;
        }

        /** {@code MethodProperty#deserializeAndSet}, with the value written through the accessor. */
        @Override
        public void deserializeAndSet(JsonParser p, DeserializationContext ctxt, Object bean) {
            Object value;
            if (p.hasToken(JsonToken.VALUE_NULL)) {
                if (skipNulls) {
                    return;
                }
                value = _nullProvider.getNullValue(ctxt);
            } else if (_valueTypeDeserializer == null) {
                value = _valueDeserializer.deserialize(p, ctxt);
                if (value == null) {
                    if (skipNulls) {
                        return;
                    }
                    value = _nullProvider.getNullValue(ctxt);
                }
            } else {
                value = _valueDeserializer.deserializeWithType(p, ctxt, _valueTypeDeserializer);
            }
            // MethodProperty assigns the result of typed deserialization even when it resolves to null.
            setValue(p, ctxt, bean, value);
        }

        @Override
        public Object deserializeSetAndReturn(JsonParser p, DeserializationContext ctxt, Object bean) {
            deserializeAndSet(p, ctxt, bean);
            return bean;
        }

        @Override
        public final void set(DeserializationContext ctxt, Object instance, Object value) {
            if (value != null || !skipNulls) {
                setValue(ctxt.getParser(), ctxt, instance, value);
            }
        }

        protected abstract void setValue(JsonParser parser, DeserializationContext ctxt, Object instance, Object value);

        protected final void handleSetterFailure(JsonParser parser, DeserializationContext ctxt, Object instance, Object value,
                Throwable failure) {
            // The generated method casts the receiver to its bean class before accessing any member.
            // A cast failure inside a valid setter must propagate without calling the setter again.
            if (failure instanceof ClassCastException && !accessor.beanClass().isInstance(instance)) {
                setWithJackson(parser, ctxt, instance, value);
            } else {
                _throwAsJacksonE(parser, failure, value);
            }
        }

        protected final void setWithJackson(JsonParser parser, DeserializationContext ctxt, Object instance,
                Object value) {
            // Let Jackson report the argument mismatch. MethodProperty.set uses the context parser,
            // while deserializeAndSet uses the supplied parser (which can be an unwrapped token buffer).
            try {
                delegate.set(ctxt, instance, value);
            } catch (DatabindException failure) {
                if (parser != ctxt.getParser()) {
                    throw DatabindException.from(parser, failure.getOriginalMessage(), failure.getCause());
                }
                throw failure;
            }
        }

        @Override
        public Object setAndReturn(DeserializationContext ctxt, Object instance, Object value) {
            set(ctxt, instance, value);
            return instance;
        }

    }

    static final class StringProperty extends GeneratedSettableProperty {

        StringProperty(SettableBeanProperty d, GeneratedPropertyAccessor a, int i) {
            super(d, a, i, StringDeserializer.class);
        }

        @Override
        protected GeneratedSettableProperty withDelegate(SettableBeanProperty d) {
            return new StringProperty(d, accessor, index);
        }

        @Override
        public void deserializeAndSet(JsonParser p, DeserializationContext ctxt, Object bean) {
            if (canReadScalarDirectly(ctxt) && p.hasToken(JsonToken.VALUE_STRING)) {
                String value = p.getString();
                if (value != null) {
                    write(p, ctxt, bean, value);
                } else if (!skipNulls) {
                    setValue(p, ctxt, bean, _nullProvider.getNullValue(ctxt));
                }
                return;
            }
            super.deserializeAndSet(p, ctxt, bean);
        }

        @Override
        protected void setValue(JsonParser parser, DeserializationContext ctxt, Object instance, Object value) {
            if (value == null || value instanceof String) {
                write(parser, ctxt, instance, (String) value);
            } else {
                setWithJackson(parser, ctxt, instance, value);
            }
        }

        private void write(JsonParser parser, DeserializationContext ctxt, Object bean, String value) {
            try {
                setters.stringSetter(bean, beanIndex, index, value);
            } catch (Throwable failure) {
                handleSetterFailure(parser, ctxt, bean, value, failure);
            }
        }
    }

    static final class ByteProperty extends GeneratedSettableProperty {

        ByteProperty(SettableBeanProperty d, GeneratedPropertyAccessor a, int i) {
            super(d, a, i, NumberDeserializers.ByteDeserializer.class);
        }

        @Override
        protected GeneratedSettableProperty withDelegate(SettableBeanProperty d) {
            return new ByteProperty(d, accessor, index);
        }

        @Override
        public void deserializeAndSet(JsonParser p, DeserializationContext ctxt, Object bean) {
            if (canReadScalarDirectly(ctxt) && p.isExpectedNumberIntToken()) {
                write(p, ctxt, bean, p.getByteValue());
                return;
            }
            delegate.deserializeAndSet(p, ctxt, bean);
        }

        @Override
        protected void setValue(JsonParser parser, DeserializationContext ctxt, Object instance, Object value) {
            if (value instanceof Byte typed) {
                write(parser, ctxt, instance, typed);
            } else {
                delegate.set(ctxt, instance, value);
            }
        }

        private void write(JsonParser parser, DeserializationContext ctxt, Object bean, byte value) {
            try {
                setters.byteSetter(bean, beanIndex, index, value);
            } catch (Throwable failure) {
                handleSetterFailure(parser, ctxt, bean, value, failure);
            }
        }
    }

    static final class ShortProperty extends GeneratedSettableProperty {

        ShortProperty(SettableBeanProperty d, GeneratedPropertyAccessor a, int i) {
            super(d, a, i, NumberDeserializers.ShortDeserializer.class);
        }

        @Override
        protected GeneratedSettableProperty withDelegate(SettableBeanProperty d) {
            return new ShortProperty(d, accessor, index);
        }

        @Override
        public void deserializeAndSet(JsonParser p, DeserializationContext ctxt, Object bean) {
            if (canReadScalarDirectly(ctxt) && p.isExpectedNumberIntToken()) {
                write(p, ctxt, bean, p.getShortValue());
                return;
            }
            delegate.deserializeAndSet(p, ctxt, bean);
        }

        @Override
        protected void setValue(JsonParser parser, DeserializationContext ctxt, Object instance, Object value) {
            if (value instanceof Short typed) {
                write(parser, ctxt, instance, typed);
            } else {
                delegate.set(ctxt, instance, value);
            }
        }

        private void write(JsonParser parser, DeserializationContext ctxt, Object bean, short value) {
            try {
                setters.shortSetter(bean, beanIndex, index, value);
            } catch (Throwable failure) {
                handleSetterFailure(parser, ctxt, bean, value, failure);
            }
        }
    }

    static final class CharProperty extends GeneratedSettableProperty {

        CharProperty(SettableBeanProperty d, GeneratedPropertyAccessor a, int i) {
            super(d, a, i, NumberDeserializers.CharacterDeserializer.class);
        }

        @Override
        protected GeneratedSettableProperty withDelegate(SettableBeanProperty d) {
            return new CharProperty(d, accessor, index);
        }

        @Override
        public void deserializeAndSet(JsonParser p, DeserializationContext ctxt, Object bean) {
            if (canReadScalarDirectly(ctxt) && p.hasToken(JsonToken.VALUE_STRING)
                    && hasBufferedJsonText(p) && p.getStringLength() == 1) {
                write(p, ctxt, bean, p.getString().charAt(0));
                return;
            }
            delegate.deserializeAndSet(p, ctxt, bean);
        }

        // The built-in JSON parsers can report the decoded length without calling getString().
        // Other parsers and decorators may synthesize the text or return null.
        private static boolean hasBufferedJsonText(JsonParser parser) {
            Class<?> type = parser.getClass();
            return type == ReaderBasedJsonParser.class || type == UTF8StreamJsonParser.class
                    || type == UTF8DataInputJsonParser.class || type == NonBlockingByteArrayJsonParser.class
                    || type == NonBlockingByteBufferJsonParser.class;
        }

        @Override
        protected void setValue(JsonParser parser, DeserializationContext ctxt, Object instance, Object value) {
            if (value instanceof Character typed) {
                write(parser, ctxt, instance, typed);
            } else {
                delegate.set(ctxt, instance, value);
            }
        }

        private void write(JsonParser parser, DeserializationContext ctxt, Object bean, char value) {
            try {
                setters.charSetter(bean, beanIndex, index, value);
            } catch (Throwable failure) {
                handleSetterFailure(parser, ctxt, bean, value, failure);
            }
        }
    }

    static final class IntProperty extends GeneratedSettableProperty {

        IntProperty(SettableBeanProperty d, GeneratedPropertyAccessor a, int i) {
            super(d, a, i, NumberDeserializers.IntegerDeserializer.class);
        }

        @Override
        protected GeneratedSettableProperty withDelegate(SettableBeanProperty d) {
            return new IntProperty(d, accessor, index);
        }

        @Override
        public void deserializeAndSet(JsonParser p, DeserializationContext ctxt, Object bean) {
            if (canReadScalarDirectly(ctxt) && p.isExpectedNumberIntToken()) {
                write(p, ctxt, bean, p.getIntValue());
                return;
            }
            delegate.deserializeAndSet(p, ctxt, bean);
        }

        @Override
        protected void setValue(JsonParser parser, DeserializationContext ctxt, Object instance, Object value) {
            if (value instanceof Integer typed) {
                write(parser, ctxt, instance, typed);
            } else {
                delegate.set(ctxt, instance, value);
            }
        }

        private void write(JsonParser parser, DeserializationContext ctxt, Object bean, int value) {
            try {
                setters.intSetter(bean, beanIndex, index, value);
            } catch (Throwable failure) {
                handleSetterFailure(parser, ctxt, bean, value, failure);
            }
        }
    }

    static final class LongProperty extends GeneratedSettableProperty {

        LongProperty(SettableBeanProperty d, GeneratedPropertyAccessor a, int i) {
            super(d, a, i, NumberDeserializers.LongDeserializer.class);
        }

        @Override
        protected GeneratedSettableProperty withDelegate(SettableBeanProperty d) {
            return new LongProperty(d, accessor, index);
        }

        @Override
        public void deserializeAndSet(JsonParser p, DeserializationContext ctxt, Object bean) {
            if (canReadScalarDirectly(ctxt) && p.isExpectedNumberIntToken()) {
                write(p, ctxt, bean, p.getLongValue());
                return;
            }
            delegate.deserializeAndSet(p, ctxt, bean);
        }

        @Override
        protected void setValue(JsonParser parser, DeserializationContext ctxt, Object instance, Object value) {
            if (value instanceof Long typed) {
                write(parser, ctxt, instance, typed);
            } else {
                delegate.set(ctxt, instance, value);
            }
        }

        private void write(JsonParser parser, DeserializationContext ctxt, Object bean, long value) {
            try {
                setters.longSetter(bean, beanIndex, index, value);
            } catch (Throwable failure) {
                handleSetterFailure(parser, ctxt, bean, value, failure);
            }
        }
    }

    static final class BooleanProperty extends GeneratedSettableProperty {

        BooleanProperty(SettableBeanProperty d, GeneratedPropertyAccessor a, int i) {
            super(d, a, i, NumberDeserializers.BooleanDeserializer.class);
        }

        @Override
        protected GeneratedSettableProperty withDelegate(SettableBeanProperty d) {
            return new BooleanProperty(d, accessor, index);
        }

        @Override
        public void deserializeAndSet(JsonParser p, DeserializationContext ctxt, Object bean) {
            JsonToken t = p.currentToken();
            if (canReadScalarDirectly(ctxt) && (t == JsonToken.VALUE_TRUE || t == JsonToken.VALUE_FALSE)) {
                write(p, ctxt, bean, t == JsonToken.VALUE_TRUE);
                return;
            }
            delegate.deserializeAndSet(p, ctxt, bean);
        }

        @Override
        protected void setValue(JsonParser parser, DeserializationContext ctxt, Object instance, Object value) {
            if (value instanceof Boolean typed) {
                write(parser, ctxt, instance, typed);
            } else {
                delegate.set(ctxt, instance, value);
            }
        }

        private void write(JsonParser parser, DeserializationContext ctxt, Object bean, boolean value) {
            try {
                setters.booleanSetter(bean, beanIndex, index, value);
            } catch (Throwable failure) {
                handleSetterFailure(parser, ctxt, bean, value, failure);
            }
        }
    }

    static final class FloatProperty extends GeneratedSettableProperty {

        FloatProperty(SettableBeanProperty d, GeneratedPropertyAccessor a, int i) {
            super(d, a, i, NumberDeserializers.FloatDeserializer.class);
        }

        @Override
        protected GeneratedSettableProperty withDelegate(SettableBeanProperty d) {
            return new FloatProperty(d, accessor, index);
        }

        @Override
        public void deserializeAndSet(JsonParser p, DeserializationContext ctxt, Object bean) {
            if (canReadScalarDirectly(ctxt) && p.hasToken(JsonToken.VALUE_NUMBER_FLOAT)) {
                write(p, ctxt, bean, p.getFloatValue());
                return;
            }
            delegate.deserializeAndSet(p, ctxt, bean);
        }

        @Override
        protected void setValue(JsonParser parser, DeserializationContext ctxt, Object instance, Object value) {
            if (value instanceof Float typed) {
                write(parser, ctxt, instance, typed);
            } else {
                delegate.set(ctxt, instance, value);
            }
        }

        private void write(JsonParser parser, DeserializationContext ctxt, Object bean, float value) {
            try {
                setters.floatSetter(bean, beanIndex, index, value);
            } catch (Throwable failure) {
                handleSetterFailure(parser, ctxt, bean, value, failure);
            }
        }
    }

    static final class DoubleProperty extends GeneratedSettableProperty {

        DoubleProperty(SettableBeanProperty d, GeneratedPropertyAccessor a, int i) {
            super(d, a, i, NumberDeserializers.DoubleDeserializer.class);
        }

        @Override
        protected GeneratedSettableProperty withDelegate(SettableBeanProperty d) {
            return new DoubleProperty(d, accessor, index);
        }

        @Override
        public void deserializeAndSet(JsonParser p, DeserializationContext ctxt, Object bean) {
            if (canReadScalarDirectly(ctxt) && p.hasToken(JsonToken.VALUE_NUMBER_FLOAT)) {
                write(p, ctxt, bean, p.getDoubleValue());
                return;
            }
            delegate.deserializeAndSet(p, ctxt, bean);
        }

        @Override
        protected void setValue(JsonParser parser, DeserializationContext ctxt, Object instance, Object value) {
            if (value instanceof Double typed) {
                write(parser, ctxt, instance, typed);
            } else {
                delegate.set(ctxt, instance, value);
            }
        }

        private void write(JsonParser parser, DeserializationContext ctxt, Object bean, double value) {
            try {
                setters.doubleSetter(bean, beanIndex, index, value);
            } catch (Throwable failure) {
                handleSetterFailure(parser, ctxt, bean, value, failure);
            }
        }
    }

    static final class ObjectProperty extends GeneratedSettableProperty {

        ObjectProperty(SettableBeanProperty d, GeneratedPropertyAccessor a, int i) {
            super(d, a, i, null);
        }

        @Override
        protected GeneratedSettableProperty withDelegate(SettableBeanProperty d) {
            return new ObjectProperty(d, accessor, index);
        }

        @Override
        protected void setValue(JsonParser parser, DeserializationContext ctxt, Object instance, Object value) {
            try {
                setters.objectSetter(instance, beanIndex, index, value);
            } catch (Throwable failure) {
                if (failure instanceof ClassCastException && value != null) {
                    var member = delegate.getMember();
                    Class<?> targetType = member instanceof AnnotatedMethod method ? method.getRawParameterType(0)
                            : member.getRawType();
                    // The generated cast failed before assignment. Let Jackson report the incompatible argument.
                    if (!targetType.isInstance(value)) {
                        setWithJackson(parser, ctxt, instance, value);
                        return;
                    }
                }
                handleSetterFailure(parser, ctxt, instance, value, failure);
            }
        }
    }
}
