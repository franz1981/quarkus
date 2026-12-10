package io.quarkus.it.rest.client.multipart.model;

/**
 * Records which class called its accessors last, so that a test can tell a prebaked Blackbird codec from stock
 * Jackson in the running application, including a native executable.
 */
public class CodecProbe {

    public static volatile String lastGetterCaller;
    public static volatile String lastSetterCaller;

    private String message;
    private int count;

    // no other constructor: with -parameters, Jackson 3 would use a (message, count) constructor as creator and never
    // call the setter this probe watches
    public CodecProbe() {
    }

    public String getMessage() {
        lastGetterCaller = caller();
        return message;
    }

    public void setMessage(String message) {
        lastSetterCaller = caller();
        this.message = message;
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
