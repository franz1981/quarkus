package io.quarkus.resteasy.reactive.jackson.runtime.serialisers;

import java.lang.invoke.MethodType;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;

import tools.jackson.databind.deser.std.StdValueInstantiator;

/** Binding for one bean in a group of shared accessors, indexed by its exact Java members. */
public abstract class GeneratedPropertyAccessor {

    public static final int KIND_STRING = 1;
    public static final int KIND_INT = 2;
    public static final int KIND_LONG = 3;
    public static final int KIND_BOOLEAN = 4;
    public static final int KIND_DOUBLE = 5;
    public static final int KIND_OBJECT = 6;
    public static final int KIND_FLOAT = 7;
    public static final int KIND_BYTE = 8;
    public static final int KIND_SHORT = 9;
    public static final int KIND_CHAR = 10;

    static boolean kindMatches(int kind, Class<?> rawType) {
        return switch (kind) {
            case KIND_STRING -> rawType == String.class;
            case KIND_BYTE -> rawType == byte.class;
            case KIND_SHORT -> rawType == short.class;
            case KIND_CHAR -> rawType == char.class;
            case KIND_INT -> rawType == int.class;
            case KIND_LONG -> rawType == long.class;
            case KIND_BOOLEAN -> rawType == boolean.class;
            case KIND_FLOAT -> rawType == float.class;
            case KIND_DOUBLE -> rawType == double.class;
            case KIND_OBJECT -> !rawType.isPrimitive();
            default -> false;
        };
    }

    static String memberKey(Member member) {
        if (member instanceof Method method) {
            return memberKey(method.getDeclaringClass().getName(), method.getName(),
                    MethodType.methodType(method.getReturnType(), method.getParameterTypes()).descriptorString());
        }
        if (member instanceof Constructor<?> constructor) {
            return memberKey(constructor.getDeclaringClass().getName(), "<init>",
                    MethodType.methodType(void.class, constructor.getParameterTypes()).descriptorString());
        }
        if (member instanceof Field field) {
            return memberKey(field.getDeclaringClass().getName(), field.getName(), field.getType().descriptorString());
        }
        return null;
    }

    public static String memberKey(String owner, String name, String descriptor) {
        return owner + "#" + name + ":" + descriptor;
    }

    private final Class<?> beanClass;

    protected final int beanIndex;
    final SharedPropertyGetters getters;
    final SharedPropertySetters setters;

    protected GeneratedPropertyAccessor(Class<?> beanClass, int beanIndex, SharedPropertyGetters getters,
            SharedPropertySetters setters) {
        this.setters = setters;
        this.beanIndex = beanIndex;
        this.getters = getters;
        this.beanClass = beanClass;
    }

    public final Class<?> beanClass() {
        return beanClass;
    }

    /** Bind the exact creator selected by Jackson once, while constructing its deserializer. */
    public StdValueInstantiator bindCreator(String memberKey, StdValueInstantiator original) {
        return original;
    }

    /**
     * @return the index of the property read through the given JVM member key, or -1
     */
    public int indexOf(String memberKey) {
        return -1;
    }

    /**
     * @return one of the {@code KIND_*} constants for the property at the given index
     */
    public abstract int kindOf(int index);

    public String stringGetter(Object bean, int index) {
        return getters.stringGetter(bean, beanIndex, index);
    }

    public byte byteGetter(Object bean, int index) {
        return getters.byteGetter(bean, beanIndex, index);
    }

    public short shortGetter(Object bean, int index) {
        return getters.shortGetter(bean, beanIndex, index);
    }

    public char charGetter(Object bean, int index) {
        return getters.charGetter(bean, beanIndex, index);
    }

    public int intGetter(Object bean, int index) {
        return getters.intGetter(bean, beanIndex, index);
    }

    public long longGetter(Object bean, int index) {
        return getters.longGetter(bean, beanIndex, index);
    }

    public boolean booleanGetter(Object bean, int index) {
        return getters.booleanGetter(bean, beanIndex, index);
    }

    public float floatGetter(Object bean, int index) {
        return getters.floatGetter(bean, beanIndex, index);
    }

    public double doubleGetter(Object bean, int index) {
        return getters.doubleGetter(bean, beanIndex, index);
    }

    public Object objectGetter(Object bean, int index) {
        return getters.objectGetter(bean, beanIndex, index);
    }

    public void stringSetter(Object bean, int index, String value) {
        setters.stringSetter(bean, beanIndex, index, value);
    }

    public void byteSetter(Object bean, int index, byte value) {
        setters.byteSetter(bean, beanIndex, index, value);
    }

    public void shortSetter(Object bean, int index, short value) {
        setters.shortSetter(bean, beanIndex, index, value);
    }

    public void charSetter(Object bean, int index, char value) {
        setters.charSetter(bean, beanIndex, index, value);
    }

    public void intSetter(Object bean, int index, int value) {
        setters.intSetter(bean, beanIndex, index, value);
    }

    public void longSetter(Object bean, int index, long value) {
        setters.longSetter(bean, beanIndex, index, value);
    }

    public void booleanSetter(Object bean, int index, boolean value) {
        setters.booleanSetter(bean, beanIndex, index, value);
    }

    public void floatSetter(Object bean, int index, float value) {
        setters.floatSetter(bean, beanIndex, index, value);
    }

    public void doubleSetter(Object bean, int index, double value) {
        setters.doubleSetter(bean, beanIndex, index, value);
    }

    public void objectSetter(Object bean, int index, Object value) {
        setters.objectSetter(bean, beanIndex, index, value);
    }

    /**
     * @return the index of the property written through the given JVM member key,
     *         or -1 when the generator did not cover it
     */
    public int indexOfSetter(String memberKey) {
        return -1;
    }

    protected final IllegalStateException unsupported(int index) {
        return new IllegalStateException("No generated accessor for property " + index + " of " + beanClass.getName());
    }
}
