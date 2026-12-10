package io.quarkus.resteasy.reactive.jackson.runtime.serialisers;

import java.lang.invoke.MethodType;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;

import tools.jackson.databind.deser.std.StdValueInstantiator;

/** Binding for one bean in a group of shared accessors, indexed by its exact Java members. */
public abstract class GeneratedPropertyAccessor {

    public static String bindingClassName(int firstBeanId) {
        return "io.quarkus.generated.jackson.Bindings" + firstBeanId;
    }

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
    private final SharedPropertyGetters getters;
    private final SharedPropertySetters setters;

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

    public final SharedPropertyGetters getters() {
        return getters;
    }

    public final SharedPropertySetters setters() {
        return setters;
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
