package org.hypnos.launcher;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.wifi.WifiManager;
import android.provider.Settings;
import android.util.Log;

/**
 * The quick settings' Android side (docs/gaming-lineage/launcher.md, "Notifications, quick settings and the player"):
 * each setting read and changed where the system lets the launcher (a system app on a HypnOS image: Wi-Fi, airplane
 * mode with NETWORK_SETTINGS, brightness and rotation with WRITE_SETTINGS, the media volume, Bluetooth with
 * BLUETOOTH_CONNECT, granted at first boot by default-permissions, and BLUETOOTH_PRIVILEGED), else Android's own page
 * for it opened on the top screen and the bottom screen says so (R.string.bottom_setting_failed). A setting the device has none of (no Bluetooth, no accelerometer) reads
 * Shade.NONE. Every call is caught: a refusal is a page opened, never a crash.
 */
final class Quick {
    private static final String TAG = "HypnosQuick";	// (not shown: a name for the system, a log or a check)

    private Quick() { }

    /** a switch's state now: Shade.ON, OFF, or NONE (not here, or not readable) */
    static int state(Context c, int q) {
        try {
            switch (q) {
                case Shade.Q_WIFI: {
                    WifiManager w = c.getSystemService(WifiManager.class);
                    if (w == null) return Shade.NONE;
                    int s = w.getWifiState();
                    return s == WifiManager.WIFI_STATE_ENABLED || s == WifiManager.WIFI_STATE_ENABLING ? Shade.ON : Shade.OFF;
                }
                case Shade.Q_BT:
                    // (Settings.Global's word, which needs no Bluetooth permission; no adapter: none here)
                    if (bt(c) == null) return Shade.NONE;
                    return Settings.Global.getInt(c.getContentResolver(), Settings.Global.BLUETOOTH_ON, 0) != 0 ? Shade.ON : Shade.OFF;
                case Shade.Q_AIRPLANE:
                    return Settings.Global.getInt(c.getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) != 0 ? Shade.ON : Shade.OFF;
                case Shade.Q_ROTATE:
                    if (!rotates(c)) return Shade.NONE;
                    return Settings.System.getInt(c.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0) != 0 ? Shade.ON : Shade.OFF;
                default:
                    return Shade.NONE;
            }
        } catch (RuntimeException e) {
            // (a SecurityException without BLUETOOTH_CONNECT, a missing setting: shown as "In Settings")
            Log.w(TAG, "read " + q + ": " + e);
            return Shade.NONE;
        }
    }

    /** whether the screen turns (an accelerometer): Auto-rotate means something */
    static boolean rotates(Context c) {
        try { return c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_SENSOR_ACCELEROMETER); }
        catch (RuntimeException e) { return false; }
    }

    private static BluetoothAdapter bt(Context c) {
        BluetoothManager m = c.getSystemService(BluetoothManager.class);
        return m == null ? null : m.getAdapter();
    }

    /**
     * A switch flipped to on (true) or off. true: the system took it (its state follows in a moment, read again);
     * false: refused here, Android's page for it opened on the top screen instead.
     */
    @SuppressWarnings("deprecation")
    static boolean flip(Context c, int q, boolean on) {
        boolean done = false;
        try {
            switch (q) {
                case Shade.Q_WIFI: {
                    WifiManager w = c.getSystemService(WifiManager.class);
                    done = w != null && w.setWifiEnabled(on);
                    break;
                }
                case Shade.Q_BT: {
                    BluetoothAdapter a = bt(c);
                    done = a != null && (on ? a.enable() : a.disable());
                    break;
                }
                case Shade.Q_AIRPLANE: {
                    // (ConnectivityManager.setAirplaneMode: a system API, NETWORK_SETTINGS or NETWORK_AIRPLANE_MODE)
                    ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
                    ConnectivityManager.class.getMethod("setAirplaneMode", boolean.class).invoke(cm, on);
                    done = true;
                    break;
                }
                case Shade.Q_ROTATE:
                    done = Settings.System.canWrite(c) && Settings.System.putInt(c.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, on ? 1 : 0);
                    break;
                default:
                    break;
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Log.w(TAG, "flip " + q + ": " + e);
            done = false;
        }
        if (!done) page(c, q);
        return done;
    }

    // ---- the sliders ------------------------------------------------------------------------------------------------
    /** the screen's brightness (0..255, Settings.System's), -1 unreadable */
    static int brightness(Context c) {
        try { return Settings.System.getInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS); }
        catch (Settings.SettingNotFoundException | RuntimeException e) { return -1; }
    }

    /** the brightness set (0..255; adaptive brightness's own level then moves from it); false: refused */
    static boolean brightness(Context c, int v) {
        try {
            if (!Settings.System.canWrite(c)) return false;
            ContentResolver r = c.getContentResolver();
            return Settings.System.putInt(r, Settings.System.SCREEN_BRIGHTNESS, Math.max(1, Math.min(255, v)));
        } catch (RuntimeException e) {
            Log.w(TAG, "brightness: " + e);
            return false;
        }
    }

    /** the media volume and its most (AudioManager, STREAM_MUSIC: what games and players use); {-1, 1}: unreadable */
    static int[] volume(Context c) {
        try {
            AudioManager a = c.getSystemService(AudioManager.class);
            return new int[] { a.getStreamVolume(AudioManager.STREAM_MUSIC), a.getStreamMaxVolume(AudioManager.STREAM_MUSIC) };
        } catch (RuntimeException e) {
            return new int[] { -1, 1 };
        }
    }

    /** the media volume set, quietly (no system panel over the game); false: refused (a fixed volume, Do Not Disturb) */
    static boolean volume(Context c, int v) {
        try {
            AudioManager a = c.getSystemService(AudioManager.class);
            if (a.isVolumeFixed()) return false;
            a.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0);
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "volume: " + e);
            return false;
        }
    }

    /** Android's own page for setting q, on the top screen (the game's screen, where Settings belongs) */
    static boolean page(Context c, int q) {
        String a;
        switch (q) {
            case Shade.Q_WIFI: a = Settings.ACTION_WIFI_SETTINGS; break;
            case Shade.Q_BT: a = Settings.ACTION_BLUETOOTH_SETTINGS; break;
            case Shade.Q_AIRPLANE: a = Settings.ACTION_AIRPLANE_MODE_SETTINGS; break;
            case Shade.Q_BRIGHT: case Shade.Q_ROTATE: a = Settings.ACTION_DISPLAY_SETTINGS; break;
            case Shade.Q_VOLUME: a = Settings.ACTION_SOUND_SETTINGS; break;
            default: a = Settings.ACTION_SETTINGS;
        }
        return Notices.start(c, new Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
