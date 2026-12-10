package android.media;

public class MediaMetadata {
    public static final String METADATA_KEY_TITLE = "title", METADATA_KEY_ARTIST = "artist";
    final String title;
    public MediaMetadata(String title) { this.title = title; }
    public CharSequence getText(String k) { return k.equals(METADATA_KEY_TITLE) ? title : null; }
}
