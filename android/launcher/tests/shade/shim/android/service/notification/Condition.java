package android.service.notification;

public final class Condition {
    public static final int STATE_FALSE = 0, STATE_TRUE = 1, SOURCE_CONTEXT = 3;
    public final int state;
    public Condition(android.net.Uri id, String summary, int state, int source) { this.state = state; }
}
