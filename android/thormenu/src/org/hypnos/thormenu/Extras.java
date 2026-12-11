package org.hypnos.thormenu;

import android.content.Intent;

/**
 * Extras another app sent to an exported component (HubActivity). A malformed bundle throws as it is unparcelled, and
 * a throw there would crash the persistent process: any app could then push ThorMenu into safe mode. Read here, a bad
 * extra is the default (the hub opens on its first page) and a line under ThorMenuCrash.
 */
final class Extras {
    private Extras() {}

    static String string(Intent i, String key) {
        try { return i.getStringExtra(key); } catch (RuntimeException e) { Crash.caught("another app's intent", e); return null; }
    }

    static boolean flag(Intent i, String key) {
        try { return i.getBooleanExtra(key, false); } catch (RuntimeException e) { Crash.caught("another app's intent", e); return false; }
    }
}
