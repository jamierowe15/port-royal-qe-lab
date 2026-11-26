package com.portroyal.fileaid;

import com.portroyal.copybook.CopybookException;
import com.portroyal.copybook.CopybookParser;
import com.portroyal.copybook.Field;
import com.portroyal.copybook.Layout;
import com.portroyal.copybook.RecordCodec;
import com.portroyal.util.LabPaths;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * "File-AID lite": copybook-driven browse, select, edit, validate and compare
 * for fixed-length datasets - the same jobs a mainframe tester does with
 * File-AID or InSync, scripted so they can run inside automated tests.
 */
public final class FileAid {

    private final Layout layout;
    private final RecordCodec codec;

    public FileAid(Layout layout) {
        this.layout = Objects.requireNonNull(layout);
        this.codec = new RecordCodec(layout);
    }

    public static FileAid forCopybook(String member) throws CopybookException {
        return new FileAid(CopybookParser.parse(LabPaths.copybook(member)));
    }

    public Layout getLayout() { return layout; }
    public RecordCodec getCodec() { return codec; }

    // ------------------------------------------------------------------ read

    public static List<String> readRecords(Path dataset) {
        try {
            if (!Files.exists(dataset)) {
                throw new IllegalStateException("dataset not found: " + dataset.getFileName());
            }
            return Files.readAllLines(dataset, StandardCharsets.UTF_8).stream()
                    .filter(l -> !l.isEmpty()).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Decode every record; throws on the first invalid record. */
    public List<Map<String, Object>> load(Path dataset) throws CopybookException {
        List<Map<String, Object>> out = new ArrayList<>();
        int n = 0;
        for (String r : readRecords(dataset)) {
            n++;
            try {
                out.add(codec.decode(r));
            } catch (CopybookException e) {
                throw new CopybookException("record " + n + ": " + e.getMessage());
            }
        }
        return out;
    }

    /** Keyed view of a dataset (insertion order preserved). */
    public Map<String, Map<String, Object>> loadKeyed(Path dataset, String keyField) throws CopybookException {
        Map<String, Map<String, Object>> keyed = new LinkedHashMap<>();
        for (Map<String, Object> rec : load(dataset)) {
            String key = String.valueOf(rec.get(keyField.toUpperCase()));
            if (keyed.put(key, rec) != null) {
                throw new CopybookException("duplicate key " + key + " in " + dataset.getFileName());
            }
        }
        return keyed;
    }

    /** SELECT records where every FIELD=VALUE criterion matches (numeric compare for numerics). */
    public List<Map<String, Object>> select(Path dataset, Map<String, String> criteria) throws CopybookException {
        Predicate<Map<String, Object>> p = rec -> true;
        for (Map.Entry<String, String> c : criteria.entrySet()) {
            Field f = layout.get(c.getKey());
            String want = c.getValue();
            p = p.and(rec -> matches(f, rec.get(f.getName()), want));
        }
        return load(dataset).stream().filter(p).toList();
    }

    private static boolean matches(Field f, Object actual, String want) {
        if (f.getType().isNumeric()) {
            return ((BigDecimal) actual).compareTo(new BigDecimal(want)) == 0;
        }
        return String.valueOf(actual).equals(want);
    }

    /** Records whose numeric fields are not valid zoned decimal (the S0C7 hunt). */
    public List<String> validate(Path dataset) {
        List<String> problems = new ArrayList<>();
        List<String> recs = readRecords(dataset);
        for (int i = 0; i < recs.size(); i++) {
            String r = recs.get(i);
            if (r.length() > layout.getRecordLength()) {
                problems.add("record " + (i + 1) + ": length " + r.length() + " > LRECL " + layout.getRecordLength());
            }
            try {
                codec.decode(r);
            } catch (CopybookException e) {
                problems.add("record " + (i + 1) + ": " + e.getMessage());
            }
        }
        return problems;
    }

    // ------------------------------------------------------------------ display

    /** File-AID "FMT" (vertical formatted) display of one record. */
    public String formatted(String record) throws CopybookException {
        Map<String, Object> rec = codec.decode(record);
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%-22s %-18s %-9s %s%n", "FIELD", "PICTURE", "POS", "DATA"));
        for (Field f : layout.getFields()) {
            if (f.isFiller()) {
                continue;
            }
            sb.append(String.format("%-22s %-18s %4d-%-4d %s%n", f.getName(), f.picture(),
                    f.getStart(), f.getEnd(), rec.get(f.getName())));
        }
        return sb.toString();
    }

    public String browse(Path dataset, int max) throws CopybookException {
        StringBuilder sb = new StringBuilder();
        List<String> recs = readRecords(dataset);
        sb.append(String.format("FILE-AID LITE BROWSE  DSN=%s  COPYBOOK=%s  RECORDS=%d%n",
                dataset.getFileName(), layout.getRecordName(), recs.size()));
        for (int i = 0; i < Math.min(max, recs.size()); i++) {
            sb.append("---- RECORD ").append(i + 1).append(" ----").append(System.lineSeparator());
            sb.append(formatted(recs.get(i)));
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ edit

    /** Change one field on every record whose key matches. Returns the number of records updated. */
    public int edit(Path dataset, String keyField, String keyValue, String field, Object newValue)
            throws CopybookException {
        List<String> recs = new ArrayList<>(readRecords(dataset));
        int changed = 0;
        for (int i = 0; i < recs.size(); i++) {
            Map<String, Object> rec = codec.decode(recs.get(i));
            if (keyValue.equals(String.valueOf(rec.get(keyField.toUpperCase())))) {
                recs.set(i, codec.with(recs.get(i), field, newValue));
                changed++;
            }
        }
        write(dataset, recs);
        return changed;
    }

    public void write(Path dataset, List<String> records) {
        try {
            Files.createDirectories(dataset.getParent());
            Files.write(dataset, records, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ------------------------------------------------------------------ compare

    public CompareReport compare(Path oldDs, Path newDs, String keyField) throws CopybookException {
        Map<String, Map<String, Object>> oldRecs = loadKeyed(oldDs, keyField);
        Map<String, Map<String, Object>> newRecs = loadKeyed(newDs, keyField);
        CompareReport report = new CompareReport(keyField.toUpperCase());
        for (Map.Entry<String, Map<String, Object>> e : oldRecs.entrySet()) {
            Map<String, Object> after = newRecs.get(e.getKey());
            if (after == null) {
                report.addDeleted(e.getKey());
                continue;
            }
            boolean diff = false;
            for (String f : layout.fieldNames()) {
                Object a = e.getValue().get(f);
                Object b = after.get(f);
                boolean same = a instanceof BigDecimal x && b instanceof BigDecimal y ? x.compareTo(y) == 0 : Objects.equals(a, b);
                if (!same) {
                    report.addChange(new FieldChange(e.getKey(), f, a, b));
                    diff = true;
                }
            }
            if (!diff) {
                report.addMatched();
            }
        }
        newRecs.keySet().stream().filter(k -> !oldRecs.containsKey(k)).forEach(report::addInserted);
        return report;
    }

    // ------------------------------------------------------------------ CLI

    /**
     * fileaid layout  COPYBOOK
     * fileaid browse  COPYBOOK DSN [max]
     * fileaid select  COPYBOOK DSN FIELD=VALUE ...
     * fileaid validate COPYBOOK DSN
     * fileaid compare COPYBOOK OLD-DSN NEW-DSN KEYFIELD
     * fileaid edit    COPYBOOK DSN KEYFIELD=KEY FIELD=NEWVALUE
     */
    public static int cli(String[] a) throws CopybookException {
        if (a.length < 2) {
            System.out.println("usage: fileaid layout|browse|select|validate|compare|edit COPYBOOK [args]");
            return 8;
        }
        FileAid fa = forCopybook(a[1]);
        switch (a[0].toLowerCase()) {
            case "layout" -> System.out.print(fa.getLayout().describe());
            case "browse" -> System.out.print(fa.browse(LabPaths.dataset(a[2]), a.length > 3 ? Integer.parseInt(a[3]) : 5));
            case "select" -> {
                Map<String, String> crit = new LinkedHashMap<>();
                for (int i = 3; i < a.length; i++) {
                    String[] kv = a[i].split("=", 2);
                    crit.put(kv[0].toUpperCase(), kv[1]);
                }
                List<Map<String, Object>> hits = fa.select(LabPaths.dataset(a[2]), crit);
                hits.forEach(System.out::println);
                System.out.println(hits.size() + " RECORD(S) SELECTED");
            }
            case "validate" -> {
                List<String> p = fa.validate(LabPaths.dataset(a[2]));
                p.forEach(System.out::println);
                System.out.println(p.isEmpty() ? "NO INVALID DATA FOUND" : p.size() + " INVALID RECORD(S)");
                return p.isEmpty() ? 0 : 4;
            }
            case "compare" -> {
                CompareReport r = fa.compare(LabPaths.dataset(a[2]), LabPaths.dataset(a[3]), a[4]);
                System.out.print(r.summary());
                return r.isIdentical() ? 0 : 4;
            }
            case "edit" -> {
                String[] key = a[3].split("=", 2);
                String[] set = a[4].split("=", 2);
                int n = fa.edit(LabPaths.dataset(a[2]), key[0], key[1], set[0], set[1]);
                System.out.println(n + " RECORD(S) CHANGED");
            }
            default -> {
                System.out.println("unknown fileaid function " + a[0]);
                return 8;
            }
        }
        return 0;
    }
}
