package org.hypnos.thormenu;

import android.content.Context;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.KeyEvent;

import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.lang.ref.WeakReference;
import java.util.List;

/**
 * Round 5's lifecycle on the view (docs/gaming-lineage/thormenu.md, "Surviving the lifecycle"; the rest is tests/host
 * Lifecycle):
 *   - process death: the menu's and the hub's state saved (MenuView.saveState, HubModel.saveState: a few ints), a
 *     fresh view made from it: the same tab, focus, scroll, page and Help tab, drawn the same, item by item
 *   - configuration changes in place (font scale, language, direction, density, high contrast, palette): the view
 *     configured in place is drawn as a fresh view made at the new configuration with the old state, item by item
 *     within 1 px; the state kept; a control shows the check sees a view that wasn't reconfigured
 *   - nothing kept from before: the old pad drawing is let go (collected), and the heap doesn't grow over 200 changes
 */
public final class Survive {
    static { HostStr.init(); }
    static final int W = Preview.W, H = Preview.H;
    static int checks, failed, compared;

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) { failed++; System.out.println("FAIL: " + what); }
    }

    // ---- views --------------------------------------------------------------------------------------------------------
    static float density = 2f;

    /** the menu as Preview.view makes it, at this density */
    static MenuView menu(int tab) {
        // (the clock only goes forward: a view made later never turns an earlier one's springs back)
        final Preview.Host host = new Preview.Host();
        final MenuView v = new MenuView(new Context(density, Preview.fontScale), host, Preview.theme != null ? Preview.theme : Theme17.fallback());
        host.v = v;
        v.setHighContrast(Preview.highContrast);
        v.hostLayout(W, H);
        v.setModel(Preview.tabs(), Preview.model());
        v.setTab(tab);
        v.setStats(Preview.stats());
        v.setTitle("Dolphin");
        v.setGame(true);
        settle(v);
        return v;
    }

    static void settle(MenuView v) {
        SystemClock.now += 1000;
        v.hostDraw(new Canvas(null));
        v.runDelayed();
        v.hostDraw(new Canvas(null));
    }

    static void keys(MenuView v, int code, int n) { for (int i = 0; i < n; i++) { Preview.key(v, code, 1); settle(v); } }

    static HubPreview.Host hub(int page) {
        final HubPreview.Host h = new HubPreview.Host(page);
        h.settle();
        return h;
    }

    // ---- the comparison ---------------------------------------------------------------------------------------------
    static List<Object[]> drawn(MenuView v) {
        // (two seconds: the foot's words fade through on the frame after a change, then settle)
        settle(v);
        settle(v);
        return Nodes.drawn(v, new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB));
    }

    /** a and b drawn the same: the same texts and shapes in the same order, each within 1 px; the first difference */
    static String same(List<Object[]> a, List<Object[]> b) {
        if (a.size() != b.size()) {
            if (Boolean.getBoolean("survive.dump")) {
                for (Object[] o : a) System.out.println("   A " + o[0] + " " + (o[0].equals("text") ? o[1] + " " + o[2] : Robust.fmt((Rectangle2D) o[1])));
                for (Object[] o : b) System.out.println("   B " + o[0] + " " + (o[0].equals("text") ? o[1] + " " + o[2] : Robust.fmt((Rectangle2D) o[1])));
            }
            return a.size() + " items against " + b.size();
        }
        for (int i = 0; i < a.size(); i++) {
            final Object[] x = a.get(i), y = b.get(i);
            if (!x[0].equals(y[0])) return "item " + i + ": " + x[0] + " against " + y[0];
            if (x[0].equals("text")) {
                final Point2D p = (Point2D) x[2], q = (Point2D) y[2];
                if (!x[1].equals(y[1])) return "item " + i + ": \"" + x[1] + "\" against \"" + y[1] + "\"";
                if (Math.abs(p.getX() - q.getX()) > 1 || Math.abs(p.getY() - q.getY()) > 1 || Math.abs((Float) x[3] - (Float) y[3]) > 0.5f)
                    return "item " + i + ": \"" + x[1] + "\" at " + p + " size " + x[3] + " against " + q + " size " + y[3];
                if (!x[7].equals(y[7])) return "item " + i + ": \"" + x[1] + "\" color " + Integer.toHexString((Integer) x[7]) + " against " + Integer.toHexString((Integer) y[7]);
            } else {
                final Rectangle2D r = (Rectangle2D) x[1], s = (Rectangle2D) y[1];
                if (Math.abs(r.getMinX() - s.getMinX()) > 1 || Math.abs(r.getMinY() - s.getMinY()) > 1
                        || Math.abs(r.getMaxX() - s.getMaxX()) > 1 || Math.abs(r.getMaxY() - s.getMaxY()) > 1)
                    return "item " + i + ": a shape at " + Robust.fmt(r) + " against " + Robust.fmt(s);
                if (!x[3].equals(y[3])) return "item " + i + ": a shape's color " + Integer.toHexString((Integer) x[3]) + " against " + Integer.toHexString((Integer) y[3]);
            }
        }
        compared += a.size();
        return null;
    }

    // ---- process death ------------------------------------------------------------------------------------------------
    static void processDeath() {
        // the menu: the Device tab scrolled down, the focus on its 12th row
        final MenuView a = menu(2);
        keys(a, KeyEvent.KEYCODE_DPAD_DOWN, 12);
        final int[] st = a.saveState();
        check(st.length <= 4, "process death: the menu's state is a few ints (" + st.length + ")");
        final MenuView b = menu(0);
        b.restoreState(st);
        check(java.util.Arrays.equals(b.saveState(), st), "process death: the menu's tab, focus and scroll back " + java.util.Arrays.toString(b.saveState()));
        final List<Object[]> da = drawn(a), db = drawn(b);
        String d = same(da, db);
        check(d == null, "process death: the menu made again from its state is drawn the same (" + d + ")");
        // (control: a fresh menu without the state is not)
        check(same(drawn(a), drawn(menu(0))) != null, "process death: control: a fresh menu without its state differs");

        // the hub: Controller, scrolled; Help on its third tab; the list of pages, the focus moved
        final int[][] cases = { { HubModel.CONTROLLER, 7 }, { HubModel.HELP, -2 }, { HubModel.HUB, 3 }, { HubModel.ABOUT, 4 } };
        for (int[] c : cases) {
            final HubPreview.Host h = hub(c[0]);
            if (c[1] > 0) h.keys(KeyEvent.KEYCODE_DPAD_DOWN, c[1]);
            else h.keys(KeyEvent.KEYCODE_BUTTON_R1, -c[1]);
            final int[] ms = h.model.saveState(), vs = h.v.saveState();
            final HubPreview.Host g = hub(HubModel.HUB);
            g.model.restoreState(ms);
            g.v.restoreState(vs);
            g.settle();
            check(g.model.page() == h.model.page(), "process death: the hub's page " + c[0] + " back (" + g.model.page() + ")");
            check(java.util.Arrays.equals(g.v.saveState(), vs), "process death: page " + c[0] + "'s tab, focus and scroll back "
                + java.util.Arrays.toString(g.v.saveState()) + " " + java.util.Arrays.toString(vs));
            d = same(drawn(h.v), drawn(g.v));
            check(d == null, "process death: the hub on page " + c[0] + " made again is drawn the same (" + d + ")");
        }
    }

    // ---- configuration changes in place -----------------------------------------------------------------------------
    interface Change { void apply(); void undo(); }

    static void change(String name, Change ch, boolean words) {
        // the menu: changed in place, against a fresh one made in the new configuration from the old one's state
        MenuView a = menu(2);
        keys(a, KeyEvent.KEYCODE_DPAD_DOWN, 6);
        final int[] before = a.saveState();
        final MenuView control = menu(2);
        keys(control, KeyEvent.KEYCODE_DPAD_DOWN, 6);
        final PadArt none = null;
        ch.apply();
        try {
            // (as Menu does on a configuration change: the rows again in a new language, then the view configured)
            if (words) { a.setModel(Preview.tabs(), Preview.model()); a.setStats(Preview.stats()); }
            a.setHighContrast(Preview.highContrast);
            a.configure(density, Preview.fontScale, Preview.theme != null ? Preview.theme : Theme17.fallback());
            // (the tab and the focus kept; the list's place follows the new sizes, the focused row in view)
            check(a.saveState()[0] == before[0] && a.saveState()[1] == before[1], name + ": the menu's tab and focus kept " + java.util.Arrays.toString(a.saveState()));
            final MenuView b = menu(0);
            b.restoreState(a.saveState());
            // (round 8) the window's name a screen reader says is in the new language too, as a new menu's is
            check(String.valueOf(b.getAccessibilityPaneTitle()).equals(String.valueOf(a.getAccessibilityPaneTitle())),
                name + ": the menu's pane title in the new words (\"" + a.getAccessibilityPaneTitle() + "\" against \"" + b.getAccessibilityPaneTitle() + "\")");
            String d = same(drawn(a), drawn(b));
            check(d == null, name + ": the menu changed in place is drawn as one made in the new configuration (" + d + ")");
            // (control: the words and colors as Menu would set them, but not configured: the check sees the old sizes)
            if (words) { control.setModel(Preview.tabs(), Preview.model()); control.setStats(Preview.stats()); }
            control.setTheme(Preview.theme != null ? Preview.theme : Theme17.fallback());
            control.setHighContrast(Preview.highContrast);
            control.restoreState(a.saveState());
            // (the sizes: a font scale or a display size changed; words and colors alone come with setModel and setTheme)
            if (name.startsWith("font scale") || name.startsWith("density"))
                check(same(drawn(control), drawn(b)) != null, name + ": control: a menu not configured is not drawn as a new one");

            // the hub on Controller (its pad drawing beside the rows) and on Help
            for (int page : new int[] { HubModel.CONTROLLER, HubModel.HELP }) {
                ch.undo();
                final HubPreview.Host h = hub(page);
                h.keys(KeyEvent.KEYCODE_DPAD_DOWN, 3);
                final int[] ms = h.model.saveState(), vs = h.v.saveState();
                final WeakReference<Object> oldArt = new WeakReference<>(art(h.v));
                ch.apply();
                // (as HubActivity.onConfigurationChanged)
                h.v.setHub(HubModel.footer(), HubModel.footerKeys(), HubModel.footerHelp());
                h.v.setHighContrast(Preview.highContrast);
                h.v.configure(density, Preview.fontScale, Preview.theme != null ? Preview.theme : Theme17.fallback());
                h.model.reconfigure();
                h.settle();
                check(h.model.page() == page && java.util.Arrays.equals(h.model.saveState(), ms), name + ": the hub's page " + page + " kept");
                final HubPreview.Host g = hub(HubModel.HUB);
                check(h.v.saveState()[0] == vs[0] && h.v.saveState()[1] == vs[1], name + ": the hub's tab and focus kept on page " + page
                    + " " + java.util.Arrays.toString(h.v.saveState()) + " " + java.util.Arrays.toString(vs));
                g.model.restoreState(ms);
                g.v.restoreState(h.v.saveState());
                g.settle();
                d = same(drawn(h.v), drawn(g.v));
                check(d == null, name + ": the hub on page " + page + " changed in place is drawn as one made new (" + d + ")");
                // nothing kept from before: the old drawing is let go
                for (int i = 0; i < 5 && oldArt.get() != null; i++) { System.gc(); try { Thread.sleep(20); } catch (InterruptedException e) { break; } }
                check(oldArt.get() == null, name + ": the old pad drawing is let go");
            }
        } finally {
            ch.undo();
        }
    }

    static Object art(MenuView v) {
        try {
            final java.lang.reflect.Field f = MenuView.class.getDeclaredField("art");
            f.setAccessible(true);
            return f.get(v);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    static void changes() {
        change("font scale 1 to 1.3", new Change() {
            public void apply() { Preview.fontScale = 1.3f; }
            public void undo() { Preview.fontScale = 1f; }
        }, false);
        change("language English to German", new Change() {
            public void apply() { HostStr.use("de"); }
            public void undo() { HostStr.en(); }
        }, true);
        change("language and direction English to Arabic", new Change() {
            public void apply() { HostStr.use("ar"); }
            public void undo() { HostStr.en(); }
        }, true);
        change("density 2 to 2.5 (display size)", new Change() {
            public void apply() { density = 2.5f; HubPreview.density = 2.5f; }
            public void undo() { density = 2f; HubPreview.density = 2f; }
        }, false);
        change("high contrast", new Change() {
            public void apply() { Preview.highContrast = true; }
            public void undo() { Preview.highContrast = false; }
        }, false);
        change("palette", new Change() {
            public void apply() { Preview.theme = new Theme17(Films.BLUE); }
            public void undo() { Preview.theme = null; }
        }, false);
    }

    /** 200 changes back and forth: the heap after them is what it was (nothing kept per change) */
    static void noLeak() {
        final HubPreview.Host h = hub(HubModel.HELP);
        final Runtime rt = Runtime.getRuntime();
        for (int pass = 0; pass < 2; pass++) {
            long start = 0;
            for (int i = 0; i < 200; i++) {
                if (i == 20) { System.gc(); start = rt.totalMemory() - rt.freeMemory(); }
                Preview.fontScale = i % 2 == 0 ? 1.3f : 1f;
                h.v.configure(density, Preview.fontScale, Theme17.fallback());
                h.model.reconfigure();
                h.settle();
            }
            Preview.fontScale = 1f;
            System.gc();
            final long grew = rt.totalMemory() - rt.freeMemory() - start;
            if (pass == 1) {
                System.out.println("configuration changes: 180 in place, the heap " + (grew >= 0 ? "grew " : "shrank ") + Math.abs(grew) / 1024 + " KB");
                check(grew < 2 * 1024 * 1024, "180 configuration changes keep nothing (the heap grew " + grew / 1024 + " KB)");
            }
        }
    }

    public static void main(String[] a) throws Exception {
        SystemClock.now = 1_000_000;
        Fonts.install();
        processDeath();
        changes();
        noLeak();
        HostStr.onUse = null;
        HostStr.en();
        System.out.println("survive: " + compared + " drawn items compared");
        System.out.println("survive: " + checks + " checks, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
