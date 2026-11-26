package com.portroyal.copybook;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses COBOL copybooks (fixed format, columns 7-72) into a {@link Layout}.
 *
 * Supported: level numbers, group items, FILLER, PIC X / 9 / S9 / V, repeat
 * factors, SIGN TRAILING|LEADING SEPARATE, OCCURS on elementary items and
 * 88-level condition names. USAGE is DISPLAY only (no COMP / COMP-3) - that
 * matches the line-sequential datasets the GnuCOBOL batch writes.
 */
public final class CopybookParser {

    private static final Pattern REPEAT = Pattern.compile("([XA9])\\((\\d+)\\)");

    private CopybookParser() {
    }

    public static Layout parse(Path copybook) throws CopybookException {
        try {
            return parse(Files.readAllLines(copybook, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new CopybookException("cannot read copybook " + copybook + ": " + e.getMessage());
        }
    }

    public static Layout parse(List<String> lines) throws CopybookException {
        List<Statement> statements = toStatements(lines);
        if (statements.isEmpty()) {
            throw new CopybookException("copybook has no data description entries");
        }
        String recordName = null;
        List<Field> fields = new ArrayList<>();
        Field lastElementary = null;
        int offset = 0;

        for (Statement st : statements) {
            List<String> t = st.tokens;
            int level;
            try {
                level = Integer.parseInt(t.get(0));
            } catch (NumberFormatException e) {
                throw new CopybookException("expected a level number but found '" + t.get(0) + "'", st.line);
            }
            if (t.size() < 2) {
                throw new CopybookException("level " + level + " has no data name", st.line);
            }
            String name = t.get(1).toUpperCase();

            if (level == 88) {
                if (lastElementary == null) {
                    throw new CopybookException("88-level " + name + " has no parent field", st.line);
                }
                lastElementary.addCondition(name, valueOf(t));
                continue;
            }
            if (level == 1 && recordName == null) {
                recordName = name;
            }
            if (indexOf(t, "REDEFINES") >= 0) {
                throw new CopybookException("REDEFINES is not supported by this lab parser (" + name + ")", st.line);
            }
            int picIdx = Math.max(indexOf(t, "PIC"), indexOf(t, "PICTURE"));
            int occursIdx = indexOf(t, "OCCURS");
            if (picIdx < 0) {
                if (occursIdx >= 0) {
                    throw new CopybookException("OCCURS on a group item is not supported (" + name + ")", st.line);
                }
                continue; // group item: its children carry the storage
            }
            String pic = t.get(picIdx + 1).toUpperCase();
            int occurs = occursIdx >= 0 ? Integer.parseInt(t.get(occursIdx + 1)) : 1;
            Field proto = buildField(name, level, offset, pic, signClause(t), st.line);
            for (int i = 1; i <= occurs; i++) {
                String n = occurs > 1 ? name + "-" + i : name;
                Field f = new Field(n, level, offset, proto.getLength(), proto.getType(),
                        proto.getDigits(), proto.getScale());
                fields.add(f);
                offset += f.getLength();
                lastElementary = f;
            }
        }
        if (fields.isEmpty()) {
            throw new CopybookException("copybook defines no elementary fields");
        }
        return new Layout(recordName == null ? "RECORD" : recordName, fields);
    }

    // ------------------------------------------------------------------ helpers

    private static Field buildField(String name, int level, int offset, String pic, String sign, int line)
            throws CopybookException {
        String expanded = expand(pic, line);
        boolean signed = expanded.startsWith("S");
        if (signed) {
            expanded = expanded.substring(1);
        }
        if (expanded.matches("[XA]+")) {
            return new Field(name, level, offset, expanded.length(), FieldType.ALPHANUMERIC, 0, 0);
        }
        if (!expanded.matches("9*V?9*") || expanded.isEmpty() || expanded.equals("V")) {
            throw new CopybookException("unsupported PICTURE " + pic + " for " + name, line);
        }
        int v = expanded.indexOf('V');
        int scale = v < 0 ? 0 : expanded.length() - v - 1;
        int digits = expanded.replace("V", "").length();
        FieldType type;
        int length = digits;
        if (!signed) {
            type = FieldType.UNSIGNED_NUMERIC;
        } else if ("TRAILING SEPARATE".equals(sign)) {
            type = FieldType.SIGNED_TRAILING_SEPARATE;
            length++;
        } else if ("LEADING SEPARATE".equals(sign)) {
            type = FieldType.SIGNED_LEADING_SEPARATE;
            length++;
        } else {
            type = FieldType.SIGNED_OVERPUNCH;
        }
        return new Field(name, level, offset, length, type, digits, scale);
    }

    /** X(3) -> XXX, S9(5)V99 -> S99999V99. */
    static String expand(String pic, int line) throws CopybookException {
        Matcher m = REPEAT.matcher(pic);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            int n = Integer.parseInt(m.group(2));
            if (n <= 0 || n > 32_000) {
                throw new CopybookException("bad repeat factor in " + pic, line);
            }
            m.appendReplacement(sb, m.group(1).repeat(n));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static String signClause(List<String> t) {
        int i = indexOf(t, "SIGN");
        int lead = indexOf(t, "LEADING");
        int trail = indexOf(t, "TRAILING");
        boolean separate = indexOf(t, "SEPARATE") >= 0;
        if (i < 0 && lead < 0 && trail < 0) {
            return "";
        }
        String where = lead >= 0 ? "LEADING" : "TRAILING";
        return separate ? where + " SEPARATE" : where;
    }

    private static String valueOf(List<String> t) {
        int i = indexOf(t, "VALUE");
        if (i < 0) {
            i = indexOf(t, "VALUES");
        }
        if (i < 0 || i + 1 >= t.size()) {
            return "";
        }
        String v = t.get(i + 1);
        if (v.equalsIgnoreCase("IS") || v.equalsIgnoreCase("ARE")) {
            v = t.get(i + 2);
        }
        return v.replaceAll("^'|'$", "");
    }

    private static int indexOf(List<String> tokens, String word) {
        for (int i = 0; i < tokens.size(); i++) {
            if (tokens.get(i).equalsIgnoreCase(word)) {
                return i;
            }
        }
        return -1;
    }

    private record Statement(List<String> tokens, int line) {
    }

    /** Strip sequence/indicator areas and comments, then split into period-terminated entries. */
    private static List<Statement> toStatements(List<String> lines) {
        List<Statement> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        int startLine = 0;
        for (int i = 0; i < lines.size(); i++) {
            String raw = lines.get(i);
            if (raw.length() > 6 && (raw.charAt(6) == '*' || raw.charAt(6) == '/')) {
                continue;
            }
            String area = raw.length() > 7 ? raw.substring(7, Math.min(raw.length(), 72)) : "";
            if (area.isBlank()) {
                continue;
            }
            if (cur.length() == 0) {
                startLine = i + 1;
            }
            cur.append(' ').append(area.trim());
            String s = cur.toString().trim();
            if (s.endsWith(".")) {
                out.add(new Statement(tokenize(s.substring(0, s.length() - 1)), startLine));
                cur.setLength(0);
            }
        }
        if (cur.length() > 0) {
            out.add(new Statement(tokenize(cur.toString().trim()), startLine));
        }
        return out;
    }

    private static List<String> tokenize(String s) {
        List<String> tokens = new ArrayList<>();
        Matcher m = Pattern.compile("'[^']*'|\\S+").matcher(s);
        while (m.find()) {
            tokens.add(m.group());
        }
        return tokens;
    }
}
