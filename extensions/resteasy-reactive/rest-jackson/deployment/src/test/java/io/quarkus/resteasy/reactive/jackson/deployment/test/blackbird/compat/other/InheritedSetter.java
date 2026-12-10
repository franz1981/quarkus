package io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.compat.other;

import io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.compat.AccessorFixtures;

public class InheritedSetter {
    static class Payload {
        public int count;
    }

    private Payload payload;

    public Payload getPayload() {
        AccessorFixtures.hit("getPayload");
        return payload;
    }

    public void setPayload(Payload payload) {
        AccessorFixtures.hit("setPayload");
        this.payload = payload;
    }
}
