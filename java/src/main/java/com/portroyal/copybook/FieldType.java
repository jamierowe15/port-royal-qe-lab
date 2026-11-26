package com.portroyal.copybook;

/** The kinds of elementary items this lab supports (USAGE DISPLAY only). */
public enum FieldType {
    /** PIC X(n) */
    ALPHANUMERIC,
    /** PIC 9(n)V9(m) - unsigned zoned decimal */
    UNSIGNED_NUMERIC,
    /** PIC S9(n)V9(m) - zoned decimal with an overpunched sign in the last byte */
    SIGNED_OVERPUNCH,
    /** PIC S9(n)V9(m) SIGN TRAILING SEPARATE - explicit '+'/'-' after the digits */
    SIGNED_TRAILING_SEPARATE,
    /** PIC S9(n)V9(m) SIGN LEADING SEPARATE - explicit '+'/'-' before the digits */
    SIGNED_LEADING_SEPARATE;

    public boolean isNumeric() {
        return this != ALPHANUMERIC;
    }
}
