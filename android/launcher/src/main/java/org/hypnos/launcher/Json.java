package org.hypnos.launcher;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The little JSON a backup needs (BackupFormat), plain Java: no Android, no library, the host checks it (tests/java
 * BackupTest). Read: objects as LinkedHashMap (their order kept), arrays as ArrayList, strings, Boolean, Long for a
 * whole number that fits, Double for any other number, null. Written: the same kinds (any Map, Collection, Number),
 * keys in their map's order, with two spaces per level, so a person can read and diff a backup file.
 * A file that is not JSON (cut short by a card pulled, edited by hand, not a backup at all) is a Json.Bad, never
 * another exception; nesting deeper than DEPTH is refused (a hostile file never overflows the stack).
 */
final class Json {
    /** what a read refuses: not JSON, or nested too deep */
    static final class Bad extends Exception {
        private static final long serialVersionUID = 1L;
        Bad(String why) { super(why); }
    }

    /** how deep objects and arrays may nest */
    static final int DEPTH = 64;

    private final String s;
    private int i;

    private Json(String s) { this.s = s; }

    /** the value s holds, whole (anything but white space after it is Bad) */
    static Object parse(String s) throws Bad {
        if (s == null) throw new Bad("no text");	// (not shown: an exception's words, logged)
        Json j = new Json(s);
        // (a byte order mark at the start, as some editors save: not part of the value)
        if (s.startsWith("﻿")) j.i = 1;
        Object v = j.value(0);
        j.space();
        if (j.i != s.length()) throw new Bad("text after the value at " + j.i);	// (not shown: an exception's words, logged)
        return v;
    }

    private void space() {
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c != ' ' && c != '\t' && c != '\n' && c != '\r') return;
            i++;
        }
    }

    private Object value(int depth) throws Bad {
        if (depth > DEPTH) throw new Bad("nested too deep");	// (not shown: an exception's words, logged)
        space();
        if (i >= s.length()) throw new Bad("cut short");	// (not shown: an exception's words, logged)
        char c = s.charAt(i);
        switch (c) {
            case '{': {
                i++;
                Map<String, Object> m = new LinkedHashMap<>();
                space();
                if (i < s.length() && s.charAt(i) == '}') { i++; return m; }
                while (true) {
                    space();
                    if (i >= s.length() || s.charAt(i) != '"') throw new Bad("a key expected at " + i);	// (not shown: an exception's words, logged)
                    String k = string();
                    space();
                    if (i >= s.length() || s.charAt(i) != ':') throw new Bad("':' expected at " + i);	// (not shown: an exception's words, logged)
                    i++;
                    m.put(k, value(depth + 1));
                    space();
                    if (i >= s.length()) throw new Bad("cut short");	// (not shown: an exception's words, logged)
                    char e = s.charAt(i++);
                    if (e == '}') return m;
                    if (e != ',') throw new Bad("',' or '}' expected at " + (i - 1));	// (not shown: an exception's words, logged)
                }
            }
            case '[': {
                i++;
                List<Object> l = new ArrayList<>();
                space();
                if (i < s.length() && s.charAt(i) == ']') { i++; return l; }
                while (true) {
                    l.add(value(depth + 1));
                    space();
                    if (i >= s.length()) throw new Bad("cut short");	// (not shown: an exception's words, logged)
                    char e = s.charAt(i++);
                    if (e == ']') return l;
                    if (e != ',') throw new Bad("',' or ']' expected at " + (i - 1));	// (not shown: an exception's words, logged)
                }
            }
            case '"': return string();
            case 't': word("true"); return Boolean.TRUE;	// (not shown: JSON's words)
            case 'f': word("false"); return Boolean.FALSE;	// (not shown: JSON's words)
            case 'n': word("null"); return null;	// (not shown: JSON's words)
            default:
                if (c == '-' || c >= '0' && c <= '9') return number();
                throw new Bad("unexpected '" + c + "' at " + i);	// (not shown: an exception's words, logged)
        }
    }

    private void word(String w) throws Bad {
        if (!s.startsWith(w, i)) throw new Bad("unexpected word at " + i);	// (not shown: an exception's words, logged)
        i += w.length();
    }

    private Object number() throws Bad {
        int start = i;
        if (s.charAt(i) == '-') i++;
        boolean whole = true;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') { i++; continue; }
            if (c == '.' || c == 'e' || c == 'E' || c == '+' || c == '-') { whole = false; i++; continue; }
            break;
        }
        String n = s.substring(start, i);
        try {
            if (whole) {
                try { return Long.parseLong(n); } catch (NumberFormatException big) { /* (past a long: a double, below) */ }
            }
            double d = Double.parseDouble(n);
            if (Double.isNaN(d) || Double.isInfinite(d)) throw new Bad("not a number at " + start);	// (not shown: an exception's words, logged)
            return d;
        } catch (NumberFormatException e) {
            throw new Bad("not a number at " + start);	// (not shown: an exception's words, logged)
        }
    }

    private String string() throws Bad {
        i++;	// (the opening quote)
        StringBuilder b = new StringBuilder();
        while (true) {
            if (i >= s.length()) throw new Bad("a string cut short");	// (not shown: an exception's words, logged)
            char c = s.charAt(i++);
            if (c == '"') return b.toString();
            if (c < 0x20) throw new Bad("a control character in a string at " + (i - 1));	// (not shown: an exception's words, logged)
            if (c != '\\') { b.append(c); continue; }
            if (i >= s.length()) throw new Bad("a string cut short");	// (not shown: an exception's words, logged)
            char e = s.charAt(i++);
            switch (e) {
                case '"': case '\\': case '/': b.append(e); break;
                case 'b': b.append('\b'); break;
                case 'f': b.append('\f'); break;
                case 'n': b.append('\n'); break;
                case 'r': b.append('\r'); break;
                case 't': b.append('\t'); break;
                case 'u': {
                    if (i + 4 > s.length()) throw new Bad("a string cut short");	// (not shown: an exception's words, logged)
                    try { b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); }
                    catch (NumberFormatException x) { throw new Bad("a bad \\u escape at " + i); }	// (not shown: an exception's words, logged)
                    i += 4;
                    break;
                }
                default: throw new Bad("a bad escape at " + (i - 1));	// (not shown: an exception's words, logged)
            }
        }
    }

    // ---- writing ----------------------------------------------------------------------------------------------------

    /** v as JSON text, indented (a backup a person can read); a kind JSON has no word for is written as its string */
    static String write(Object v) {
        StringBuilder b = new StringBuilder();
        write(b, v, 0);
        return b.append('\n').toString();
    }

    private static void indent(StringBuilder b, int depth) {
        b.append('\n');
        for (int k = 0; k < depth; k++) b.append("  ");
    }

    private static void write(StringBuilder b, Object v, int depth) {
        if (v == null) { b.append("null"); return; }	// (not shown: JSON's words)
        if (v instanceof Boolean) { b.append(v.toString()); return; }
        if (v instanceof Double || v instanceof Float) {
            double d = ((Number) v).doubleValue();
            // (JSON has no NaN nor infinity: none is ever written; a float as the shortest text that reads back as it)
            b.append(Double.isNaN(d) || Double.isInfinite(d) ? "0" : v instanceof Float ? Float.toString((Float) v) : Double.toString(d));
            return;
        }
        if (v instanceof Number) { b.append(((Number) v).longValue()); return; }
        if (v instanceof Map) {
            Map<?, ?> m = (Map<?, ?>) v;
            if (m.isEmpty()) { b.append("{}"); return; }
            b.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (!first) b.append(',');
                first = false;
                indent(b, depth + 1);
                quote(b, String.valueOf(e.getKey()));
                b.append(": ");
                write(b, e.getValue(), depth + 1);
            }
            indent(b, depth);
            b.append('}');
            return;
        }
        if (v instanceof Collection) {
            Collection<?> l = (Collection<?>) v;
            if (l.isEmpty()) { b.append("[]"); return; }
            b.append('[');
            boolean first = true;
            for (Object o : l) {
                if (!first) b.append(',');
                first = false;
                indent(b, depth + 1);
                write(b, o, depth + 1);
            }
            indent(b, depth);
            b.append(']');
            return;
        }
        quote(b, v.toString());
    }

    private static void quote(StringBuilder b, String s) {
        b.append('"');
        for (int k = 0; k < s.length(); k++) {
            char c = s.charAt(k);
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;	// (not shown: an escape)
                case '\r': b.append("\\r"); break;	// (not shown: an escape)
                case '\t': b.append("\\t"); break;	// (not shown: an escape)
                default:
                    if (c < 0x20 || c == 0x2028 || c == 0x2029) b.append(String.format("\\u%04x", (int) c));	// (not shown: an escape)
                    else b.append(c);
            }
        }
        b.append('"');
    }

}
