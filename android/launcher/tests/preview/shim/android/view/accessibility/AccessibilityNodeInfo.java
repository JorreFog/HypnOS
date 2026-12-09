// Host stand-in (tests/preview only, never packaged): just enough of the Android class for the views, drawn with
// Java2D, so their onDraw runs unchanged on the host (the preview renders and the allocation check). Everything set
// is kept, so the checks read a view's node tree as TalkBack would (the host* fields are the host's own).
package android.view.accessibility;
import android.graphics.Rect;
import android.view.View;
import java.util.ArrayList;
import java.util.List;
public class AccessibilityNodeInfo {
    public static final int ACTION_FOCUS = 1, ACTION_CLEAR_FOCUS = 2, ACTION_SELECT = 4, ACTION_CLEAR_SELECTION = 8,
        ACTION_CLICK = 16, ACTION_LONG_CLICK = 32, ACTION_ACCESSIBILITY_FOCUS = 64, ACTION_CLEAR_ACCESSIBILITY_FOCUS = 128,
        ACTION_SCROLL_FORWARD = 4096, ACTION_SCROLL_BACKWARD = 8192, ACTION_DISMISS = 1048576;
    public static final int FOCUS_INPUT = 1, FOCUS_ACCESSIBILITY = 2;
    public static final String ACTION_ARGUMENT_PROGRESS_VALUE = "android.view.accessibility.action.ARGUMENT_PROGRESS_VALUE";
    public static final class AccessibilityAction {
        public static final AccessibilityAction ACTION_FOCUS = new AccessibilityAction(AccessibilityNodeInfo.ACTION_FOCUS, null),
            ACTION_CLICK = new AccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null),
            ACTION_LONG_CLICK = new AccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK, null),
            ACTION_SELECT = new AccessibilityAction(AccessibilityNodeInfo.ACTION_SELECT, null),
            ACTION_ACCESSIBILITY_FOCUS = new AccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null),
            ACTION_CLEAR_ACCESSIBILITY_FOCUS = new AccessibilityAction(AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS, null),
            ACTION_SCROLL_FORWARD = new AccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null),
            ACTION_SCROLL_BACKWARD = new AccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD, null),
            ACTION_DISMISS = new AccessibilityAction(AccessibilityNodeInfo.ACTION_DISMISS, null),
            ACTION_SET_PROGRESS = new AccessibilityAction(0x0102003d, null);
        private final int id;
        private final CharSequence label;
        public AccessibilityAction(int id, CharSequence label) { this.id = id; this.label = label; }
        public int getId() { return id; }
        public CharSequence getLabel() { return label; }
        @Override public String toString() { return label == null ? "#" + id : "#" + id + " " + label; }
    }
    public static final class RangeInfo {
        public static final int RANGE_TYPE_INT = 0, RANGE_TYPE_FLOAT = 1, RANGE_TYPE_PERCENT = 2;
        private final int type; private final float min, max, current;
        public RangeInfo(int type, float min, float max, float current) { this.type = type; this.min = min; this.max = max; this.current = current; }
        public int getType() { return type; }
        public float getMin() { return min; }
        public float getMax() { return max; }
        public float getCurrent() { return current; }
    }
    public static final class CollectionInfo {
        public static final int SELECTION_MODE_NONE = 0, SELECTION_MODE_SINGLE = 1;
        private final int rows, cols, mode; private final boolean hier;
        public CollectionInfo(int rows, int cols, boolean hierarchical) { this(rows, cols, hierarchical, 0); }
        public CollectionInfo(int rows, int cols, boolean hierarchical, int mode) { this.rows = rows; this.cols = cols; this.hier = hierarchical; this.mode = mode; }
        public int getRowCount() { return rows; }
        public int getColumnCount() { return cols; }
        public boolean isHierarchical() { return hier; }
        public int getSelectionMode() { return mode; }
    }
    public static final class CollectionItemInfo {
        private final int row, rowSpan, col, colSpan; private final boolean heading, selected;
        public CollectionItemInfo(int row, int rowSpan, int col, int colSpan, boolean heading) { this(row, rowSpan, col, colSpan, heading, false); }
        public CollectionItemInfo(int row, int rowSpan, int col, int colSpan, boolean heading, boolean selected) {
            this.row = row; this.rowSpan = rowSpan; this.col = col; this.colSpan = colSpan; this.heading = heading; this.selected = selected;
        }
        public int getRowIndex() { return row; }
        public int getRowSpan() { return rowSpan; }
        public int getColumnIndex() { return col; }
        public int getColumnSpan() { return colSpan; }
        @Deprecated public boolean isHeading() { return heading; }
        public boolean isSelected() { return selected; }
    }
    /** (host only: the view, the node's virtual id (-1: the view itself), its parent's (MIN_VALUE: none), its children's) */
    public View hostView;
    public int hostVirtualId = -1, hostParentId = Integer.MIN_VALUE;
    public final List<Integer> hostChildren = new ArrayList<>();
    private CharSequence text, description, state, className, packageName, pane, hint;
    private final Rect inParent = new Rect(), inScreen = new Rect();
    private boolean enabled = true, focusable, focused, a11yFocused, clickable, longClickable, checkable, checked, selected,
        scrollable, heading, visible, dismissable;
    private final List<AccessibilityAction> actions = new ArrayList<>();
    private RangeInfo range;
    private CollectionInfo collection;
    private CollectionItemInfo item;
    public AccessibilityNodeInfo() {}
    public AccessibilityNodeInfo(View v) { hostView = v; }
    public AccessibilityNodeInfo(View v, int virtualId) { hostView = v; hostVirtualId = virtualId; }
    public void setSource(View v) { setSource(v, -1); }
    public void setSource(View v, int virtualId) { hostView = v; hostVirtualId = virtualId; }
    public void setParent(View v) { hostParentId = -1; }
    public void setParent(View v, int virtualId) { hostParentId = virtualId; }
    public void addChild(View v) { hostChildren.add(-1); }
    public void addChild(View v, int virtualId) { hostChildren.add(virtualId); }
    public int getChildCount() { return hostChildren.size(); }
    public void setText(CharSequence t) { text = t; }
    public CharSequence getText() { return text; }
    public void setContentDescription(CharSequence d) { description = d; }
    public CharSequence getContentDescription() { return description; }
    public void setStateDescription(CharSequence s) { state = s; }
    public CharSequence getStateDescription() { return state; }
    public void setHintText(CharSequence h) { hint = h; }
    public CharSequence getHintText() { return hint; }
    public void setClassName(CharSequence c) { className = c; }
    public CharSequence getClassName() { return className; }
    public void setPackageName(CharSequence p) { packageName = p; }
    public CharSequence getPackageName() { return packageName; }
    public void setPaneTitle(CharSequence p) { pane = p; }
    public CharSequence getPaneTitle() { return pane; }
    @Deprecated public void setBoundsInParent(Rect r) { inParent.set(r.left, r.top, r.right, r.bottom); }
    @Deprecated public void getBoundsInParent(Rect r) { r.set(inParent.left, inParent.top, inParent.right, inParent.bottom); }
    public void setBoundsInScreen(Rect r) { inScreen.set(r.left, r.top, r.right, r.bottom); }
    public void getBoundsInScreen(Rect r) { r.set(inScreen.left, inScreen.top, inScreen.right, inScreen.bottom); }
    public void setEnabled(boolean b) { enabled = b; }
    public boolean isEnabled() { return enabled; }
    public void setFocusable(boolean b) { focusable = b; }
    public boolean isFocusable() { return focusable; }
    public void setFocused(boolean b) { focused = b; }
    public boolean isFocused() { return focused; }
    public void setAccessibilityFocused(boolean b) { a11yFocused = b; }
    public boolean isAccessibilityFocused() { return a11yFocused; }
    public void setClickable(boolean b) { clickable = b; }
    public boolean isClickable() { return clickable; }
    public void setLongClickable(boolean b) { longClickable = b; }
    public boolean isLongClickable() { return longClickable; }
    public void setCheckable(boolean b) { checkable = b; }
    public boolean isCheckable() { return checkable; }
    public void setChecked(boolean b) { checked = b; }
    public boolean isChecked() { return checked; }
    public void setSelected(boolean b) { selected = b; }
    public boolean isSelected() { return selected; }
    public void setScrollable(boolean b) { scrollable = b; }
    public boolean isScrollable() { return scrollable; }
    public void setHeading(boolean b) { heading = b; }
    public boolean isHeading() { return heading; }
    public void setVisibleToUser(boolean b) { visible = b; }
    public boolean isVisibleToUser() { return visible; }
    private int live;
    public void setLiveRegion(int mode) { live = mode; }
    public int getLiveRegion() { return live; }
    public void setDismissable(boolean b) { dismissable = b; }
    public boolean isDismissable() { return dismissable; }
    public void addAction(AccessibilityAction a) { actions.add(a); }
    public List<AccessibilityAction> getActionList() { return actions; }
    public void setRangeInfo(RangeInfo r) { range = r; }
    public RangeInfo getRangeInfo() { return range; }
    public void setCollectionInfo(CollectionInfo c) { collection = c; }
    public CollectionInfo getCollectionInfo() { return collection; }
    public void setCollectionItemInfo(CollectionItemInfo c) { item = c; }
    public CollectionItemInfo getCollectionItemInfo() { return item; }
}
