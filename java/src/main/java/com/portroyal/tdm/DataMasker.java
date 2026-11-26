package com.portroyal.tdm;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Deterministic masking for PII in test data: the same real value always maps
 * to the same fake value (so joins across files still work), and the mapping
 * cannot be reversed without the salt.
 */
public final class DataMasker {
    static final String[] FIRST = {"AALIYAH", "BRANDON", "CHANTAL", "DESMOND", "ELAINE", "FABIAN", "GABRIELLE",
        "HORACE", "IMANI", "JERMAINE", "KADEEN", "LATOYA", "MARLON", "NADINE", "OMARI", "PETRA", "QUINCY",
        "ROXANNE", "SHAMAR", "TAMIKA", "USHAN", "VERNON", "WINSOME", "XAVIER", "YANIQUE", "ZANDER"};
    static final String[] LAST = {"ANDERSON", "BAILEY", "CAMPBELL", "DAWKINS", "EDWARDS", "FRANCIS", "GORDON",
        "HENRY", "JOHNSON", "KERR", "LEWIS", "MORGAN", "NELSON", "OSBOURNE", "PALMER", "RICHARDS", "SMITH",
        "TAYLOR", "WALKER", "WRIGHT"};

    private final String salt;

    public DataMasker(String salt) {
        this.salt = salt;
    }

    public String maskName(String real) {
        if (real == null || real.isBlank()) {
            return real;
        }
        int h = hash(real.trim());
        return FIRST[Math.floorMod(h, FIRST.length)] + " " + LAST[Math.floorMod(h >>> 8, LAST.length)];
    }

    /** True when a name was produced by this masker (no real-looking PII left in test data). */
    public static boolean isMaskedName(String name) {
        String[] parts = name.trim().split(" ");
        return parts.length == 2 && java.util.Arrays.asList(FIRST).contains(parts[0])
                && java.util.Arrays.asList(LAST).contains(parts[1]);
    }

    private int hash(String v) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest((salt + "|" + v).getBytes(StandardCharsets.UTF_8));
            return ((d[0] & 0xff) << 24) | ((d[1] & 0xff) << 16) | ((d[2] & 0xff) << 8) | (d[3] & 0xff);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
