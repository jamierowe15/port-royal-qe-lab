package com.portroyal.ims;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One segment occurrence in the hierarchy. */
public final class Segment {
    private final SegmentDef def;
    private final Map<String, String> fields;
    private Segment parent;
    private final List<Segment> children = new ArrayList<>();

    public Segment(SegmentDef def, Map<String, String> fields) {
        this.def = def;
        this.fields = new LinkedHashMap<>(fields);
        if (!this.fields.containsKey(def.keyField())) {
            throw new IllegalArgumentException(def.name() + " requires key field " + def.keyField());
        }
    }

    public String name() { return def.name(); }
    public SegmentDef def() { return def; }
    public String key() { return fields.get(def.keyField()); }
    public String get(String field) { return fields.get(field); }
    public Map<String, String> fields() { return Collections.unmodifiableMap(fields); }
    public Segment parent() { return parent; }
    List<Segment> childrenMutable() { return children; }
    public List<Segment> children() { return Collections.unmodifiableList(children); }

    void setParent(Segment p) { this.parent = p; }
    void putAll(Map<String, String> values) { fields.putAll(values); }

    /** Concatenated key from the root down (what the PCB key feedback area holds). */
    public String concatenatedKey() {
        return parent == null ? key() : parent.concatenatedKey() + key();
    }

    @Override
    public String toString() {
        return name() + fields;
    }
}
