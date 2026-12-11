package org.hypnos.thormenu;

/**
 * Where words too long for their room are cut (MenuView draws an ellipsis there). Pure Java: tested on the host.
 */
final class Fit {
    private Fit() { }

    /**
     * A cut before index end of s, made safe and tidy: never inside a character (a surrogate pair: an emoji, a rare
     * script; nor before a combining mark), at the last space instead when that keeps at least WORD of it (a cut word
     * reads worse than a shorter line), and without the spaces or separators it would leave hanging before the
     * ellipsis. A German word with no space is cut at a letter. s.length() if end reaches it.
     */
    static int safeEnd(CharSequence s, int end) {
        final int n = s.length();
        if (end >= n) return n;
        if (end <= 0) return 0;
        end = charStart(s, end);
        for (int k = end; k > 0; k--) {
            if (s.charAt(k) == ' ' && k >= end * WORD) { end = k; break; }
            if (k < end * WORD) break;
        }
        while (end > 0 && hangs(s.charAt(end - 1))) end--;
        return charStart(s, end);
    }

    /** how much of the cut a word boundary must keep */
    static final float WORD = 0.6f;

    /** end moved back to the start of the character it is inside (a surrogate pair, a letter and its marks) */
    private static int charStart(CharSequence s, int end) {
        while (end > 0 && end < s.length()) {
            final char c = s.charAt(end);
            if (Character.isLowSurrogate(c) && Character.isHighSurrogate(s.charAt(end - 1))) { end--; continue; }
            final int t = Character.getType(c);
            if (t == Character.NON_SPACING_MARK || t == Character.ENCLOSING_MARK || t == Character.COMBINING_SPACING_MARK
                    || c == '‍' || c == '️') { end--; continue; }
            break;
        }
        return end;
    }

    /** left hanging before an ellipsis: a space, a separator */
    private static boolean hangs(char c) { return c == ' ' || c == '·' || c == ',' || c == ':' || c == ';' || c == '-' || c == '/' || c == '('; }
}
