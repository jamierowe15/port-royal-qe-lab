package com.portroyal.copybook;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** One elementary item of a copybook, with its position in the record. */
public final class Field {
    private final String name;
    private final int level;
    private final int offset;      // zero-based
    private final int length;      // bytes
    private final FieldType type;
    private final int digits;      // total digits for numerics
    private final int scale;       // digits after the implied decimal point (V)
    private final Map<String, String> conditions = new LinkedHashMap<>(); // 88-levels

    public Field(String name, int level, int offset, int length, FieldType type, int digits, int scale) {
        this.name = name;
        this.level = level;
        this.offset = offset;
        this.length = length;
        this.type = type;
        this.digits = digits;
        this.scale = scale;
    }

    void addCondition(String conditionName, String value) {
        conditions.put(conditionName, value);
    }

    public String getName() { return name; }
    public int getLevel() { return level; }
    public int getOffset() { return offset; }
    public int getLength() { return length; }
    public int getStart() { return offset + 1; }      // 1-based, as File-AID shows it
    public int getEnd() { return offset + length; }
    public FieldType getType() { return type; }
    public int getDigits() { return digits; }
    public int getScale() { return scale; }
    public boolean isFiller() { return "FILLER".equals(name); }
    public Map<String, String> getConditions() { return Collections.unmodifiableMap(conditions); }

    /** Human readable PIC clause, e.g. S9(09)V99 TS. */
    public String picture() {
        return switch (type) {
            case ALPHANUMERIC -> "X(" + length + ")";
            default -> (type == FieldType.UNSIGNED_NUMERIC ? "" : "S") + "9(" + (digits - scale) + ")"
                    + (scale > 0 ? "V9(" + scale + ")" : "")
                    + (type == FieldType.SIGNED_TRAILING_SEPARATE ? " TS" : type == FieldType.SIGNED_LEADING_SEPARATE ? " LS" : "");
        };
    }

    @Override
    public String toString() {
        return String.format("%02d %-22s %-18s %4d %4d %4d", level, name, picture(), getStart(), getEnd(), length);
    }
}
