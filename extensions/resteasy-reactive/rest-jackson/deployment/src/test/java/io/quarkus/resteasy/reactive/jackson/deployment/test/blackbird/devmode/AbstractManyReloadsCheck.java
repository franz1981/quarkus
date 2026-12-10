package io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.devmode;

import static io.restassured.RestAssured.given;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.ws.rs.core.MediaType;

import org.junit.jupiter.api.Test;

import io.quarkus.test.QuarkusDevModeTest;

/**
 * Diagnostic, not a feature test: N live reloads (system property {@code manyreloads.n}, default 3), each changing
 * only a constant of the DTO, then how many of this test's earlier application class loaders are still reachable
 * (same weak-reference check as {@link LiveReloadProbeResource}, whose report includes the two controls of
 * {@link AbstractLoaderRetentionCheck} when one of those ran first).
 */
public abstract class AbstractManyReloadsCheck {

    abstract QuarkusDevModeTest test();

    @Test
    public void manyReloads() {
        int n = Integer.getInteger("manyreloads.n", 3);
        String me = getClass().getSimpleName();
        List<String> own = new ArrayList<>();
        Map<String, String> report = roundTrip();
        own.add(hash(report.get("dto.loader")));
        test().modifySourceFile(LiveReloadProbeDto.class,
                source -> source.replace("    private int count;\n",
                        "    public static final int VERSION = 0;\n\n    private int count;\n"));
        for (int i = 1; i <= n; i++) {
            report = roundTrip();
            own.add(hash(report.get("dto.loader")));
            int version = i;
            test().modifySourceFile(LiveReloadProbeDto.class,
                    source -> source.replace("VERSION = " + (version - 1) + ";", "VERSION = " + version + ";"));
        }
        report = roundTrip();
        String current = hash(report.get("dto.loader"));
        String earlier = report.get("earlier.loaders");
        List<String> alive = new ArrayList<>();
        for (String hash : own) {
            if (earlier.contains(hash + "=alive(")) {
                alive.add(hash + report.get("earlier.loaders").split(hash + "=alive\\(", 2)[1].split("\\)", 2)[0]
                        .replaceAll(".*(restart no:\\d+).*", "($1)"));
            }
        }
        System.out.println("MANY-RELOADS " + me + " reloads=" + (n + 1) + " earlier loaders of this test=" + own.size()
                + " alive=" + alive.size() + " " + alive + " current=" + current + " foreign.threads="
                + report.get("foreign.threads"));
    }

    private static String hash(String loader) {
        return loader.substring(loader.lastIndexOf('@') + 1);
    }

    private static Map<String, String> roundTrip() {
        given().contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON)
                .body("{\"label\":\"hello\",\"count\":3}").post("/live-reload-probe").then().statusCode(200);
        String text = given().get("/live-reload-probe/report").then().statusCode(200).extract().body().asString();
        Map<String, String> report = new LinkedHashMap<>();
        for (String line : text.split("\n")) {
            int equals = line.indexOf('=');
            report.put(line.substring(0, equals), line.substring(equals + 1));
        }
        return report;
    }
}
