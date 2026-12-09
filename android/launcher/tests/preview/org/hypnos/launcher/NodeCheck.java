package org.hypnos.launcher;

import android.graphics.Rect;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A view's accessibility node tree read as TalkBack would (tests only): through its AccessibilityNodeProvider, from
 * the view down. dump() writes it as text, problems() lists what is wrong with it (shared by every screen's check),
 * outline() draws each visible node's bounds and label over a render of the view.
 */
final class NodeCheck {
    private NodeCheck() { }

    /** every node under the view, depth first (the view itself first, id -1) */
    static List<AccessibilityNodeInfo> tree(View v) {
        List<AccessibilityNodeInfo> out = new ArrayList<>();
        AccessibilityNodeProvider p = v.getAccessibilityNodeProvider();
        if (p == null) return out;
        walk(p, -1, out, new HashSet<>(), 0);
        return out;
    }

    private static void walk(AccessibilityNodeProvider p, int id, List<AccessibilityNodeInfo> out, Set<Integer> seen, int depth) {
        if (!seen.add(id) || depth > 32) return;
        AccessibilityNodeInfo info = p.createAccessibilityNodeInfo(id);
        if (info == null) return;
        out.add(info);
        for (int c : info.hostChildren) walk(p, c, out, seen, depth + 1);
    }

    /** the node's words: its text, else its content description, else "" */
    static String label(AccessibilityNodeInfo i) {
        CharSequence t = i.getText() != null ? i.getText() : i.getContentDescription();
        return t == null ? "" : t.toString();
    }

    static String role(AccessibilityNodeInfo i) {
        String c = i.getClassName() == null ? "?" : i.getClassName().toString();
        return c.substring(c.lastIndexOf('.') + 1);
    }

    /** the node tree as text, one node a line, indented by depth */
    @SuppressWarnings("deprecation")
    static String dump(View v) {
        StringBuilder s = new StringBuilder();
        List<AccessibilityNodeInfo> all = tree(v);
        java.util.Map<Integer, Integer> depth = new java.util.HashMap<>();
        Rect r = new Rect();
        for (AccessibilityNodeInfo i : all) {
            int d = i.hostVirtualId == -1 ? 0 : depth.getOrDefault(i.hostParentId, 0) + 1;
            depth.put(i.hostVirtualId, d);
            i.getBoundsInParent(r);
            s.append("  ".repeat(d)).append(i.hostVirtualId == -1 ? "view" : "#" + i.hostVirtualId).append(' ').append(role(i))
                    .append(" \"").append(label(i)).append('"');
            if (i.getStateDescription() != null) s.append(" state=\"").append(i.getStateDescription()).append('"');
            if (i.getPaneTitle() != null) s.append(" pane=\"").append(i.getPaneTitle()).append('"');
            s.append(" [").append(r.left).append(',').append(r.top).append(' ').append(r.right - r.left).append('x').append(r.bottom - r.top).append(']');
            if (!i.isVisibleToUser()) s.append(" offscreen");
            if (!i.isEnabled()) s.append(" disabled");
            if (i.isFocusable()) s.append(" focusable");
            if (i.isFocused()) s.append(" FOCUSED");
            if (i.isAccessibilityFocused()) s.append(" A11Y-FOCUSED");
            if (i.isSelected()) s.append(" selected");
            if (i.isCheckable()) s.append(i.isChecked() ? " checked" : " unchecked");
            if (i.isHeading()) s.append(" heading");
            if (i.getRangeInfo() != null)
                s.append(" range=").append(i.getRangeInfo().getMin()).append("..").append(i.getRangeInfo().getMax()).append('@').append(i.getRangeInfo().getCurrent());
            if (i.getCollectionInfo() != null)
                s.append(" collection=").append(i.getCollectionInfo().getRowCount()).append('x').append(i.getCollectionInfo().getColumnCount());
            if (i.getCollectionItemInfo() != null)
                s.append(" item=").append(i.getCollectionItemInfo().getRowIndex()).append(',').append(i.getCollectionItemInfo().getColumnIndex());
            StringBuilder a = new StringBuilder();
            for (AccessibilityNodeInfo.AccessibilityAction x : i.getActionList()) {
                String name = actionName(x.getId());
                if (name.equals("a11yfocus") || name.equals("cleara11yfocus")) continue;
                a.append(a.length() == 0 ? "" : ",").append(name);
                if (x.getLabel() != null) a.append('(').append(x.getLabel()).append(')');
            }
            if (a.length() > 0) s.append(" actions=").append(a);
            s.append('\n');
        }
        return s.toString();
    }

    static String actionName(int id) {
        switch (id) {
            case AccessibilityNodeInfo.ACTION_FOCUS: return "focus";
            case AccessibilityNodeInfo.ACTION_CLICK: return "click";
            case AccessibilityNodeInfo.ACTION_LONG_CLICK: return "longclick";
            case AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS: return "a11yfocus";
            case AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS: return "cleara11yfocus";
            case AccessibilityNodeInfo.ACTION_SCROLL_FORWARD: return "scrollforward";
            case AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD: return "scrollbackward";
            case AccessibilityNodeInfo.ACTION_DISMISS: return "dismiss";
            case 0x0102003d: return "setprogress";
            default: return id >= Nodes.CUSTOM && id < Nodes.CUSTOM + 8 ? "custom" + (id - Nodes.CUSTOM) : "#" + id;
        }
    }

    static boolean hasAction(AccessibilityNodeInfo i, int id) {
        for (AccessibilityNodeInfo.AccessibilityAction a : i.getActionList()) if (a.getId() == id) return true;
        return false;
    }

    /**
     * What is wrong with the tree: an item that can be focused or clicked without words; a node without a role; a
     * visible node out of the view or empty; a clickable node without the click action (or the reverse); a checkable
     * role (CheckBox, Switch) not checkable, a SeekBar without its range; two visible nodes for one item (the same
     * words at the same place); a child whose parent does not list it. name: the screen, in front of each line.
     */
    @SuppressWarnings("deprecation")
    static List<String> problems(String name, View v) {
        List<String> bad = new ArrayList<>();
        List<AccessibilityNodeInfo> all = tree(v);
        if (all.size() < 2) { bad.add(name + ": no nodes under the view"); return bad; }
        Rect r = new Rect(), s = new Rect();
        Set<String> seen = new HashSet<>();
        java.util.Map<Integer, AccessibilityNodeInfo> byId = new java.util.HashMap<>();
        for (AccessibilityNodeInfo i : all) byId.put(i.hostVirtualId, i);
        int w = v.getWidth(), h = v.getHeight();
        for (AccessibilityNodeInfo i : all) {
            if (i.hostVirtualId == -1) continue;
            String at = name + " #" + i.hostVirtualId + " \"" + label(i) + "\": ";
            AccessibilityNodeInfo parent = byId.get(i.hostParentId);
            if (parent == null || !parent.hostChildren.contains(i.hostVirtualId)) bad.add(at + "its parent does not list it");
            if (i.getClassName() == null) bad.add(at + "no role");
            boolean acts = i.isFocusable() || i.isClickable() || i.isLongClickable() || i.isCheckable();
            if (acts && label(i).isBlank()) bad.add(at + "no words");
            if (i.isClickable() != hasAction(i, AccessibilityNodeInfo.ACTION_CLICK)) bad.add(at + "clickable and the click action disagree");
            String role = role(i);
            if ((role.equals("CheckBox") || role.equals("Switch")) && !i.isCheckable()) bad.add(at + "a " + role + " that is not checkable");
            if (role.equals("SeekBar") && i.getRangeInfo() == null) bad.add(at + "a SeekBar without a range");
            if (!i.isVisibleToUser()) continue;
            i.getBoundsInParent(r);
            i.getBoundsInScreen(s);
            if (r.right <= r.left || r.bottom <= r.top) bad.add(at + "empty bounds");
            if (r.left < 0 || r.top < 0 || r.right > w || r.bottom > h) bad.add(at + "bounds out of the view");
            if (s.right - s.left != r.right - r.left || s.bottom - s.top != r.bottom - r.top) bad.add(at + "screen bounds differ from parent bounds");
            String key = label(i) + "@" + r.left + "," + r.top + "," + r.right + "," + r.bottom;
            if (!label(i).isEmpty() && !seen.add(key)) bad.add(at + "two nodes for one item");
        }
        return bad;
    }

    /** the visible clickable nodes smaller than min px either way (touch targets under 48 dp); one cut by the view's edge is let be */
    @SuppressWarnings("deprecation")
    static List<String> small(String name, View v, int min) {
        List<String> bad = new ArrayList<>();
        Rect r = new Rect();
        for (AccessibilityNodeInfo i : tree(v)) {
            if (i.hostVirtualId == -1 || !i.isVisibleToUser() || !i.isClickable()) continue;
            i.getBoundsInParent(r);
            if (r.left <= 0 || r.top <= 0 || r.right >= v.getWidth() || r.bottom >= v.getHeight()) continue;
            if (r.right - r.left < min || r.bottom - r.top < min)
                bad.add(name + " #" + i.hostVirtualId + " \"" + label(i) + "\": " + (r.right - r.left) + "x" + (r.bottom - r.top) + " px, under " + min);
        }
        return bad;
    }

    /** each visible node's bounds and its id, role and words, drawn over img (the view drawn at ox, oy in it) */
    @SuppressWarnings("deprecation")
    static void outline(BufferedImage img, View v, int ox, int oy) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 15));
        Color[] hues = { new Color(0xFF4FC3F7), new Color(0xFFFFB74D), new Color(0xFF81C784), new Color(0xFFF06292), new Color(0xFFBA68C8), new Color(0xFFFFF176) };
        Rect r = new Rect();
        int k = 0;
        for (AccessibilityNodeInfo i : tree(v)) {
            if (i.hostVirtualId == -1 || !i.isVisibleToUser()) continue;
            i.getBoundsInParent(r);
            Color c = hues[k++ % hues.length];
            g.setColor(c);
            g.setStroke(new BasicStroke(i.isFocused() || i.isAccessibilityFocused() ? 4f : 2f));
            g.drawRect(ox + r.left, oy + r.top, r.right - r.left - 1, r.bottom - r.top - 1);
            String l = label(i);
            String tag = "#" + i.hostVirtualId + " " + role(i) + (l.isEmpty() ? "" : " " + (l.length() > 34 ? l.substring(0, 33) + "…" : l));
            int tw = g.getFontMetrics().stringWidth(tag) + 8;
            int ty = Math.max(oy, oy + r.top - 20);
            g.setColor(new Color(0, 0, 0, 200));
            g.fillRect(ox + r.left, ty, tw, 20);
            g.setColor(c);
            g.drawString(tag, ox + r.left + 4, ty + 15);
        }
        g.dispose();
    }
}
