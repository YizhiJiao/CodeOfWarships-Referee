package com.codingame.game.view;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Minimal compact JSON writer for the view data: no whitespace, deterministic number formatting, strings escaped
 * like Gson.
 * Gson re-serialises this text unchanged (CowViewModule hands it to the SDK through JsonParser), so the
 * characters counted here are the characters the SDK counts against its view-data quota.
 */
final class Json {
    private final StringBuilder sb;
    private final boolean[] first = new boolean[32];
    private int depth = -1;
    private boolean afterKey;

    Json() {
        this(256);
    }

    Json(int capacity) {
        sb = new StringBuilder(capacity);
    }

    Json beginArray() {
        pre();
        sb.append('[');
        first[++depth] = true;
        return this;
    }

    Json endArray() {
        sb.append(']');
        depth--;
        return this;
    }

    Json beginObject() {
        pre();
        sb.append('{');
        first[++depth] = true;
        return this;
    }

    Json endObject() {
        sb.append('}');
        depth--;
        return this;
    }

    Json key(String k) {
        pre();
        string(k);
        sb.append(':');
        afterKey = true;
        return this;
    }

    Json value(long v) {
        pre();
        sb.append(v);
        return this;
    }

    /** A double printed with at most {@code decimals} decimals, trailing zeros stripped, never "-0" or an exponent. */
    Json value(double v, int decimals) {
        pre();
        sb.append(num(v, decimals));
        return this;
    }

    Json value(String s) {
        pre();
        if (s == null) sb.append("null");
        else string(s);
        return this;
    }

    Json nul() {
        pre();
        sb.append("null");
        return this;
    }

    /** Already serialized JSON (an int array built elsewhere, for example). */
    Json raw(String json) {
        pre();
        sb.append(json);
        return this;
    }

    Json ints(int[] a) {
        beginArray();
        for (int v : a) value(v);
        return endArray();
    }

    Json doubles(double[] a, int decimals) {
        beginArray();
        for (double v : a) value(v, decimals);
        return endArray();
    }

    @Override
    public String toString() {
        return sb.toString();
    }

    private void pre() {
        if (afterKey) {
            afterKey = false;
            return;
        }
        if (depth >= 0) {
            if (!first[depth]) sb.append(',');
            first[depth] = false;
        }
    }

    /**
     * A JSON string escaped exactly as the SDK's Gson writes it back (JsonWriter without HTML escaping): quote, backslash,
     * the control characters (\t \b \n \r \f short, others as backslash-u) and U+2028 / U+2029; everything else as is.
     * The SDK re-serialises the parsed data, so this keeps the characters (and the quota count) identical.
     */
    private void string(String s) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\t' -> sb.append("\\t");
                case '\b' -> sb.append("\\b");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\f' -> sb.append("\\f");
                default -> {
                    if (c < 0x20 || c == '\u2028' || c == '\u2029') sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        sb.append('"');
    }

    static String num(double v, int decimals) {
        if (Double.isNaN(v) || Double.isInfinite(v)) throw new IllegalArgumentException("not a finite number: " + v);
        BigDecimal d = BigDecimal.valueOf(v).setScale(decimals, RoundingMode.HALF_UP).stripTrailingZeros();
        if (d.signum() == 0) return "0";
        return d.toPlainString();
    }

    /** One int array as compact JSON, "[1,2,3]". */
    static String intArray(int[] a, int from, int to) {
        StringBuilder b = new StringBuilder(4 * (to - from) + 2);
        b.append('[');
        for (int i = from; i < to; i++) {
            if (i > from) b.append(',');
            b.append(a[i]);
        }
        return b.append(']').toString();
    }
}
