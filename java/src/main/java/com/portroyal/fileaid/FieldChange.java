package com.portroyal.fileaid;

/** One field that differs between the OLD and NEW version of a keyed record. */
public record FieldChange(String key, String field, Object oldValue, Object newValue) {
    @Override
    public String toString() {
        return String.format("%-12s %-20s OLD=%-14s NEW=%s", key, field, oldValue, newValue);
    }
}
