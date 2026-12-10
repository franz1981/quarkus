package io.quarkus.resteasy.reactive.jackson.deployment.processor;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import org.jboss.jandex.Index;
import org.jboss.jandex.Type;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;

class JacksonDtoDiscoveryTest {
    @Test
    void followsNestedSignaturesAndTerminatesOnRecursiveGenerics() throws IOException {
        var index = Index.of(Root.class, Page.class, Item.class);
        var root = index.getClassByName(Root.class).firstMethod("pages").returnType();
        assertThat(new JacksonDtoDiscovery(index).discoverTypes(List.of(root)))
                .containsExactlyInAnyOrder(index.getClassByName(Page.class), index.getClassByName(Item.class));
    }

    public interface Root {
        <T extends Comparable<T>> Map<T, List<? extends Page<Item[]>[]>> pages();
    }

    public static class Page<T> {
        public Page<List<T>> next;
    }

    public static class Item {
        public int value;
    }

    @Test
    void followsCreatorAndInheritedSignaturesAndSealedSubtypes() throws IOException {
        var index = Index.of(Result.class, Parent.class, Item.class, Shape.class, Circle.class);
        assertThat(new JacksonDtoDiscovery(index).discoverTypes(List.of(Type.create(Result.class))))
                .containsExactlyInAnyOrder(index.getClassByName(Result.class), index.getClassByName(Item.class),
                        index.getClassByName(Shape.class), index.getClassByName(Circle.class));
    }

    public static class Result extends Parent<Item> {
        @JsonCreator
        private Result(Shape shape) {
        }
    }

    public abstract static class Parent<T> {
        @JsonIgnore
        public T value;
    }

    public sealed interface Shape permits Circle {
    }

    public static final class Circle implements Shape {
        public int radius;
    }
}
