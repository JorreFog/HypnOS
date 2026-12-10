// Host stand-in (tests/preview only, never packaged): the pointer's shapes, as the views ask for them.
package android.view;
public class PointerIcon {
    public static final int TYPE_ARROW = 1000, TYPE_HAND = 1002;
    public final int type;
    private PointerIcon(int type) { this.type = type; }
    private static final PointerIcon HAND = new PointerIcon(TYPE_HAND), ARROW = new PointerIcon(TYPE_ARROW);
    public static PointerIcon getSystemIcon(android.content.Context c, int type) { return type == TYPE_HAND ? HAND : ARROW; }
}
