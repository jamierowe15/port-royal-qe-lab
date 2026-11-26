package com.portroyal.copybook;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Converts fixed-length records to field maps and back, using a {@link Layout}.
 * Alphanumeric fields become trimmed Strings; numeric fields become BigDecimal
 * with the copybook's implied scale.
 */
public final class RecordCodec {

    // EBCDIC-style overpunch (as shown by File-AID in CHAR mode) and GnuCOBOL ASCII overpunch
    private static final String POS_EBCDIC = "{ABCDEFGHI";
    private static final String NEG_EBCDIC = "}JKLMNOPQR";
    private static final String NEG_GNU = "pqrstuvwxy";

    private final Layout layout;

    public RecordCodec(Layout layout) {
        this.layout = layout;
    }

    public Layout getLayout() {
        return layout;
    }

    public Map<String, Object> decode(String record) throws CopybookException {
        String rec = pad(record);
        Map<String, Object> out = new LinkedHashMap<>();
        for (Field f : layout.getFields()) {
            if (f.isFiller()) {
                continue;
            }
            String raw = rec.substring(f.getOffset(), f.getOffset() + f.getLength());
            out.put(f.getName(), f.getType().isNumeric() ? decodeNumeric(f, raw) : raw.stripTrailing());
        }
        return out;
    }

    /** Raw (undecoded) bytes of one field - used to report invalid data such as S0C7 candidates. */
    public String raw(String record, String fieldName) {
        Field f = layout.get(fieldName);
        return pad(record).substring(f.getOffset(), f.getOffset() + f.getLength());
    }

    /** True when every numeric field holds valid zoned-decimal data. */
    public boolean isValid(String record) {
        try {
            decode(record);
            return true;
        } catch (CopybookException e) {
            return false;
        }
    }

    public String encode(Map<String, ?> values) throws CopybookException {
        StringBuilder sb = new StringBuilder(" ".repeat(layout.getRecordLength()));
        for (Field f : layout.getFields()) {
            if (f.isFiller()) {
                continue;
            }
            Object v = values.get(f.getName());
            String text = f.getType().isNumeric() ? encodeNumeric(f, v) : encodeAlpha(f, v);
            sb.replace(f.getOffset(), f.getOffset() + f.getLength(), text);
        }
        return sb.toString();
    }

    /** Returns a copy of the record with a single field replaced (File-AID "edit in place"). */
    public String with(String record, String fieldName, Object value) throws CopybookException {
        Field f = layout.get(fieldName);
        String text = f.getType().isNumeric() ? encodeNumeric(f, value) : encodeAlpha(f, value);
        StringBuilder sb = new StringBuilder(pad(record));
        sb.replace(f.getOffset(), f.getOffset() + f.getLength(), text);
        return sb.toString();
    }

    // ------------------------------------------------------------------ numeric

    private BigDecimal decodeNumeric(Field f, String raw) throws CopybookException {
        String digits;
        boolean negative = false;
        switch (f.getType()) {
            case SIGNED_TRAILING_SEPARATE -> {
                char s = raw.charAt(raw.length() - 1);
                if (s != '+' && s != '-') {
                    throw invalid(f, raw);
                }
                negative = s == '-';
                digits = raw.substring(0, raw.length() - 1);
            }
            case SIGNED_LEADING_SEPARATE -> {
                char s = raw.charAt(0);
                if (s != '+' && s != '-') {
                    throw invalid(f, raw);
                }
                negative = s == '-';
                digits = raw.substring(1);
            }
            case SIGNED_OVERPUNCH -> {
                char last = raw.charAt(raw.length() - 1);
                char digit;
                if (Character.isDigit(last)) {
                    digit = last;
                } else if (POS_EBCDIC.indexOf(last) >= 0) {
                    digit = (char) ('0' + POS_EBCDIC.indexOf(last));
                } else if (NEG_EBCDIC.indexOf(last) >= 0) {
                    digit = (char) ('0' + NEG_EBCDIC.indexOf(last));
                    negative = true;
                } else if (NEG_GNU.indexOf(last) >= 0) {
                    digit = (char) ('0' + NEG_GNU.indexOf(last));
                    negative = true;
                } else {
                    throw invalid(f, raw);
                }
                digits = raw.substring(0, raw.length() - 1) + digit;
            }
            default -> digits = raw;
        }
        if (!digits.chars().allMatch(Character::isDigit)) {
            throw invalid(f, raw);
        }
        BigDecimal v = new BigDecimal(new BigInteger(digits), f.getScale());
        return negative ? v.negate() : v;
    }

    private String encodeNumeric(Field f, Object v) throws CopybookException {
        BigDecimal value;
        try {
            value = v == null ? BigDecimal.ZERO : new BigDecimal(v.toString().trim());
            value = value.setScale(f.getScale(), RoundingMode.UNNECESSARY);
        } catch (NumberFormatException | ArithmeticException e) {
            throw new CopybookException(f.getName() + " cannot hold '" + v + "' (" + f.picture() + ")");
        }
        if (value.signum() < 0 && f.getType() == FieldType.UNSIGNED_NUMERIC) {
            throw new CopybookException(f.getName() + " is unsigned but value " + value + " is negative");
        }
        String digits = value.unscaledValue().abs().toString();
        if (digits.length() > f.getDigits()) {
            throw new CopybookException(f.getName() + " value " + value + " overflows " + f.picture());
        }
        digits = "0".repeat(f.getDigits() - digits.length()) + digits;
        boolean neg = value.signum() < 0;
        return switch (f.getType()) {
            case SIGNED_TRAILING_SEPARATE -> digits + (neg ? '-' : '+');
            case SIGNED_LEADING_SEPARATE -> (neg ? '-' : '+') + digits;
            case SIGNED_OVERPUNCH -> {
                int last = digits.charAt(digits.length() - 1) - '0';
                char punched = neg ? NEG_EBCDIC.charAt(last) : POS_EBCDIC.charAt(last);
                yield digits.substring(0, digits.length() - 1) + punched;
            }
            default -> digits;
        };
    }

    private static String encodeAlpha(Field f, Object v) throws CopybookException {
        String s = v == null ? "" : v.toString();
        if (s.length() > f.getLength()) {
            throw new CopybookException(f.getName() + " value '" + s + "' is longer than " + f.picture());
        }
        return s + " ".repeat(f.getLength() - s.length());
    }

    private static CopybookException invalid(Field f, String raw) {
        return new CopybookException("invalid numeric data in " + f.getName() + " ('" + raw + "') - would S0C7 on z/OS");
    }

    private String pad(String record) {
        int len = layout.getRecordLength();
        return record.length() >= len ? record : record + " ".repeat(len - record.length());
    }
}
