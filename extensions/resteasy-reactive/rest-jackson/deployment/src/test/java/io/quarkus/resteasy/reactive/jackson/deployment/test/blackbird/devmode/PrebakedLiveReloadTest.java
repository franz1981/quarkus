package io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.devmode;

import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusDevModeTest;

public class PrebakedLiveReloadTest extends AbstractPrebakedLiveReloadTest {

    @RegisterExtension
    static final QuarkusDevModeTest TEST = devModeTest(true);

    @Override
    QuarkusDevModeTest test() {
        return TEST;
    }

    @Override
    boolean prebaked() {
        return true;
    }
}
