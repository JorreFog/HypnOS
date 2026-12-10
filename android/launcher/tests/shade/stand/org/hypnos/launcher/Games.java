package org.hypnos.launcher;

/** ShadeLifeTest's stand-in: only what Notices starts with */
final class Games {
    static android.app.ActivityOptions on(int displayId) { return android.app.ActivityOptions.makeBasic().setLaunchDisplayId(displayId); }
    private Games() { }
}
