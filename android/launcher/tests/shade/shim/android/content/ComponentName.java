package android.content;

public final class ComponentName {
    final String pkg, cls;
    public ComponentName(String pkg, String cls) { this.pkg = pkg; this.cls = cls; }
    public String flattenToString() { return pkg + "/" + cls; }
    @Override public boolean equals(Object o) { return o instanceof ComponentName && ((ComponentName) o).flattenToString().equals(flattenToString()); }
    @Override public int hashCode() { return flattenToString().hashCode(); }
    @Override public String toString() { return flattenToString(); }
}
