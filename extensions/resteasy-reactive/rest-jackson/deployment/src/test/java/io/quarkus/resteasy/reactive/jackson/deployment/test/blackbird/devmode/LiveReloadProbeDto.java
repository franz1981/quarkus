package io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird.devmode;

/**
 * The DTO that {@link AbstractPrebakedLiveReloadTest} changes between live reloads. It records which class called its
 * {@code label} accessors last, so that the test can tell a prebaked Blackbird codec from stock Jackson. The words
 * {@code label} and {@code int count} must not appear anywhere else in this file: the test renames and retypes them
 * with plain text replacements.
 */
public class LiveReloadProbeDto {

    public static volatile String lastGetterCaller = "none";
    public static volatile String lastSetterCaller = "none";

    private String label;
    private int count;

    public LiveReloadProbeDto() {
    }

    public String getLabel() {
        lastGetterCaller = caller();
        return label;
    }

    public void setLabel(String label) {
        lastSetterCaller = caller();
        this.label = label;
    }

    public int getCount() {
        return count;
    }

    public void setCount(int count) {
        this.count = count;
    }

    // frame 0 is caller(), frame 1 the accessor, frame 2 whoever called the accessor
    private static String caller() {
        return StackWalker.getInstance().walk(frames -> frames.skip(2).findFirst())
                .map(StackWalker.StackFrame::getClassName).orElse("none");
    }
}
