package org.hypnos.launcher;

/**
 * What the first run listens to, and when (FirstRunActivity; docs/gaming-lineage/firstrun.md, "Told, not polled"). The
 * pages used to ask every 1.5 s for Wi-Fi's state and the card's while their page was in front; now the system tells
 * them: Wi-Fi's on and off (its broadcast) and a network joined or lost (ConnectivityManager's callback) on the Wi-Fi
 * page, each volume's state (StorageManager's callback) on the storage page, each read once as the page comes. Only
 * the networks in reach are still asked for, every SCAN_MS while the Wi-Fi page shows with Wi-Fi on: a scan is the
 * system's to start and nothing says when one would find a new network (Settings' own Wi-Fi list scans every 10 s); a
 * join that never ends is ended by one timer (FirstRun.JOIN_TIMEOUT_MS), not by a poll.
 *
 * Plain Java (no Android): the activity is the Sink, and the host checks that what is registered is always let go
 * (FirstRunTest: the pages, pause and resume, the end, the activity gone: nothing left registered).
 */
final class FirstRunWatch {
    /** the activity's registrations (each told on or off once per change, never twice the same way) */
    interface Sink {
        /** Wi-Fi's state broadcast and the network callback, and Wi-Fi read once on */
        void wifi(boolean listen);
        /** the volumes' callback, and the card read once on */
        void storage(boolean listen);
        /** a scan now and every SCAN_MS (off: the timer stopped) */
        void scans(boolean on);
    }

    /** how often the networks in reach are asked for (ms), as Settings' Wi-Fi list does */
    static final long SCAN_MS = 10_000;

    private final Sink sink;
    private boolean wifi, storage, scans;

    FirstRunWatch(Sink sink) { this.sink = sink; }

    /**
     * What should be heard now: page (FirstRun.WIFI, FirstRun.STORAGE, any other), the pages in front (resumed), the
     * first run over, Wi-Fi on (scans only then).
     */
    void set(int page, boolean resumed, boolean finished, boolean wifiOn) {
        boolean live = resumed && !finished;
        boolean w = live && page == FirstRun.WIFI, s = live && page == FirstRun.STORAGE, sc = w && wifiOn;
        if (sc != scans && !sc) sink.scans(scans = false);
        if (w != wifi) sink.wifi(wifi = w);
        if (s != storage) sink.storage(storage = s);
        if (sc != scans) sink.scans(scans = true);
    }

    /** everything let go (the activity destroyed) */
    void stop() { set(-1, false, true, false); }

    /** how many of the three are held now (the checks count) */
    int held() { return (wifi ? 1 : 0) + (storage ? 1 : 0) + (scans ? 1 : 0); }
}
