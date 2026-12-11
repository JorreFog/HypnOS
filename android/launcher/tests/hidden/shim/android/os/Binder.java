package android.os;

public class Binder implements IBinder {
    public static final int FIRST_CALL_TRANSACTION = 1, LAST_CALL_TRANSACTION = 0x00ffffff, INTERFACE_TRANSACTION = ('_' << 24) | ('N' << 16) | ('T' << 8) | 'F';
    protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) { return false; }
}
