package io.quarkus.resteasy.reactive.jackson.deployment.test;

import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusExtensionTest;

public class ReflectionFreeSecureFieldWithContextResolverTest extends AbstractSecureFieldWithContextResolverTest {

    @RegisterExtension
    static final QuarkusExtensionTest config = application(true);
}
