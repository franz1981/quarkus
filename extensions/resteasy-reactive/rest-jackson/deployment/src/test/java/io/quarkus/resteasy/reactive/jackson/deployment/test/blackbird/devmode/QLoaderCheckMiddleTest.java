package io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.devmode;

import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

// diagnostic, run with -Dloadercheck=true (see AbstractLoaderRetentionCheck)
@EnabledIfSystemProperty(named = "loadercheck", matches = "true")
public class QLoaderCheckMiddleTest extends AbstractLoaderRetentionCheck {
}
