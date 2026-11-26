package com.portroyal.tdm;

import com.portroyal.copybook.CopybookException;
import com.portroyal.copybook.RecordCodec;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Independent test oracle for ACCTUPD: implements business rules BR-01..BR-08
 * from the requirements (docs/requirements.md) in Java, so the expected new
 * master can be computed for any generated data set and compared field by field
 * with what the COBOL program actually produced.
 */
public final class PostingOracle {

    public record Result(Map<String, Map<String, Object>> newMaster,
                         List<Map<String, Object>> posted,
                         Map<String, String> rejectReasons) {   // "ACCT/SEQ" -> reason code
        public int postedCount() { return posted.size(); }
        public int rejectedCount() { return rejectReasons.size(); }
    }

    private PostingOracle() {
    }

    /** Decode raw transaction records leniently: a non-numeric amount is kept as its raw text (BR-07). */
    public static List<Map<String, Object>> decodeTrans(List<String> raw, RecordCodec codec) throws CopybookException {
        List<Map<String, Object>> out = new ArrayList<>();
        for (String r : raw) {
            try {
                out.add(codec.decode(r));
            } catch (CopybookException e) {
                String amount = codec.raw(r, "TRN-AMT");
                Map<String, Object> t = codec.decode(codec.with(r, "TRN-AMT", "0"));
                t.put("TRN-AMT", amount);
                out.add(t);
            }
        }
        return out;
    }

    public static String key(Object acct, Object seq) {
        return acct + "/" + new BigDecimal(seq.toString()).toBigInteger();
    }

    public static Result run(List<Map<String, Object>> master, List<Map<String, Object>> trans) {
        Map<String, Map<String, Object>> accounts = new TreeMap<>();
        for (Map<String, Object> m : master) {
            accounts.put((String) m.get("ACCT-ID"), new LinkedHashMap<>(m));
        }
        List<Map<String, Object>> sorted = new ArrayList<>(trans);
        sorted.sort(Comparator.comparing((Map<String, Object> t) -> (String) t.get("TRN-ACCT-ID"))
                .thenComparing(t -> (BigDecimal) t.get("TRN-SEQ")));
        List<Map<String, Object>> posted = new ArrayList<>();
        Map<String, String> rejects = new LinkedHashMap<>();

        for (Map<String, Object> t : sorted) {
            String id = (String) t.get("TRN-ACCT-ID");
            String key = key(id, t.get("TRN-SEQ"));
            Map<String, Object> a = accounts.get(id);
            String reason = null;
            if (a == null) {
                reason = "R001";                                    // BR-01
            } else if ("C".equals(a.get("ACCT-STATUS"))) {
                reason = "R002";                                    // BR-02
            } else if ("F".equals(a.get("ACCT-STATUS"))) {
                reason = "R003";                                    // BR-03
            } else if (!(t.get("TRN-AMT") instanceof BigDecimal)) {
                reason = "R007";                                    // BR-07
            } else {
                BigDecimal amt = (BigDecimal) t.get("TRN-AMT");
                BigDecimal bal = (BigDecimal) a.get("ACCT-BAL");
                switch (String.valueOf(t.get("TRN-CODE"))) {
                    case "DP" -> a.put("ACCT-BAL", bal.add(amt));
                    case "WD" -> {                                  // BR-04 (<= available is allowed)
                        BigDecimal available = bal.add((BigDecimal) a.get("ACCT-OD-LIMIT"));
                        if (amt.compareTo(available) > 0) {
                            reason = "R004";
                        } else {
                            a.put("ACCT-BAL", bal.subtract(amt));
                        }
                    }
                    case "FE" -> a.put("ACCT-BAL", bal.subtract(amt));
                    case "CL" -> {                                  // BR-05
                        if (bal.signum() == 0) {
                            a.put("ACCT-STATUS", "C");
                        } else {
                            reason = "R005";
                        }
                    }
                    default -> reason = "R006";                     // BR-06
                }
            }
            if (reason == null) {
                a.put("ACCT-LAST-TXN-DATE", t.get("TRN-DATE"));     // BR-08
                Map<String, Object> p = new LinkedHashMap<>(t);
                p.put("NEW-BAL", a.get("ACCT-BAL"));
                posted.add(p);
            } else {
                rejects.put(key, reason);
            }
        }
        return new Result(accounts, posted, rejects);
    }
}
