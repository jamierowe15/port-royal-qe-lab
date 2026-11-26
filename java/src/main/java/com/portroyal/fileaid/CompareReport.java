package com.portroyal.fileaid;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** Result of a keyed dataset compare, modelled on the File-AID / InSync compare summary. */
public final class CompareReport {
    private final String keyField;
    private final List<FieldChange> changes = new ArrayList<>();
    private final Set<String> inserted = new TreeSet<>();
    private final Set<String> deleted = new TreeSet<>();
    private final Set<String> changedKeys = new TreeSet<>();
    private int matched;

    CompareReport(String keyField) {
        this.keyField = keyField;
    }

    void addChange(FieldChange c) {
        changes.add(c);
        changedKeys.add(c.key());
    }

    void addInserted(String key) { inserted.add(key); }
    void addDeleted(String key) { deleted.add(key); }
    void addMatched() { matched++; }

    public List<FieldChange> getChanges() { return Collections.unmodifiableList(changes); }
    public Set<String> getInserted() { return Collections.unmodifiableSet(inserted); }
    public Set<String> getDeleted() { return Collections.unmodifiableSet(deleted); }
    public Set<String> getChangedKeys() { return Collections.unmodifiableSet(changedKeys); }
    public int getMatchedUnchanged() { return matched; }

    public boolean isIdentical() {
        return changes.isEmpty() && inserted.isEmpty() && deleted.isEmpty();
    }

    public List<FieldChange> changesFor(String key) {
        return changes.stream().filter(c -> c.key().equals(key)).toList();
    }

    public String summary() {
        StringBuilder sb = new StringBuilder();
        sb.append("FILE-AID LITE COMPARE SUMMARY   KEY=").append(keyField).append(System.lineSeparator());
        sb.append(String.format("  MATCHED UNCHANGED : %d%n  CHANGED RECORDS   : %d%n  INSERTED RECORDS  : %d%n  DELETED RECORDS   : %d%n",
                matched, changedKeys.size(), inserted.size(), deleted.size()));
        changes.forEach(c -> sb.append("  CHG ").append(c).append(System.lineSeparator()));
        inserted.forEach(k -> sb.append("  INS ").append(k).append(System.lineSeparator()));
        deleted.forEach(k -> sb.append("  DEL ").append(k).append(System.lineSeparator()));
        return sb.toString();
    }
}
