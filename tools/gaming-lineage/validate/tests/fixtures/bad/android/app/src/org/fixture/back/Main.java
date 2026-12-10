package org.fixture.back;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;

/** fixture: Back handled the old way only, and receivers registered with and without an export flag */
public class Main extends Activity {
    private final BroadcastReceiver r = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { }
    };

    @Override protected void onStart() {
        super.onStart();
        // registerReceiver(r, new IntentFilter("in.a.comment"));   (a comment: not a call)
        registerReceiver(r, new IntentFilter("org.fixture.NO_FLAG"));
        registerReceiver(r, new IntentFilter("org.fixture.FLAGGED"), Context.RECEIVER_NOT_EXPORTED);
        registerReceiver(r, new IntentFilter("org.fixture.FLAGGED_TOO"), null, null, flags());
    }

    private static int flags() { return Context.RECEIVER_EXPORTED; }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() { }
}
