package io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.compat.other;

import io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.compat.CompatFixtures;

public class InheritedSetter {
    static class Payload {
        public int count;
    }

    private Payload payload;

    public Payload getPayload() {
        CompatFixtures.hit("getPayload");
        return payload;
    }

    public void setPayload(Payload payload) {
        CompatFixtures.hit("setPayload");
        this.payload = payload;
    }
}
