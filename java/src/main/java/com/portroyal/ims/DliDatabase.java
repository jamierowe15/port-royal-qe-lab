package com.portroyal.ims;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * In-memory IMS full-function database simulator implementing the DL/I calls
 * a tester exercises: GU, GN, GNP, GHU, GHN, GHNP, ISRT, REPL, DLET.
 *
 * Status codes returned in the PCB (as in IMS):
 *   '  ' OK   GE segment not found   GB end of database   GP no parentage
 *   II   duplicate insert   DJ REPL/DLET without a prior get-hold
 *   DA   REPL changed the key field   AJ invalid SSA (raised as DliException)
 *
 * This is a teaching/test double, not IMS: no DBRC, logging, locking or
 * secondary indexes.
 */
public final class DliDatabase {
    private final Dbd dbd;
    private final List<Segment> roots = new ArrayList<>();

    public DliDatabase(Dbd dbd) {
        this.dbd = dbd;
    }

    public Dbd getDbd() { return dbd; }

    public Pcb pcb() {
        return new Pcb(dbd.getName());
    }

    // ------------------------------------------------------------- retrieval

    public Optional<Segment> gu(Pcb pcb, String... ssas) throws DliException {
        List<Ssa> path = parse(ssas);
        if (path.isEmpty()) {
            return found(pcb, roots.isEmpty() ? null : roots.get(0), false);
        }
        return found(pcb, search(roots, path, 0), false);
    }

    public Optional<Segment> ghu(Pcb pcb, String... ssas) throws DliException {
        Optional<Segment> s = gu(pcb, ssas);
        pcb.held = s.orElse(null);
        return s;
    }

    public Optional<Segment> gn(Pcb pcb, String... ssas) throws DliException {
        List<Ssa> path = parse(ssas);
        List<Segment> seq = hierarchicSequence();
        int start = pcb.position == null ? 0 : seq.indexOf(pcb.position) + 1;
        for (int i = start; i < seq.size(); i++) {
            if (matchesPath(seq.get(i), path)) {
                return found(pcb, seq.get(i), false);
            }
        }
        pcb.status("GB");
        return Optional.empty();
    }

    public Optional<Segment> ghn(Pcb pcb, String... ssas) throws DliException {
        Optional<Segment> s = gn(pcb, ssas);
        pcb.held = s.orElse(null);
        return s;
    }

    /** Get next within parent: only dependents of the segment established by the last GU/GN. */
    public Optional<Segment> gnp(Pcb pcb, String... ssas) throws DliException {
        if (pcb.parentage == null) {
            pcb.status("GP");
            return Optional.empty();
        }
        List<Ssa> path = parse(ssas);
        List<Segment> seq = new ArrayList<>();
        preorder(pcb.parentage, seq);
        seq.remove(0);
        int start = pcb.position == null || pcb.position == pcb.parentage ? 0 : seq.indexOf(pcb.position) + 1;
        for (int i = Math.max(start, 0); i < seq.size(); i++) {
            if (matchesPath(seq.get(i), path)) {
                return found(pcb, seq.get(i), true);
            }
        }
        pcb.status("GE");
        return Optional.empty();
    }

    public Optional<Segment> ghnp(Pcb pcb, String... ssas) throws DliException {
        Optional<Segment> s = gnp(pcb, ssas);
        pcb.held = s.orElse(null);
        return s;
    }

    // ------------------------------------------------------------- update

    /** Insert a segment. parentSsas locate the parent (empty for a root). */
    public void isrt(Pcb pcb, String segName, Map<String, String> fields, String... parentSsas) throws DliException {
        SegmentDef def = dbd.get(segName);
        Segment seg = new Segment(def, fields);
        List<Segment> siblings;
        if (def.parent() == null) {
            siblings = roots;
        } else {
            List<Ssa> path = parse(parentSsas);
            if (path.isEmpty() || !path.get(path.size() - 1).segment().equals(def.parent())) {
                throw new DliException("AJ", "ISRT " + segName + " needs SSAs down to parent " + def.parent());
            }
            Segment parent = search(roots, path, 0);
            if (parent == null) {
                pcb.status("GE");
                return;
            }
            seg.setParent(parent);
            siblings = parent.childrenMutable();
        }
        // siblings are kept in hierarchic order (segment type, then key): binary search for the slot
        int slot = Collections.binarySearch(siblings, seg, hierarchicOrder());
        if (slot >= 0) {
            pcb.status("II");
            return;
        }
        siblings.add(-slot - 1, seg);
        pcb.position = seg;
        pcb.ok(seg);
    }

    public void repl(Pcb pcb, Map<String, String> changes) {
        Segment h = pcb.held;
        if (h == null) {
            pcb.status("DJ");
            return;
        }
        String keyField = h.def().keyField();
        if (changes.containsKey(keyField) && !changes.get(keyField).equals(h.key())) {
            pcb.status("DA");
            return;
        }
        h.putAll(changes);
        pcb.held = null;
        pcb.ok(h);
    }

    public void dlet(Pcb pcb) {
        Segment h = pcb.held;
        if (h == null) {
            pcb.status("DJ");
            return;
        }
        if (h.parent() == null) {
            roots.remove(h);
        } else {
            h.parent().childrenMutable().remove(h);
        }
        pcb.held = null;
        pcb.position = h.parent();
        pcb.status(Pcb.OK);
    }

    // ------------------------------------------------------------- helpers

    public int count(String segName) {
        return (int) hierarchicSequence().stream().filter(s -> s.name().equals(segName)).count();
    }

    public List<Segment> hierarchicSequence() {
        List<Segment> out = new ArrayList<>();
        for (Segment r : roots) {
            preorder(r, out);
        }
        return Collections.unmodifiableList(out);
    }

    private static void preorder(Segment s, List<Segment> out) {
        out.add(s);
        for (Segment c : s.children()) {
            preorder(c, out);
        }
    }

    private Optional<Segment> found(Pcb pcb, Segment s, boolean keepParentage) {
        if (s == null) {
            pcb.status("GE");
            return Optional.empty();
        }
        pcb.position = s;
        if (!keepParentage) {
            pcb.parentage = s;
        }
        pcb.ok(s);
        return Optional.of(s);
    }

    /** Depth-first search for the first occurrence satisfying every SSA level. */
    private Segment search(List<Segment> candidates, List<Ssa> path, int depth) {
        Ssa ssa = path.get(depth);
        SegmentDef def = dbd.get(ssa.segment());
        if (ssa.isKeyEquality(def.keyField()) && !candidates.isEmpty()
                && candidates.get(0).def().level() == def.level()) {
            // direct key access (HIDAM primary index): binary search the ordered twins
            Segment probe = new Segment(def, Map.of(def.keyField(), ssa.value()));
            int i = Collections.binarySearch(candidates, probe, hierarchicOrder());
            if (i < 0) {
                return null;
            }
            Segment c = candidates.get(i);
            return depth == path.size() - 1 ? c : search(c.children(), path, depth + 1);
        }
        for (Segment c : candidates) {
            if (c.name().equals(ssa.segment())) {
                if (!ssa.matches(c)) {
                    continue;
                }
                if (depth == path.size() - 1) {
                    return c;
                }
                Segment hit = search(c.children(), path, depth + 1);
                if (hit != null) {
                    return hit;
                }
            } else if (isAncestorType(c.name(), ssa.segment())) {
                // SSA skipped an intermediate level: search below this segment
                Segment hit = search(c.children(), path, depth);
                if (hit != null) {
                    return hit;
                }
            }
        }
        return null;
    }

    private Comparator<Segment> hierarchicOrder() {
        return Comparator.comparingInt((Segment s) -> dbd.typeOrder(s.name())).thenComparing(Segment::key);
    }

    private boolean isAncestorType(String ancestor, String seg) {
        String p = dbd.get(seg).parent();
        while (p != null) {
            if (p.equals(ancestor)) {
                return true;
            }
            p = dbd.get(p).parent();
        }
        return false;
    }

    /** Last SSA must match the segment; earlier SSAs must match its ancestors. */
    private static boolean matchesPath(Segment s, List<Ssa> path) {
        if (path.isEmpty()) {
            return true;
        }
        if (!path.get(path.size() - 1).matches(s)) {
            return false;
        }
        for (int i = path.size() - 2; i >= 0; i--) {
            Ssa a = path.get(i);
            Segment anc = s.parent();
            while (anc != null && !anc.name().equals(a.segment())) {
                anc = anc.parent();
            }
            if (anc == null || !a.matches(anc)) {
                return false;
            }
        }
        return true;
    }

    private List<Ssa> parse(String... ssas) throws DliException {
        List<Ssa> out = new ArrayList<>();
        for (String s : ssas) {
            Ssa ssa = Ssa.parse(s);
            if (!dbd.has(ssa.segment())) {
                throw new DliException("AJ", "segment " + ssa.segment() + " is not in DBD " + dbd.getName());
            }
            out.add(ssa);
        }
        return out;
    }
}
