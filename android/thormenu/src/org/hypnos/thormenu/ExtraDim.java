package org.hypnos.thormenu;

/**
 * Extra dim (Android's "reduce bright colors", Settings > Accessibility > Extra dim) in the Thor menu: the rules, pure
 * Java (tests/host). The panels' flicker at low brightness comes from their backlight's PWM: the lower the
 * brightness, the longer the dark part of each pulse. Extra dim darkens the picture itself instead (a color matrix
 * SurfaceFlinger applies to the whole picture: ColorDisplayService's ReduceBrightColorsTintController), so a player who
 * keeps the brightness higher and adds Extra dim gets as dark a screen with the panel's pulses shorter. A true DC
 * dimming mode (the backlight's current lowered instead of its duty) is the panel driver's, not Android's: not here.
 *
 * Where it lives: Settings.Secure's reduce_bright_colors_activated (0/1) and reduce_bright_colors_level (0-100, the
 * strength: higher is darker), which ColorDisplayService watches and applies at once; with
 * reduce_bright_colors_persist_across_reboots 1 it is still on after a reboot (Android turns it off at boot
 * otherwise). The menu's third choice, Auto, is HypnOS's: Extra dim on while the screen the game is on is under
 * AUTO_BELOW of its brightness, off again from AUTO_ABOVE (Controls watches the brightness: DisplayManager's
 * brightness events), kept in ThorMenu's own settings.
 */
final class ExtraDim {
    private ExtraDim() { }

    // Settings.Secure's names (hidden constants: frameworks/base core/java/android/provider/Settings.java)
    static final String ACTIVATED = "reduce_bright_colors_activated", LEVEL = "reduce_bright_colors_level",
        PERSIST = "reduce_bright_colors_persist_across_reboots";
    // the framework's limits and default (config.xml; Resources.getSystem, read once: Controls.extraDimConfig)
    static final String CONFIG_AVAILABLE = "config_reduceBrightColorsAvailable", CONFIG_MIN = "config_reduceBrightColorsStrengthMin",
        CONFIG_MAX = "config_reduceBrightColorsStrengthMax", CONFIG_DEFAULT = "config_reduceBrightColorsStrengthDefault";

    /** the row's choices */
    static final int OFF = 0, ON = 1, AUTO = 2;
    static final int[] LABELS = { R.string.value_off, R.string.value_on, R.string.extra_dim_auto };
    /** ThorMenu's own setting (device protected): Auto chosen */
    static final String PREF_AUTO = "extra_dim_auto";

    /** Auto: on under this brightness (0..1), off again from AUTO_ABOVE (the gap keeps a slider dragged across it calm) */
    static final float AUTO_BELOW = 0.20f, AUTO_ABOVE = 0.25f;

    /** the strength slider's fraction (0..1) as the level Android keeps, within the framework's limits */
    static int level(float fraction, int min, int max) {
        final float f = Math.max(0f, Math.min(1f, fraction));
        return Math.round(min + f * (max - min));
    }

    /** a level as the slider's fraction */
    static float fraction(int level, int min, int max) {
        if (max <= min) return 0f;
        return Math.max(0f, Math.min(1f, (level - min) / (float) (max - min)));
    }

    /** the row's choice from what Android and ThorMenu keep */
    static int mode(boolean auto, boolean activated) { return auto ? AUTO : activated ? ON : OFF; }

    /**
     * Auto: whether Extra dim should be on at this brightness (0..1; < 0 unknown: as it is), given whether it is on now.
     */
    static boolean autoOn(float brightness, boolean on) {
        if (brightness < 0) return on;
        return on ? brightness < AUTO_ABOVE : brightness < AUTO_BELOW;
    }

    /**
     * The brightness Auto follows: the top screen's (where the game is) while it is lit, else the bottom's (only the
     * bottom screen on); -1: neither known.
     */
    static float watched(float top, float bottom) { return top >= 0 ? top : bottom; }

    /**
     * What a choice writes: { activated (0/1), persist (0/1) }. On and Auto keep it through a reboot (Auto's own state
     * is put back by ThorMenu at its start); Off leaves Android's default (off at boot).
     */
    static int[] write(int mode, float brightness, boolean onNow) {
        if (mode == OFF) return new int[] { 0, 0 };
        if (mode == ON) return new int[] { 1, 1 };
        return new int[] { autoOn(brightness, onNow) ? 1 : 0, 1 };
    }
}
