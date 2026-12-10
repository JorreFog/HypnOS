package org.hypnos.thormenu;

import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.KeyEvent;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Round 10's new screens drawn on the host (docs/gaming-lineage/thormenu.md, "Per-game profiles", "Do not disturb",
 * "Battery"): the Quick tab with a game's profile holding (the tag, Do not disturb, Save for this game), the Device
 * tab's Charge limit, the statistics with the time left, HypnOS settings' Game profiles page (a delete asking) and
 * the Updates page's backup rows. Over Preview's made-up game; made-up games' names (FakeHub).
 *
 *   java ... Round10 <dir> [violet|blue]     (-Dstr.mode=ar for right to left)
 */
final class Round10 {
    private Round10() { }

    public static void main(String[] a) throws Exception {
        Fonts.install();
        HostStr.use(System.getProperty("str.mode", "en")); // (with its script's font: Arabic's for -Dstr.mode=ar)
        final String dir = a[0];
        final String pal = a.length > 1 ? a[1] : "violet";
        if (pal.equals("blue")) Preview.theme = new Theme17(Films.BLUE);
        final String tag = pal + (Str.rtl() ? "-rtl" : "");
        new File(dir).mkdirs();
        // the Quick tab: the profile tag, Do not disturb on Auto, Save for this game focused (it says it saved)
        menu(dir, "r10-quick-dnd-" + tag, 0, "dnd");
        menu(dir, "r10-quick-save-" + tag, 0, MenuRows.SAVE);
        // the Device tab: the Charge limit (hwd says charge_limit), at 80%
        menu(dir, "r10-device-charge-limit-" + tag, 2, "chargelimit");
        // HypnOS settings: the Game profiles page, its first game's Performance, then a Delete asking
        HubPreview.Host h = HubPreview.opened(HubModel.PROFILES);
        h.settle();
        Preview.save(Preview.grab(h.v), dir, "r10-hub-profiles-" + tag);
        h.keys(KeyEvent.KEYCODE_DPAD_DOWN, 6);
        h.model.action(h.model.rows().get(6)); // (A on Delete profile, as MenuView's select reaches the model)
        SystemClock.now += 400;
        h.v.hostDraw(new Canvas(null));
        SystemClock.now += 400;
        Preview.save(Preview.grab(h.v), dir, "r10-hub-profiles-delete-asks-" + tag);
        h = HubPreview.opened(HubModel.UPDATES);
        h.keys(KeyEvent.KEYCODE_DPAD_DOWN, 5);
        h.settle();
        Preview.save(Preview.grab(h.v), dir, "r10-hub-backup-" + tag);
    }

    /** the menu on tab, its rows as Menu binds them with a profile holding, focus on the row key, settled */
    static void menu(String dir, String name, int tab, String key) throws Exception {
        SystemClock.now = 1_000_000;
        final List<Row>[] rows = Preview.model();
        final List<Row> q = rows[0], s = rows[2];
        Preview.choose(q, "dnd", 2);
        Preview.choose(q, "hud", 2);
        final Row save = Preview.find(q, MenuRows.SAVE);
        save.valueText = MenuRows.saveValue(true);
        save.help = MenuRows.saveHelp("Dolphin");
        final Row charge = MenuRows.chargeLimit();
        charge.index = 1;
        charge.text();
        int at = 0;
        for (int i = 0; i < s.size(); i++) if (s.get(i).key.equals("bypass")) at = i + 1;
        s.add(at, charge);
        final MenuView v = Preview.view(rows, tab, null);
        v.setTag(MenuRows.profileTag());
        final Map<String, String> m = new HashMap<>();
        m.put("cpu", "23"); m.put("cpu_c", "48"); m.put("gpu", "61"); m.put("mem_used_mb", "5324"); m.put("mem_total_mb", "16384");
        m.put("fan_pct", "40"); m.put("power_mw", "-6800"); m.put("battery", "82"); m.put("left_min", "185");
        v.setStats(MenuRows.statsLine(m));
        SystemClock.now += 1000;
        v.hostDraw(new Canvas(null));
        int idx = 0;
        for (int i = 0; i < rows[tab].size(); i++) if (rows[tab].get(i).key.equals(key)) idx = i;
        for (int i = 0; i < idx; i++) {
            Preview.key(v, KeyEvent.KEYCODE_DPAD_DOWN, 1);
            SystemClock.now += 200;
            v.hostDraw(new Canvas(null));
        }
        SystemClock.now += 1000;
        v.hostDraw(new Canvas(null));
        SystemClock.now += 1000;
        Preview.save(Preview.grab(v), dir, name);
    }
}
