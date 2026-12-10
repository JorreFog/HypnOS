package org.hypnos.fixture;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;

// fixture: registerReceiver without a RECEIVER_ flag (line 12), and one with it (fine)
public class Boot extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        c.getApplicationContext().registerReceiver(this, new IntentFilter("org.hypnos.fixture.PING"));
        c.getApplicationContext().registerReceiver(this, new IntentFilter("org.hypnos.fixture.PONG"),
                Context.RECEIVER_NOT_EXPORTED);
    }
}
