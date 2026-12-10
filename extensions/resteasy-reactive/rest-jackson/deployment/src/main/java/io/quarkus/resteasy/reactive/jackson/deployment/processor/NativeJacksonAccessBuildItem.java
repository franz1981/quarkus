package io.quarkus.resteasy.reactive.jackson.deployment.processor;

import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

import org.jboss.jandex.ClassInfo;

import io.quarkus.builder.item.SimpleBuildItem;
import io.quarkus.deployment.pkg.NativeConfig;

/** Declarations whose members native-image already includes for reflection independently of the generated accessors. */
final class NativeJacksonAccessBuildItem extends SimpleBuildItem implements Predicate<ClassInfo> {
    private final Set<String> classes;

    NativeJacksonAccessBuildItem(Set<String> classes) {
        this.classes = classes;
    }

    @Override
    public boolean test(ClassInfo bean) {
        return classes.contains(bean.name().toString());
    }

    static final class Enabled implements BooleanSupplier {
        NativeConfig config;

        @Override
        public boolean getAsBoolean() {
            return config.enabled();
        }
    }
}
