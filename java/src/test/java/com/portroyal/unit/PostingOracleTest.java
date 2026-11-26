package com.portroyal.unit;

import com.portroyal.tdm.PostingOracle;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** TDD for the oracle itself: BR-04 boundary written as tests first. */
class PostingOracleTest {

    private static Map<String, Object> acct(String id, String bal, String od) {
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("ACCT-ID", id);
        a.put("ACCT-STATUS", "A");
        a.put("ACCT-BAL", new BigDecimal(bal));
        a.put("ACCT-OD-LIMIT", new BigDecimal(od));
        a.put("ACCT-LAST-TXN-DATE", "20261120");
        return a;
    }

    private static Map<String, Object> wd(String id, int seq, String amt) {
        Map<String, Object> t = new LinkedHashMap<>();
        t.put("TRN-ACCT-ID", id);
        t.put("TRN-SEQ", BigDecimal.valueOf(seq));
        t.put("TRN-CODE", "WD");
        t.put("TRN-AMT", new BigDecimal(amt));
        t.put("TRN-DATE", "20261126");
        return t;
    }

    @Test
    void withdrawalEqualToAvailableIsAllowed() {
        var r = PostingOracle.run(List.of(acct("A1", "100.00", "50.00")), List.of(wd("A1", 1, "150.00")));
        assertThat(r.rejectReasons()).isEmpty();
        assertThat((BigDecimal) r.newMaster().get("A1").get("ACCT-BAL")).isEqualByComparingTo("-50.00");
    }

    @Test
    void oneCentOverIsRejectedR004() {
        var r = PostingOracle.run(List.of(acct("A1", "100.00", "50.00")), List.of(wd("A1", 1, "150.01")));
        assertThat(r.rejectReasons()).containsEntry("A1/1", "R004");
        assertThat(r.newMaster().get("A1").get("ACCT-LAST-TXN-DATE")).isEqualTo("20261120");
    }

    @Test
    void transactionsAreAppliedInSequenceOrder() {
        var r = PostingOracle.run(List.of(acct("A1", "0.00", "0.00")),
                List.of(wd("A1", 2, "10.00"), Map.of("TRN-ACCT-ID", "A1", "TRN-SEQ", BigDecimal.ONE, "TRN-CODE", "DP",
                        "TRN-AMT", new BigDecimal("10.00"), "TRN-DATE", "20261126")));
        assertThat(r.rejectReasons()).isEmpty();
        assertThat((BigDecimal) r.newMaster().get("A1").get("ACCT-BAL")).isEqualByComparingTo("0.00");
    }
}
