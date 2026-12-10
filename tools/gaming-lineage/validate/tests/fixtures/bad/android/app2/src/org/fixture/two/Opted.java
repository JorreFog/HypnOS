package org.fixture.two;

import android.app.Activity;

/** fixture: opted out in the manifest, on its own activity */
public class Opted extends Activity {
    @Override public void onBackPressed() { finish(); }
}
