package android.view;

public class Display {
    public static final int DEFAULT_DISPLAY = 0, FLAG_PRIVATE = 4;
    final int id; public Display(int id) { this.id = id; }
    public int getDisplayId() { return id; }
    public int getFlags() { return 0; }
}
