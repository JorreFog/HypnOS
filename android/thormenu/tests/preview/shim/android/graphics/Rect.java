// Host stand-in (tests/preview only, never packaged): just enough of the Android class for MenuView and MenuNodes,
// so the accessibility tree can be checked on the host (tests/preview Nodes.java).
package android.graphics;
public class Rect {
    public int left, top, right, bottom;
    public Rect() { }
    public Rect(int l, int t, int r, int b) { set(l, t, r, b); }
    public void set(int l, int t, int r, int b) { left = l; top = t; right = r; bottom = b; }
    public void set(Rect o) { set(o.left, o.top, o.right, o.bottom); }
    public void offset(int dx, int dy) { left += dx; right += dx; top += dy; bottom += dy; }
    public int width() { return right - left; }
    public int height() { return bottom - top; }
    public boolean isEmpty() { return left >= right || top >= bottom; }
    public int centerX() { return (left + right) / 2; }
    public int centerY() { return (top + bottom) / 2; }
    public boolean contains(int x, int y) { return x >= left && x < right && y >= top && y < bottom; }
    @Override public String toString() { return "[" + left + "," + top + "][" + right + "," + bottom + "]"; }
}
