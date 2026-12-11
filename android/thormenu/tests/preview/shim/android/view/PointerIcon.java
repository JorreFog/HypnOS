// Host stand-in (tests/preview only, never packaged): the pointer's shape MenuView asks for over what acts.
package android.view;
public final class PointerIcon {
    public static final int TYPE_ARROW = 1000, TYPE_HAND = 1002;
    private final int type;
    private PointerIcon(int type) { this.type = type; }
    public static PointerIcon getSystemIcon(android.content.Context c, int type) { return new PointerIcon(type); }
    /** (host) its shape */
    public int type() { return type; }
}
