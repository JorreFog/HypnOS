package org.fixture.two;

import android.app.Activity;

/** fixture: overrides onBackPressed with no callback and no opt-out (line 7: reported) */
public class Forgot extends Activity {
    @Override public void onBackPressed() { finish(); }
}
