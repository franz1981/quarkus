package io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.devmode;

import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusDevModeTest;

// diagnostic, run with -Dloadercheck=true (see AbstractLoaderRetentionCheck)
@EnabledIfSystemProperty(named = "loadercheck", matches = "true")
public class PrebakedManyReloadsCheckTest extends AbstractManyReloadsCheck {

    @RegisterExtension
    static final QuarkusDevModeTest TEST = AbstractPrebakedLiveReloadTest.devModeTest(true);

    @Override
    QuarkusDevModeTest test() {
        return TEST;
    }
}
