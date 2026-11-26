package com.portroyal.ims;

import com.portroyal.copybook.CopybookException;
import com.portroyal.fileaid.FileAid;
import com.portroyal.util.LabPaths;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Builds CUSTDB (CUSTOMER -> ACCOUNT -> TXN) from the batch datasets - the lab's
 * equivalent of an IMS reload (DFSURGL0) after the nightly cycle.
 */
public final class ImsLoader {
    private ImsLoader() {
    }

    public static DliDatabase loadCustdb(String hlq) throws CopybookException, DliException {
        DliDatabase db = new DliDatabase(Dbd.custdb());
        Pcb pcb = db.pcb();
        FileAid cust = FileAid.forCopybook("CUSTREC");
        FileAid acct = FileAid.forCopybook("ACCTREC");
        FileAid log = FileAid.forCopybook("TXNLOG");

        for (Map<String, Object> c : cust.load(LabPaths.dataset(hlq + ".CUST.PROFILE"))) {
            Map<String, String> f = new LinkedHashMap<>();
            f.put("CUSTID", (String) c.get("CUST-ID"));
            f.put("NAME", (String) c.get("CUST-NAME"));
            f.put("CITY", (String) c.get("CUST-CITY"));
            f.put("PROV", (String) c.get("CUST-PROV"));
            f.put("SINCE", (String) c.get("CUST-SINCE"));
            f.put("SEGMENT", (String) c.get("CUST-SEGMENT"));
            db.isrt(pcb, "CUSTOMER", f);
        }
        Path master = LabPaths.dataset(hlq + ".ACCT.MASTER.NEW");
        if (!Files.exists(master)) {
            master = LabPaths.dataset(hlq + ".ACCT.MASTER");
        }
        Map<String, String> custOf = new java.util.HashMap<>();
        for (Map<String, Object> a : acct.load(master)) {
            custOf.put((String) a.get("ACCT-ID"), (String) a.get("ACCT-CUST-ID"));
            Map<String, String> f = new LinkedHashMap<>();
            f.put("ACCTID", (String) a.get("ACCT-ID"));
            f.put("TYPE", (String) a.get("ACCT-TYPE"));
            f.put("STATUS", (String) a.get("ACCT-STATUS"));
            f.put("BALANCE", ((BigDecimal) a.get("ACCT-BAL")).toPlainString());
            db.isrt(pcb, "ACCOUNT", f, "CUSTOMER(CUSTID =" + a.get("ACCT-CUST-ID") + ")");
        }
        Path txnlog = LabPaths.dataset(hlq + ".ACCT.TXNLOG");
        if (Files.exists(txnlog)) {
            for (Map<String, Object> t : log.load(txnlog)) {
                Map<String, String> f = new LinkedHashMap<>();
                f.put("TXNSEQ", String.format("%06d", ((BigDecimal) t.get("LOG-SEQ")).intValue()));
                f.put("CODE", (String) t.get("LOG-CODE"));
                f.put("AMOUNT", ((BigDecimal) t.get("LOG-AMT")).toPlainString());
                f.put("DATE", (String) t.get("LOG-DATE"));
                // fully qualified path, as an IMS program would code it (direct key access at each level)
                db.isrt(pcb, "TXN", f, "CUSTOMER(CUSTID =" + custOf.get((String) t.get("LOG-ACCT-ID")) + ")",
                        "ACCOUNT(ACCTID =" + t.get("LOG-ACCT-ID") + ")");
            }
        }
        return db;
    }
}
