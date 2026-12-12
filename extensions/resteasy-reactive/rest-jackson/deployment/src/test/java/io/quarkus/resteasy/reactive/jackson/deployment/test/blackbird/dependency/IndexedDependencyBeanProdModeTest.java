package io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.dependency;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusProdModeTest;

/**
 * The dependency jar of {@link DependencyBeanTest} indexed: its bean class is then a candidate type too, besides being
 * reached through the application class. The production build must emit its codecs once, and they must be found.
 */
public class IndexedDependencyBeanProdModeTest {

    @RegisterExtension
    static final QuarkusProdModeTest TEST = new QuarkusProdModeTest()
            .withApplicationRoot(jar -> jar.addClasses(DependencyBeanResource.class, DependencyBeanResource.Holder.class))
            .overrideConfigKey("quarkus.rest.jackson.optimization.enable-reflection-free-serializers", "true")
            .overrideConfigKey("quarkus.index-dependency.vertx.group-id", "io.vertx")
            .overrideConfigKey("quarkus.index-dependency.vertx.artifact-id", "vertx-core")
            .setRun(true);

    @Test
    void dependencyBeanUsesPrebakedCodecs() {
        DependencyBeanTest.assertRoundTripAndLookups();
    }
}
