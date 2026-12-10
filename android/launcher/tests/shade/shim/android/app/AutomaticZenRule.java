package android.app;

public final class AutomaticZenRule {
    public static final int TYPE_IMMERSIVE = 4;
    final String name;
    AutomaticZenRule(String name) { this.name = name; }
    public static final class Builder {
        final String name;
        public Builder(String name, android.net.Uri condition) { this.name = name; }
        public Builder setType(int t) { return this; }
        public Builder setConfigurationActivity(android.content.ComponentName c) { return this; }
        public Builder setInterruptionFilter(int f) { return this; }
        public Builder setManualInvocationAllowed(boolean b) { return this; }
        public AutomaticZenRule build() { return new AutomaticZenRule(name); }
    }
}
