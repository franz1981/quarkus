package io.quarkus.resteasy.reactive.jackson.deployment.test.accessor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;

import org.apache.commons.lang3.mutable.MutableObject;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIdentityInfo;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.fasterxml.jackson.annotation.JsonValue;
import com.fasterxml.jackson.annotation.Nulls;
import com.fasterxml.jackson.annotation.ObjectIdGenerators;

import io.quarkus.resteasy.reactive.jackson.deployment.test.accessor.other.InheritedSetter;
import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.deser.jdk.StringDeserializer;
import tools.jackson.databind.util.StdConverter;

public class AccessorFixtures {
    private static final ThreadLocal<List<String>> CALLS = ThreadLocal.withInitial(ArrayList::new);

    static List<String> takeCalls() {
        var calls = CALLS.get();
        CALLS.remove();
        return calls;
    }

    public static void hit(String member) {
        String route = StackWalker.getInstance().walk(frames -> frames.map(StackWalker.StackFrame::getClassName)
                .filter(name -> name.startsWith("io.quarkus.generated.jackson.Shared")
                        || name.startsWith("tools.jackson.databind."))
                .findFirst().map(name -> name.startsWith("tools.jackson.databind.") ? "jackson" : "generated")
                .orElse("unknown"));
        CALLS.get().add(member + "=" + route);
    }

    @Path("/accessor-tck")
    public static class Resource {
        @GET
        @Path("/first-page")
        public Page<FirstResult> firstPage() {
            return new Page<>(new FirstResult());
        }

        @GET
        @Path("/second-page")
        public Page<SecondResult> secondPage() {
            return new Page<>(new SecondResult());
        }

        @POST
        @Path("/library")
        public Page<MutableObject<String>> library(Page<MutableObject<String>> value) {
            return value;
        }

        @POST
        @Path("/created")
        public Created created(Created bean) {
            return bean;
        }

        @POST
        @Path("/command")
        public Command command(Command bean) {
            return bean;
        }

        @POST
        public Bean echo(Bean bean) {
            return bean;
        }

        @POST
        @Path("/hidden")
        public Hidden hidden(Hidden bean) {
            return bean;
        }

        @POST
        @Path("/fields")
        public Fields fields(Fields bean) {
            return bean;
        }

        @POST
        @Path("/inherited")
        public Inherited inherited(Inherited bean) {
            return bean;
        }

        @POST
        @Path("/priority")
        public Priority priority(Priority bean) {
            return bean;
        }

        @POST
        @Path("/inherited-setter")
        public Child child(Child bean) {
            return bean;
        }

        @GET
        @Path("/recursive")
        public Recursive recursive() {
            return new Recursive();
        }

        @GET
        @Path("/self-reference")
        public SelfReference selfReference() {
            return new SelfReference();
        }

        @GET
        @Path("/filtered-count")
        public FilteredCount filteredCount() {
            return new FilteredCount();
        }

        @POST
        @Path("/primitives")
        public Primitives primitives(Primitives bean) {
            return bean;
        }

        @POST
        @Path("/setter-only")
        public SetterOnly setterOnly(SetterOnly bean) {
            return bean;
        }

        @POST
        @Path("/annotated")
        public Annotated annotated(Annotated bean) {
            return bean;
        }

        @POST
        @Path("/conflict")
        public Conflict conflict(Conflict bean) {
            return bean;
        }
    }

    public record Page<T>(T result) {
    }

    public static class FirstResult {
        public int getCount() {
            hit("first");
            return 1;
        }
    }

    public static class SecondResult {
        public int getCount() {
            hit("second");
            return 2;
        }
    }

    public static class Child extends InheritedSetter {
    }

    public static final class Recursive {
        @JsonUnwrapped(prefix = "nested.")
        public Recursive next;
        int value;

        @JsonFormat(shape = JsonFormat.Shape.STRING)
        public int getValue() {
            hit("getValue");
            return value;
        }
    }

    public static class UnwrappedBean {
        @JsonUnwrapped(prefix = "nested.")
        public Bean bean;
    }

    public static class SelfReference {
        public SelfReference getSelf() {
            hit("getSelf");
            return this;
        }
    }

    public static class Bean {
        private Number value = 2;
        String extra;

        public Number getValue() {
            hit("getValue");
            return value;
        }

        public void setValue(Number v) {
            hit("setNumber");
            if (v == null) {
                value = null;
                return;
            }
            if (v.intValue() == 13) {
                throw new IllegalArgumentException("rejected value");
            }
            if (v.intValue() == 14) {
                throw new ClassCastException("setter cast failed");
            }
            value = -v.intValue();
        }

        public void setValue(Integer v) {
            hit("setInteger");
            value = v;
        }

        protected String secret() {
            hit("secret");
            return "s";
        }

        protected Map<String, String> labels() {
            hit("anyGetter");
            return Map.of("label", "x");
        }

        protected void accept(String key, String v) {
            hit("anySetter");
            extra = key + "=" + v;
        }

        Number stored() {
            return value;
        }
    }

    static class Hidden {
        public String getName() {
            hit("hiddenGetter");
            return "x";
        }
    }

    // Public variants of Jackson databind's TestMixinSerForFields and SetterConflictTest fixtures.
    public static class Fields {
        public String a = "1";
        protected String b = "2";
    }

    public static class Inherited extends Fields {
    }

    abstract static class IdentifiedField {
        @JsonIdentityInfo(generator = ObjectIdGenerators.IntSequenceGenerator.class, property = "id")
        @JsonDeserialize(using = StringDeserializer.class)
        public String a;
    }

    abstract static class AddB {
        @JsonProperty("banana")
        public String b;
    }

    abstract static class HideA {
        @JsonIgnore
        public String a;
        @JsonProperty
        public String xyz;
    }

    public class Inner {
        public int value;
    }

    public record Command(int id, String filter) {
        public Command {
            hit("command");
        }

        public String getOptions() {
            return null;
        }

        @JsonSetter("options")
        public void setOptions(String value) {
            hit("options");
            throw new IllegalArgumentException("options rejected");
        }
    }

    abstract static class WidenCommandId {
        WidenCommandId(@JsonDeserialize(converter = NarrowSmallIds.class) int id, String filter) {
        }
    }

    public static class NarrowSmallIds extends StdConverter<Integer, Number> {
        @Override
        public Number convert(Integer input) {
            if (input >= Byte.MIN_VALUE && input <= Byte.MAX_VALUE) {
                return input.byteValue();
            }
            return input;
        }
    }

    public static class Amount<T extends Number> {
        public final T value;
        public final String unit;

        @JsonCreator
        public Amount(@JsonProperty("value") T value, @JsonProperty("unit") String unit) {
            hit("amount");
            this.value = value;
            this.unit = unit;
        }
    }

    public static class Created {
        public Inner nested;
        public Amount<Long> amount;
        public final String source;

        public Created() {
            this("constructor");
            hit("constructor");
        }

        private Created(String source) {
            this.source = source;
        }

        public static Created named(@JsonProperty("name") String name, @JsonProperty("id") int id) {
            hit("named");
            if (id < 0) {
                throw new IllegalArgumentException("negative id");
            }
            return new Created(name + id);
        }

        public static Created make() {
            hit("factory");
            return new Created("factory");
        }

        public static Created fail() {
            hit("throwing factory");
            throw new IllegalStateException("creator failed");
        }

        private static Created hidden() {
            hit("private factory");
            return new Created("private factory");
        }
    }

    abstract static class SelectNamedFactory {
        @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
        public static Created named(String name, int id) {
            throw new AssertionError();
        }
    }

    abstract static class SelectFactory {
        @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
        public static Created make() {
            throw new AssertionError();
        }
    }

    abstract static class SelectThrowingFactory {
        @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
        public static Created fail() {
            throw new AssertionError();
        }
    }

    abstract static class SelectPrivateFactory {
        @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
        private static Created hidden() {
            throw new AssertionError();
        }
    }

    public static class Priority {
        public int value;

        public void setValue(int v) {
            hit("int");
            if (v < 0) {
                throw new IllegalArgumentException("negative");
            }
            value = v;
        }

        public void setValue(Priority v) {
            throw new AssertionError("Wrong setter");
        }
    }

    public static class FilteredCount {
        int count;

        @JsonInclude(value = JsonInclude.Include.CUSTOM, valueFilter = SuppressSeven.class)
        public int getCount() {
            hit("getCount");
            return count;
        }
    }

    public static class SuppressSeven {
        @Override
        public boolean equals(Object value) {
            return Integer.valueOf(7).equals(value);
        }

        @Override
        public int hashCode() {
            return Integer.hashCode(7);
        }
    }

    public static class Primitives {
        public long count;
        public boolean enabled;
        public double ratio;
        public byte octet;
        public short small;
        public float fraction;
        public char letter;

        public void setCount(long value) {
            hit("long");
            count = value;
        }

        public void setEnabled(boolean value) {
            hit("boolean");
            enabled = value;
        }

        public void setRatio(double value) {
            hit("double");
            ratio = value;
        }

        public void setOctet(byte value) {
            hit("byte");
            octet = value;
        }

        public void setSmall(short value) {
            hit("short");
            small = value;
        }

        public float getFraction() {
            hit("getFraction");
            return fraction;
        }

        public void setFraction(float value) {
            hit("float");
            fraction = value;
        }

        public void setLetter(char value) {
            hit("char");
            letter = value;
        }
    }

    public static class SetterOnly {
        String stored;

        public void setValue(String v) {
            hit("string");
            stored = v;
        }

        public void setValue(Boolean v) {
            throw new AssertionError("Wrong setter");
        }

        public void setValue(Integer v) {
            throw new AssertionError("Wrong setter");
        }
    }

    public static class Annotated {
        Object stored;

        @JsonSetter
        public void setBloop(Object value) {
            hit("object");
            stored = value;
        }

        public void setBloop(Boolean value) {
            throw new AssertionError("Wrong setter");
        }
    }

    static void binding(String name, boolean generated) {
        CALLS.get().add("writer(" + name + ")=" + (generated ? "generated" : "jackson"));
    }

    public static class Conflict {
        public void setValue(Integer v) {
            hit("integer");
        }

        public void setValue(Boolean v) {
            hit("boolean");
        }

        public void setValue(List<String> v) {
            hit("list");
        }
    }

    abstract static class AsValue {
        @JsonValue
        abstract String secret();
    }

    abstract static class ExtraKeys {
        @JsonAnyGetter
        abstract Map<String, String> labels();
    }

    abstract static class Converted {
        @JsonSerialize(converter = TextConverter.class)
        abstract Number getValue();
    }

    public static class TextConverter extends StdConverter<Number, String> {
        @Override
        public String convert(Number input) {
            return "number-" + input;
        }
    }

    abstract static class Integers {
        @JsonSetter("value")
        abstract void setValue(Integer v);
    }

    abstract static class Numbers {
        @JsonSetter(value = "value", nulls = Nulls.SKIP)
        abstract void setValue(Number v);
    }

    abstract static class TypedNumbers {
        @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "kind", defaultImpl = Void.class)
        @JsonSetter(value = "value", nulls = Nulls.SKIP)
        abstract void setValue(Number v);
    }

    abstract static class WrongNumberDeserializer {
        @JsonSetter("value")
        @JsonDeserialize(using = StringDeserializer.class)
        abstract void setValue(Number v);
    }

    abstract static class NullableNumbers {
        @JsonSetter(value = "value", nulls = Nulls.SET)
        abstract void setValue(Number v);
    }

    abstract static class RenamedInt {
        @JsonProperty("total")
        public int value;

        @JsonSetter("total")
        abstract void setValue(int v);
    }

    abstract static class Renamed {
        @JsonProperty("renamed")
        abstract Number getValue();
    }

    abstract static class Mixed {
        @JsonProperty("secret")
        abstract String secret();
    }

    abstract static class Any extends Numbers {
        @JsonAnySetter
        abstract void accept(String key, String value);
    }
}
