package com.portroyal.ims;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Segment search argument.
 *   unqualified : "ACCOUNT"
 *   qualified   : "ACCOUNT (ACCTID  =A000000001)"  operators = EQ > GT < LT >= GE <= LE != NE
 */
public final class Ssa {
    private static final Pattern Q = Pattern.compile(
            "^([A-Z0-9#@$]{1,8})\\s*\\(\\s*([A-Z0-9#@$-]{1,8})\\s*(=|EQ|>=|GE|<=|LE|>|GT|<|LT|!=|NE)\\s*(.*?)\\s*\\)$");
    private static final Pattern U = Pattern.compile("^([A-Z0-9#@$]{1,8})\\s*\\*?$");

    private final String segment;
    private final String field;
    private final String op;
    private final String value;

    private Ssa(String segment, String field, String op, String value) {
        this.segment = segment;
        this.field = field;
        this.op = op;
        this.value = value;
    }

    public static Ssa parse(String text) throws DliException {
        String t = text.trim().toUpperCase();
        Matcher m = Q.matcher(t);
        if (m.matches()) {
            return new Ssa(m.group(1), m.group(2), normalise(m.group(3)), m.group(4));
        }
        m = U.matcher(t);
        if (m.matches()) {
            return new Ssa(m.group(1), null, null, null);
        }
        throw new DliException("AJ", "invalid SSA: " + text);
    }

    private static String normalise(String op) {
        return switch (op) {
            case "=", "EQ" -> "EQ";
            case ">", "GT" -> "GT";
            case ">=", "GE" -> "GE";
            case "<", "LT" -> "LT";
            case "<=", "LE" -> "LE";
            default -> "NE";
        };
    }

    public String segment() { return segment; }
    public String field() { return field; }
    public String value() { return value; }

    /** True for "SEG(KEYFIELD =value)" - the case IMS satisfies through the index, not a scan. */
    public boolean isKeyEquality(String keyField) {
        return qualified() && "EQ".equals(op) && field.equals(keyField);
    }
    public boolean qualified() { return field != null; }

    public boolean matches(Segment s) {
        if (!s.name().equals(segment)) {
            return false;
        }
        if (!qualified()) {
            return true;
        }
        String actual = s.get(field);
        if (actual == null) {
            return false;
        }
        int c = actual.compareTo(value);
        return switch (op) {
            case "EQ" -> c == 0;
            case "GT" -> c > 0;
            case "GE" -> c >= 0;
            case "LT" -> c < 0;
            case "LE" -> c <= 0;
            default -> c != 0;
        };
    }

    @Override
    public String toString() {
        return qualified() ? segment + "(" + field + " " + op + " " + value + ")" : segment;
    }
}
