package io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.devmode;

import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusDevModeTest;

/**
 * Control for {@link PrebakedLiveReloadTest}: the same reloads with the optimization disabled, served by stock Jackson.
 */
public class StockLiveReloadTest extends AbstractPrebakedLiveReloadTest {

    @RegisterExtension
    static final QuarkusDevModeTest TEST = devModeTest(false);

    @Override
    QuarkusDevModeTest test() {
        return TEST;
    }

    @Override
    boolean prebaked() {
        return false;
    }
}
