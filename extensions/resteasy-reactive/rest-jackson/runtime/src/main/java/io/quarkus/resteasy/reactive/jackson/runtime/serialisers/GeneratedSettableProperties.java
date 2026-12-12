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
import tools.jackson.databind.deser.impl.MethodProperty;
import tools.jackson.databind.deser.impl.NullsConstantProvider;
import tools.jackson.databind.deser.jdk.NumberDeserializers;
import tools.jackson.databind.deser.jdk.StringDeserializer;
import tools.jackson.databind.introspect.AnnotatedMethod;
import tools.jackson.databind.introspect.ObjectIdInfo;

/**
 * Binds generated reference setters to Jackson's {@link MethodProperty}. For strings and primitives a specialized property
 * reads the scalar straight from the parser when Jackson picked its default deserializer and there is no
 * polymorphic type deserializer or active view. Otherwise Jackson handles the entire read and assignment.
 */
public final class GeneratedSettableProperties {

    private GeneratedSettableProperties() {
    }

    public static SettableBeanProperty create(SettableBeanProperty delegate, GeneratedPropertyAccessor accessor,
            int index, int kind) {
        return switch (kind) {
            case GeneratedPropertyAccessor.KIND_STRING -> delegate instanceof MethodProperty property
                    ? new StringProperty(bindReferenceSetter(property, accessor, index, kind), accessor, index)
                    : delegate;
            case GeneratedPropertyAccessor.KIND_OBJECT ->
                delegate instanceof MethodProperty property
                        ? bindReferenceSetter(property, accessor, index, kind)
                        : delegate;
            case GeneratedPropertyAccessor.KIND_BYTE -> new ByteProperty(delegate, accessor, index);
            case GeneratedPropertyAccessor.KIND_SHORT -> new ShortProperty(delegate, accessor, index);
            case GeneratedPropertyAccessor.KIND_CHAR -> new CharProperty(delegate, accessor, index);
            case GeneratedPropertyAccessor.KIND_INT -> new IntProperty(delegate, accessor, index);
            case GeneratedPropertyAccessor.KIND_LONG -> new LongProperty(delegate, accessor, index);
            case GeneratedPropertyAccessor.KIND_BOOLEAN -> new BooleanProperty(delegate, accessor, index);
            case GeneratedPropertyAccessor.KIND_FLOAT -> new FloatProperty(delegate, accessor, index);
            case GeneratedPropertyAccessor.KIND_DOUBLE -> new DoubleProperty(delegate, accessor, index);
            default -> delegate;
        };
    }

    private static MethodProperty bindReferenceSetter(MethodProperty property, GeneratedPropertyAccessor accessor, int index,
            int kind) {
        var member = property.getMember();
        Class<?> parameterType = member instanceof AnnotatedMethod method ? method.getRawParameterType(0) : member.getRawType();
        return property.withValueSetter((bean, value) -> {
            // Generated access casts to the bound bean and the erased member type. Let Jackson handle any
            // mismatch with its original parser, and never retry a setter after it has started executing.
            if (!accessor.beanClass().isInstance(bean) || (value != null && !parameterType.isInstance(value))) {
                return false;
            }
            if (kind == GeneratedPropertyAccessor.KIND_STRING) {
                accessor.setters().stringSetter(bean, accessor.beanIndex, index, (String) value);
            } else {
                accessor.setters().objectSetter(bean, accessor.beanIndex, index, value);
            }
            return true;
        });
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
            this.hasDefaultScalarDeserializer = _valueTypeDeserializer == null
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

        StringProperty(SettableBeanProperty delegate, GeneratedPropertyAccessor accessor, int index) {
            super(delegate, accessor, index, StringDeserializer.class);
        }

        @Override
        protected GeneratedSettableProperty withDelegate(SettableBeanProperty delegate) {
            return new StringProperty(delegate, accessor, index);
        }

        @Override
        public void deserializeAndSet(JsonParser p, DeserializationContext ctxt, Object bean) {
            if (!canReadScalarDirectly(ctxt) || !p.hasToken(JsonToken.VALUE_STRING) || bean == null) {
                delegate.deserializeAndSet(p, ctxt, bean);
                return;
            }
            String value = p.getString();
            if (value == null) {
                // A custom parser can return null for VALUE_STRING. Apply the resolved null policy without rereading it.
                if (!skipNulls) {
                    setWithJackson(p, ctxt, bean, _nullProvider.getNullValue(ctxt));
                }
                return;
            }
            try {
                setters.stringSetter(bean, beanIndex, index, value);
            } catch (Throwable failure) {
                handleSetterFailure(p, ctxt, bean, value, failure);
            }
        }

        @Override
        protected void setValue(JsonParser parser, DeserializationContext ctxt, Object instance, Object value) {
            delegate.set(ctxt, instance, value);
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
}
