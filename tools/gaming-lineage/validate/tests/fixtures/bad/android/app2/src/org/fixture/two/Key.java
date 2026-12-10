package org.fixture.two;

import android.app.Activity;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

/** fixture: Back as a callback for any activity (register in onCreate) */
final class Key {
    static OnBackInvokedCallback register(Activity a) {
        OnBackInvokedCallback c = a::onBackPressed;
        a.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, c);
        return c;
    }
}
