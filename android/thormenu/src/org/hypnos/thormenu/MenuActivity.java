package org.hypnos.thormenu;

import android.app.Activity;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.WindowManager;

/**
 * The menu on a screen the game isn't on (Menu's javadoc says when): a translucent activity in a task of its own on
 * that display. Its window is the menu view; it adds nothing else (no action bar, no layout file). It is never kept:
 * once it stops being shown (another app over it, the screen off) it finishes, so it can't be found later in a
 * half-alive state.
 */
public final class MenuActivity extends Activity {
    private MenuView view;
    private boolean quiet;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED);
        // the window itself never animates (the theme has no window animations, it is started with
        // FLAG_ACTIVITY_NO_ANIMATION): MenuView draws the entrance and the exit on springs, so nothing moves twice
        overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0);
        overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0);
        Menu m = App.menu();
        if (m == null) { finish(); return; } // (only Menu starts this activity; restored after it failed to start: gone)
        view = new MenuView(this, m, Palette.read(this));
        setContentView(view);
        view.requestFocus();
        m.attached(this, view);
        // (made again after a process death, or by a configuration change the manifest doesn't take in place: the
        // tab, the focus and the list's place as they were)
        if (state != null) view.restoreState(state.getIntArray(STATE));
    }

    private static final String STATE = "menu";

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (view != null) out.putIntArray(STATE, view.saveState());
    }

    /** the font size, the display size, the language, the direction or the colors changed: in place (the manifest's
     *  configChanges), the menu where it was; Menu's own callback has made the rows again in a new language */
    @Override
    public void onConfigurationChanged(android.content.res.Configuration cfg) {
        super.onConfigurationChanged(cfg);
        Lang.apply(this);
        if (view != null) view.configure(getResources().getDisplayMetrics().density, cfg.fontScale, Palette.read(this));
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        // the Thor key itself, where it wasn't taken in system_server (no key handler loaded): as hwd would report it
        final Menu m = App.menu();
        if (m == null || view == null) return super.dispatchKeyEvent(e);
        if (m.thorKey(e)) return true;
        return view.dispatchKeyEvent(e) || super.dispatchKeyEvent(e);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (!isFinishing()) finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        final Menu m = App.menu();
        if (m != null) m.detached(this);
    }

    /** finish without the system's closing animation: MenuView's exit has played already (MenuView.animateOut) */
    void finishQuietly() {
        if (quiet) return;
        quiet = true;
        finish();
        overridePendingTransition(0, 0);
    }
}
