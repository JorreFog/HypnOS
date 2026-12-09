// Host stand-in (tests/preview only, never packaged): just enough of the Android class for MenuView and MenuNodes,
// so the accessibility tree can be checked on the host (tests/preview Nodes.java). It keeps what it is given; the
// constants and the standard actions' ids are the platform's.
package android.view.accessibility;

import android.graphics.Rect;
import java.util.ArrayList;
import java.util.List;

public class AccessibilityNodeInfo {
    public static final int ACTION_FOCUS = 1, ACTION_CLEAR_FOCUS = 2, ACTION_SELECT = 4, ACTION_CLICK = 16,
        ACTION_LONG_CLICK = 32, ACTION_ACCESSIBILITY_FOCUS = 64, ACTION_CLEAR_ACCESSIBILITY_FOCUS = 128,
        ACTION_SCROLL_FORWARD = 4096, ACTION_SCROLL_BACKWARD = 8192, ACTION_DISMISS = 1048576;
    public static final String ACTION_ARGUMENT_PROGRESS_VALUE = "android.view.accessibility.action.ARGUMENT_PROGRESS_VALUE";

    public static final class AccessibilityAction {
        public static final AccessibilityAction ACTION_FOCUS = new AccessibilityAction(1, null),
            ACTION_CLEAR_FOCUS = new AccessibilityAction(2, null), ACTION_CLICK = new AccessibilityAction(16, null),
            ACTION_ACCESSIBILITY_FOCUS = new AccessibilityAction(64, null),
            ACTION_CLEAR_ACCESSIBILITY_FOCUS = new AccessibilityAction(128, null),
            ACTION_SCROLL_FORWARD = new AccessibilityAction(4096, null), ACTION_SCROLL_BACKWARD = new AccessibilityAction(8192, null),
            ACTION_DISMISS = new AccessibilityAction(1048576, null),
            ACTION_SET_PROGRESS = new AccessibilityAction(16908349, null),
            ACTION_SCROLL_UP = new AccessibilityAction(16908344, null), ACTION_SCROLL_DOWN = new AccessibilityAction(16908346, null);
        private final int id;
        private final CharSequence label;
        public AccessibilityAction(int id, CharSequence label) { this.id = id; this.label = label; }
        public int getId() { return id; }
        public CharSequence getLabel() { return label; }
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
        public CollectionInfo(int rows, int cols, boolean hierarchical, int mode) { this.rows = rows; this.cols = cols; hier = hierarchical; this.mode = mode; }
        public int getRowCount() { return rows; }
        public int getColumnCount() { return cols; }
        public int getSelectionMode() { return mode; }
    }

    public static final class CollectionItemInfo {
        private final int row, rowSpan, col, colSpan; private final boolean heading, selected;
        public CollectionItemInfo(int row, int rowSpan, int col, int colSpan, boolean heading, boolean selected) {
            this.row = row; this.rowSpan = rowSpan; this.col = col; this.colSpan = colSpan; this.heading = heading; this.selected = selected;
        }
        public int getRowIndex() { return row; }
        public int getColumnIndex() { return col; }
        public boolean isHeading() { return heading; }
        public boolean isSelected() { return selected; }
    }

    /** (host) the virtual id this node is (-1: the view itself), its parent's (Integer.MIN_VALUE: none), its children */
    public final int hostId;
    public int hostParent = Integer.MIN_VALUE;
    public final List<Integer> hostChildren = new ArrayList<>();
    public final List<AccessibilityAction> hostActions = new ArrayList<>();
    private final Rect inParent = new Rect(), inScreen = new Rect();
    private CharSequence text, desc, state, hint, className, packageName, pane;
    private boolean visible, enabled = true, clickable, longClickable, focusable, focused, a11yFocused, checkable, checked,
        selected, scrollable, heading;
    private RangeInfo range;
    private CollectionInfo collection;
    private CollectionItemInfo item;

    public AccessibilityNodeInfo() { hostId = Integer.MIN_VALUE; }
    public AccessibilityNodeInfo(android.view.View v) { hostId = -1; }
    public AccessibilityNodeInfo(android.view.View v, int id) { hostId = id; }

    public void setParent(android.view.View v) { hostParent = -1; }
    public void setParent(android.view.View v, int id) { hostParent = id; }
    public void addChild(android.view.View v, int id) { hostChildren.add(id); }
    public int getChildCount() { return hostChildren.size(); }
    public void addAction(AccessibilityAction a) { hostActions.add(a); }
    public boolean hasAction(int id) { for (AccessibilityAction a : hostActions) if (a.getId() == id) return true; return false; }
    public List<AccessibilityAction> getActionList() { return hostActions; }
    public void setBoundsInParent(Rect r) { inParent.set(r); }
    public void getBoundsInParent(Rect r) { r.set(inParent); }
    public void setBoundsInScreen(Rect r) { inScreen.set(r); }
    public void getBoundsInScreen(Rect r) { r.set(inScreen); }
    public void setBoundsInWindow(Rect r) { }
    public void setText(CharSequence t) { text = t; }
    public CharSequence getText() { return text; }
    public void setContentDescription(CharSequence d) { desc = d; }
    public CharSequence getContentDescription() { return desc; }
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
    public void setVisibleToUser(boolean b) { visible = b; }
    public boolean isVisibleToUser() { return visible; }
    public void setEnabled(boolean b) { enabled = b; }
    public boolean isEnabled() { return enabled; }
    public void setClickable(boolean b) { clickable = b; }
    public boolean isClickable() { return clickable; }
    public void setLongClickable(boolean b) { longClickable = b; }
    public boolean isLongClickable() { return longClickable; }
    public void setFocusable(boolean b) { focusable = b; }
    public boolean isFocusable() { return focusable; }
    public void setFocused(boolean b) { focused = b; }
    public boolean isFocused() { return focused; }
    public void setAccessibilityFocused(boolean b) { a11yFocused = b; }
    public boolean isAccessibilityFocused() { return a11yFocused; }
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
    public void setRangeInfo(RangeInfo r) { range = r; }
    public RangeInfo getRangeInfo() { return range; }
    public void setCollectionInfo(CollectionInfo c) { collection = c; }
    public CollectionInfo getCollectionInfo() { return collection; }
    public void setCollectionItemInfo(CollectionItemInfo c) { item = c; }
    public CollectionItemInfo getCollectionItemInfo() { return item; }
}
