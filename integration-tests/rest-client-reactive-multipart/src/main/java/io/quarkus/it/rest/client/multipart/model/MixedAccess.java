package io.quarkus.it.rest.client.multipart.model;

import com.fasterxml.jackson.annotation.JsonSetter;

import io.quarkus.jackson.JacksonMixin;

public class MixedAccess {
    private final String creator = caller();
    private int count;
    private Number value;
    private float fraction;
    private String countSetter;
    private String valueSetter;
    private String reference;

    public void setReference(CharSequence value) {
        reference = value + "/" + caller();
    }

    public CharSequence getReference() {
        return reference + "/" + caller();
    }

    public void setCount(int count) {
        this.count = count;
        countSetter = caller();
    }

    public int getCount() {
        return count;
    }

    public float getFraction() {
        return fraction;
    }

    public void setFraction(float fraction) {
        this.fraction = fraction;
    }

    public Number getValue() {
        return value;
    }

    public void setValue(Number value) {
        this.value = value;
        valueSetter = "Number/" + caller();
    }

    public void setValue(Integer value) {
        this.value = value;
        valueSetter = "Integer/" + caller();
    }

    public String getRoutes() {
        return creator + "," + countSetter + "," + valueSetter + "," + caller();
    }

    private static String caller() {
        return StackWalker.getInstance().walk(frames -> frames.map(StackWalker.StackFrame::getClassName)
                .filter(name -> name.startsWith("io.quarkus.generated.jackson.Shared")
                        || name.startsWith("io.quarkus.generated.jackson.DefaultBeanCreator")
                        || name.startsWith("tools.jackson.databind."))
                .findFirst().map(name -> name.startsWith("tools.jackson.databind.") ? "jackson" : "generated")
                .orElse("unknown"));
    }

    @JacksonMixin(MixedAccess.class)
    public abstract static class SelectInteger {
        @JsonSetter("value")
        public abstract void setValue(Integer value);
    }
}
