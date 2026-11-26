package com.portroyal.copybook;

/** Checked exception for copybook parse and record conversion problems. */
public class CopybookException extends Exception {
    private final int lineNumber;

    public CopybookException(String message, int lineNumber) {
        super(lineNumber > 0 ? "line " + lineNumber + ": " + message : message);
        this.lineNumber = lineNumber;
    }

    public CopybookException(String message) {
        this(message, 0);
    }

    public int getLineNumber() {
        return lineNumber;
    }
}
