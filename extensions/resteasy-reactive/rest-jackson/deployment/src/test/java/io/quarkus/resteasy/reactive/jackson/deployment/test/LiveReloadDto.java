package io.quarkus.resteasy.reactive.jackson.deployment.test;

public class LiveReloadDto {
    private String label;
    private String creator = StackWalker.getInstance().walk(frames -> frames.anyMatch(
            frame -> frame.getClassName().startsWith("io.quarkus.generated.jackson.DefaultBeanCreator")))
                    ? "generated"
                    : "fallback";

    public static LiveReloadDto create() {
        var dto = new LiveReloadDto();
        dto.creator = "factory/" + dto.creator;
        return dto;
    }

    public String getLabel() {
        return label + "/" + accessRoute() + "/" + creator;
    }

    public void setLabel(String label) {
        this.label = label + "/" + accessRoute();
    }

    private static String accessRoute() {
        return StackWalker.getInstance().walk(frames -> frames.anyMatch(
                frame -> frame.getClassName().startsWith("io.quarkus.generated.jackson.Shared"))) ? "generated" : "fallback";
    }
}
