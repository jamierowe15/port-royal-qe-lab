package com.portroyal.ims;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Database description (DBD) for a HIDAM-style hierarchical database. */
public final class Dbd {
    private final String name;
    private final Map<String, SegmentDef> segments = new LinkedHashMap<>();

    public Dbd(String name) {
        this.name = name;
    }

    public Dbd segm(String segName, String keyField, String parent) {
        int level = 1;
        if (parent != null) {
            SegmentDef p = segments.get(parent);
            if (p == null) {
                throw new IllegalArgumentException("parent segment " + parent + " is not defined");
            }
            level = p.level() + 1;
        }
        segments.put(segName, new SegmentDef(segName, keyField, parent, level));
        return this;
    }

    public String getName() { return name; }

    public SegmentDef get(String seg) {
        SegmentDef d = segments.get(seg);
        if (d == null) {
            throw new IllegalArgumentException("segment " + seg + " not in DBD " + name);
        }
        return d;
    }

    public boolean has(String seg) { return segments.containsKey(seg); }

    public SegmentDef root() { return segments.values().iterator().next(); }

    /** Child segment types of a parent, in DBD (hierarchic) order. */
    public List<SegmentDef> childrenOf(String parent) {
        List<SegmentDef> out = new ArrayList<>();
        for (SegmentDef d : segments.values()) {
            if (parent.equals(d.parent())) {
                out.add(d);
            }
        }
        return Collections.unmodifiableList(out);
    }

    int typeOrder(String seg) {
        int i = 0;
        for (String s : segments.keySet()) {
            if (s.equals(seg)) {
                return i;
            }
            i++;
        }
        return -1;
    }

    /** The CUSTDB used by the lab: CUSTOMER -> ACCOUNT -> TXN. */
    public static Dbd custdb() {
        return new Dbd("CUSTDB")
                .segm("CUSTOMER", "CUSTID", null)
                .segm("ACCOUNT", "ACCTID", "CUSTOMER")
                .segm("TXN", "TXNSEQ", "ACCOUNT");
    }
}
