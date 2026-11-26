package com.portroyal.copybook;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** A parsed copybook: an ordered list of elementary fields and the record length. */
public final class Layout {
    private final String recordName;
    private final List<Field> fields;
    private final Map<String, Field> byName = new LinkedHashMap<>();
    private final int recordLength;

    Layout(String recordName, List<Field> fields) {
        this.recordName = recordName;
        this.fields = Collections.unmodifiableList(new ArrayList<>(fields));
        int len = 0;
        for (Field f : fields) {
            if (!f.isFiller()) {
                byName.put(f.getName(), f);
            }
            len = Math.max(len, f.getEnd());
        }
        this.recordLength = len;
    }

    public String getRecordName() { return recordName; }
    public List<Field> getFields() { return fields; }
    public int getRecordLength() { return recordLength; }

    public Optional<Field> find(String name) {
        return Optional.ofNullable(byName.get(name.toUpperCase()));
    }

    public Field get(String name) {
        return find(name).orElseThrow(() -> new IllegalArgumentException(
                "field " + name + " is not in copybook " + recordName + " (fields: " + byName.keySet() + ")"));
    }

    public List<String> fieldNames() {
        return new ArrayList<>(byName.keySet());
    }

    /** File-AID style layout listing (the "VIEW LAYOUT" panel). */
    public String describe() {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("RECORD LAYOUT %s  LRECL=%d%n", recordName, recordLength));
        sb.append(String.format("LV %-22s %-18s %4s %4s %4s%n", "FIELD NAME", "PICTURE", "STRT", "END", "LEN"));
        for (Field f : fields) {
            sb.append(f).append(System.lineSeparator());
        }
        return sb.toString();
    }
}
