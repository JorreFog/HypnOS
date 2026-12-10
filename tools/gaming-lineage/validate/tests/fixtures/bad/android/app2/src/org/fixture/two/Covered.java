package org.fixture.two;

import android.app.Activity;
import android.os.Bundle;

/** fixture: covered, through Key */
public class Covered extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Key.register(this);
    }

    @Override public void onBackPressed() { finish(); }
}
