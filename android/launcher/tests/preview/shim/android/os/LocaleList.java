// Host stand-in (tests only, never packaged): the configuration's locales (one: the host's).
package android.os;
public final class LocaleList {
    private final java.util.Locale[] l;
    public LocaleList(java.util.Locale... l) { this.l = l; }
    public java.util.Locale get(int i) { return l[i]; }
    public int size() { return l.length; }
}
