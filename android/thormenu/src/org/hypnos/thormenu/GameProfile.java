package org.hypnos.thormenu;

import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * A game's profile as ThorMenu sees it (round 10, docs/gaming-lineage/thormenu.md "Per-game profiles"): two halves,
 * one store each.
 *
 *   hypnos-hwd's (PROFILE SET, android/gaming/profiles)   perf, gpuboost, fan, fps (and system, dnd)
 *   ThorMenu's own (Profiles' store, keyed by package)     dim (Extra dim), hud (the in-game strip's mode), the
 *                                                          button remaps (remap, abxy, dpad: PAD REMAP's words)
 *
 * hwd decides which game's profile holds and tells ThorMenu ("EVENT profile <pkg> ..."); ThorMenu then applies its
 * half for that package too, and gives the owner's own values back at "EVENT profile none". "Save for this game"
 * always writes hwd's half (the performance mode at least), so every saved game has a profile hwd knows.
 *
 * Pure Java: the lines sent, the words kept and the summaries are tested on the host (tests/host HostTests).
 */
final class GameProfile {
    private GameProfile() { }

    // ---- ThorMenu's half: its keys and their words ------------------------------------------------------------------
    static final String DIM = "dim", HUD = "hud", REMAP = "remap", ABXY = "abxy", DPAD = "dpad";
    /** PROFILE SET's word that takes a key out */
    static final String UNSET = "default";
    /** Extra dim's words, by ExtraDim's OFF/ON/AUTO */
    static final String[] DIM_WORDS = { "off", "on", "auto" };
    /** the strip's words, by HudModel's OFF/BASIC/FULL */
    static final String[] HUD_WORDS = { "off", "basic", "full" };

    /** the store's text ("dim=on hud=full remap=304:305"): key=value words, sorted (the same keys give the same text) */
    static String format(Map<String, String> keys) {
        final StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : new TreeMap<>(keys).entrySet()) {
            final String v = e.getValue();
            if (v == null || v.isEmpty() || v.indexOf(' ') >= 0 || e.getKey().indexOf('=') >= 0) continue;
            b.append(b.length() > 0 ? " " : "").append(e.getKey()).append('=').append(v);
        }
        return b.toString();
    }

    /** the store's text read back (anything that isn't a key=value word is left out: a damaged entry is no crash) */
    static Map<String, String> parse(String text) { return Options.kv(text); }

    /** a word's index in words, or -1 */
    static int index(String[] words, String w) {
        if (w == null) return -1;
        for (int i = 0; i < words.length; i++) if (words[i].equals(w)) return i;
        return -1;
    }

    /** Extra dim as the profile sets it (ExtraDim.OFF/ON/AUTO), or -1: not set */
    static int dim(Map<String, String> keys) { return index(DIM_WORDS, keys.get(DIM)); }
    /** the strip's mode as the profile sets it (HudModel.OFF/BASIC/FULL), or -1: not set */
    static int hud(Map<String, String> keys) { return index(HUD_WORDS, keys.get(HUD)); }
    /** the profile has its own button remaps */
    static boolean hasButtons(Map<String, String> keys) { return keys.containsKey(REMAP); }

    /**
     * The button remaps out of a "PAD REMAP" answer (or a profile's keys): the remap list, the A/B X/Y swap and the
     * d-pad, each with its "nothing" word where it isn't there, so putting them back undoes a game's.
     */
    static Map<String, String> buttons(Map<String, String> remap) {
        final Map<String, String> b = new HashMap<>();
        final String rm = remap.get(REMAP), dp = remap.get(DPAD);
        b.put(REMAP, rm == null || rm.isEmpty() ? "none" : rm);
        b.put(ABXY, "1".equals(remap.get(ABXY)) ? "1" : "0");
        b.put(DPAD, dp == null || dp.isEmpty() ? "none" : dp);
        return b;
    }

    /** the line that puts a set of button remaps on the pad (hwd's remap layer) */
    static String buttonsLine(Map<String, String> keys) {
        final Map<String, String> b = buttons(keys);
        return "PAD REMAP SET remap=" + b.get(REMAP) + " abxy=" + b.get(ABXY) + " dpad=" + b.get(DPAD);
    }

    /** how many buttons a set remaps (the A/B X/Y swap counts as one change, the d-pad as one) */
    static int buttonChanges(Map<String, String> keys) {
        final Map<String, String> b = buttons(keys);
        return Remap.count(b.get(REMAP)) + ("1".equals(b.get(ABXY)) ? 1 : 0) + ("none".equals(b.get(DPAD)) ? 0 : 1);
    }

    /** ThorMenu's half as "Save for this game" keeps it: Extra dim and the strip's mode (-1: not known, left out),
     *  the button remaps (null: hwd's remap layer didn't answer, left out) */
    static Map<String, String> menuKeys(int dim, int hud, Map<String, String> padRemap) {
        final Map<String, String> m = new HashMap<>();
        if (dim >= 0 && dim < DIM_WORDS.length) m.put(DIM, DIM_WORDS[dim]);
        if (hud >= 0 && hud < HUD_WORDS.length) m.put(HUD, HUD_WORDS[hud]);
        if (padRemap != null) m.putAll(buttons(padRemap));
        return m;
    }

    // ---- hwd's half ----------------------------------------------------------------------------------------------------
    /**
     * "Save for this game"'s line to hypnos-hwd: the performance mode (Options.PERF's index, with its GPU boost), the
     * fan (Options.FAN's), the top screen's refresh rate (Hz). A value not known (-1) is left out, so it stays as the
     * owner has it; null when nothing is known (nothing to save: the menu says it didn't save).
     */
    static String saveLine(String pkg, int perf, int fan, int hz) {
        final StringBuilder b = new StringBuilder();
        if (perf >= 0 && perf < Options.PERF.length)
            b.append(" perf=").append(Options.PERF[perf].value).append(" gpuboost=").append(Options.PERF[perf].extra ? "on" : "off");
        if (fan >= 0 && fan < Options.FAN.length) b.append(" fan=").append(Options.FAN[fan].value);
        if (hz >= 30 && hz <= 144) b.append(" fps=").append(hz);
        return b.length() == 0 ? null : "PROFILE SET " + pkg + b;
    }

    /** the performance key as a PROFILE SET's words: a choice (Options.PERF's index) or -1, "not set" */
    static String perfWords(int perf) {
        if (perf < 0 || perf >= Options.PERF.length) return "perf=" + UNSET + " gpuboost=" + UNSET;
        return "perf=" + Options.PERF[perf].value + " gpuboost=" + (Options.PERF[perf].extra ? "on" : "off");
    }

    /** hwd's perf (and gpuboost) as an index of Options.PERF, or -1 (not set; "steady", a word with no row, as
     *  Standard: both run the full range) */
    static int perf(Map<String, String> hwd) {
        final String p = hwd.get("perf");
        if (p == null) return -1;
        if ("superdrastic".equals(p) || ("performance".equals(p) && "on".equals(hwd.get("gpuboost")))) return Options.indexOf(Options.PERF, "superdrastic");
        final int i = Options.indexOf(Options.PERF, p);
        return i >= 0 ? i : Options.indexOf(Options.PERF, "balanced");
    }

    /** hwd's fan as an index of Options.FAN, or -1 (not set; a word the menu has no row for, "moderate", as Auto) */
    static int fan(Map<String, String> hwd) {
        final String f = hwd.get("fan");
        if (f == null) return -1;
        final int i = Options.indexOf(Options.FAN, f);
        return i >= 0 ? i : Options.indexOf(Options.FAN, "stock");
    }

    /** the refresh rate the profile holds (Hz), or -1 */
    static int fps(Map<String, String> hwd) {
        try {
            final int n = Integer.parseInt(hwd.get("fps"));
            return n >= 30 && n <= 144 ? n : -1;
        } catch (RuntimeException e) {
            return -1;
        }
    }

    /** one key of a "PROFILE GET" answer or of an event, everything else left out: the hwd keys a profile has */
    static Map<String, String> hwdKeys(Map<String, String> kv) {
        final Map<String, String> m = new HashMap<>();
        for (String k : new String[] { "perf", "gpuboost", "fan", "system", "fps", "dnd" }) if (kv.containsKey(k)) m.put(k, kv.get(k));
        return m;
    }
}
