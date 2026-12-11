package org.hypnos.thormenu;

/**
 * The button guide (HypnOS settings > Help): what each button does at Home, in a game and in the Thor menu. The words
 * are docs/gaming-lineage/structure.md's section 3.2, "The buttons, everywhere", cut to what fits beside a drawing of
 * the pad; a button with no job in a place has no label there. Pure data: the labels are made from the string
 * resources (Str) once per configuration (pages() makes them again when the words change), drawn by PadArt.
 */
final class Guide {
    private Guide() { }

    /** a label beside the drawing: the control it names, the badge's text, what it does, and a second line or "" */
    static final class Label {
        final int control;
        final String key, title, sub;
        final boolean left;

        Label(int control, String key, String title, String sub, boolean left) {
            this.control = control; this.key = key; this.title = title; this.sub = sub; this.left = left;
        }
    }

    static final int[] TABS = { R.string.guide_tab_home, R.string.guide_tab_game, R.string.guide_tab_menu };
    /** what isn't on the drawing, said in the chip under each page's tabs */
    static final int[] NOTE = { R.string.guide_note_home, R.string.guide_note_game, R.string.guide_note_menu };

    // (each side from the top of the pad down, so the lines to the controls don't cross): control, badge, title, sub
    private static final int[][] HOME_L = {
        { PadArt.L2, R.string.btn_l2, R.string.guide_page_back, 0 },
        { PadArt.L1, R.string.btn_l1, R.string.guide_previous_tab, 0 },
        { PadArt.DPAD, R.string.btn_dpad, R.string.guide_move, R.string.guide_by_letter },
        { PadArt.LSTICK, R.string.btn_lstick, R.string.guide_move, 0 },
        { PadArt.SELECT, R.string.btn_select, R.string.guide_other_screen, 0 },
        { PadArt.HOME, R.string.btn_home, R.string.guide_back_to_game, R.string.guide_hold_app_before },
        { PadArt.THOR, R.string.btn_thor, R.string.guide_quick_menu, R.string.guide_hold_screen_off },
    }, HOME_R = {
        { PadArt.R2, R.string.btn_r2, R.string.guide_page_forward, 0 },
        { PadArt.R1, R.string.btn_r1, R.string.guide_next_tab, 0 },
        { PadArt.Y, R.string.btn_y, R.string.guide_favourite, R.string.guide_apps_search },
        { PadArt.X, R.string.btn_x, R.string.guide_details, R.string.guide_pin_close },
        { PadArt.B, R.string.btn_b, R.string.guide_back, 0 },
        { PadArt.A, R.string.btn_a, R.string.guide_play_open, 0 },
        { PadArt.START, R.string.btn_start, R.string.guide_options, R.string.guide_running_close_all },
    }, GAME_L = {
        { PadArt.L2, R.string.btn_l2, R.string.guide_games, 0 },
        { PadArt.L1, R.string.btn_l1, R.string.guide_games, 0 },
        { PadArt.DPAD, R.string.btn_dpad, R.string.guide_games, 0 },
        { PadArt.LSTICK, R.string.btn_lstick, R.string.guide_games, 0 },
        { PadArt.SELECT, R.string.btn_select, R.string.guide_games, 0 },
        { PadArt.HOME, R.string.btn_home, R.string.guide_home, R.string.guide_again_back },
        { PadArt.THOR, R.string.btn_thor, R.string.guide_quick_menu, R.string.guide_hold_screen_off },
    }, GAME_R = {
        { PadArt.R2, R.string.btn_r2, R.string.guide_games, 0 },
        { PadArt.R1, R.string.btn_r1, R.string.guide_games, 0 },
        { PadArt.Y, R.string.btn_y, R.string.guide_games, 0 },
        { PadArt.X, R.string.btn_x, R.string.guide_games, 0 },
        { PadArt.B, R.string.btn_b, R.string.guide_games, 0 },
        { PadArt.A, R.string.btn_a, R.string.guide_games, 0 },
        { PadArt.RSTICK, R.string.btn_rstick, R.string.guide_games, 0 },
        { PadArt.START, R.string.btn_start, R.string.guide_games, 0 },
    }, MENU_L = {
        { PadArt.L1, R.string.btn_l1, R.string.guide_previous_tab, 0 },
        { PadArt.DPAD, R.string.btn_dpad, R.string.guide_up_down_move, R.string.guide_left_right_change },
        { PadArt.LSTICK, R.string.btn_lstick, R.string.guide_as_dpad, 0 },
        { PadArt.HOME, R.string.btn_home, R.string.guide_home, R.string.guide_game_stays },
        { PadArt.THOR, R.string.btn_thor, R.string.guide_close_menu, 0 },
    }, MENU_R = {
        { PadArt.R1, R.string.btn_r1, R.string.guide_next_tab, 0 },
        { PadArt.Y, R.string.btn_y, R.string.guide_screenshot, 0 },
        { PadArt.X, R.string.btn_x, R.string.guide_close_game, R.string.guide_asks_once },
        { PadArt.B, R.string.btn_b, R.string.guide_back_to_game, 0 },
        { PadArt.A, R.string.btn_a, R.string.guide_select_on_off, 0 },
    };
    private static final int[][][][] SIDES = { { HOME_L, HOME_R }, { GAME_L, GAME_R }, { MENU_L, MENU_R } };

    private static Label[][] pages;
    private static int pagesOf = -1;

    /** each page's labels (At Home, In a game, In the Thor menu), in the configuration's language */
    static synchronized Label[][] pages() {
        if (pages != null && pagesOf == Str.generation()) return pages;
        final Label[][] p = new Label[SIDES.length][];
        for (int i = 0; i < SIDES.length; i++) {
            final int[][] l = SIDES[i][0], r = SIDES[i][1];
            p[i] = new Label[l.length + r.length];
            for (int j = 0; j < p[i].length; j++) {
                final boolean left = j < l.length;
                final int[] d = left ? l[j] : r[j - l.length];
                p[i][j] = new Label(d[0], Str.t(d[1]), Str.t(d[2]), d[3] == 0 ? "" : Str.t(d[3]), left);
            }
        }
        pages = p;
        pagesOf = Str.generation();
        return p;
    }

    static String[] tabs() { return Str.all(TABS); }
    static String note(int i) { return Str.t(NOTE[i]); }
}
