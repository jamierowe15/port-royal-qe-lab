package com.portroyal.api;

import com.portroyal.copybook.CopybookException;
import com.portroyal.fileaid.FileAid;
import com.portroyal.ims.DliDatabase;
import com.portroyal.ims.DliException;
import com.portroyal.ims.ImsLoader;
import com.portroyal.ims.Pcb;
import com.portroyal.ims.Segment;
import com.portroyal.util.Json;
import com.portroyal.util.LabPaths;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Business layer shared by the REST API and the green-screen host: reads the host datasets and IMS. */
public final class AccountService {
    private final String hlq;
    private final Map<String, List<BigDecimal>> holds = new ConcurrentHashMap<>();
    private final AtomicInteger holdSeq = new AtomicInteger();
    private volatile DliDatabase custdb;

    public AccountService(String hlq) {
        this.hlq = hlq;
    }

    public String getHlq() { return hlq; }

    private Path masterDataset() {
        Path p = LabPaths.dataset(hlq + ".ACCT.MASTER.NEW");
        return Files.exists(p) ? p : LabPaths.dataset(hlq + ".ACCT.MASTER");
    }

    public Optional<Map<String, Object>> account(String acctId) throws CopybookException {
        FileAid fa = FileAid.forCopybook("ACCTREC");
        for (Map<String, Object> a : fa.load(masterDataset())) {
            if (acctId.equals(a.get("ACCT-ID"))) {
                return Optional.of(a);
            }
        }
        return Optional.empty();
    }

    public BigDecimal held(String acctId) {
        return holds.getOrDefault(acctId, List.of()).stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** BR-04 applied online: available = balance + overdraft limit - holds. */
    public BigDecimal available(Map<String, Object> a) {
        return ((BigDecimal) a.get("ACCT-BAL")).add((BigDecimal) a.get("ACCT-OD-LIMIT"))
                .subtract(held((String) a.get("ACCT-ID")));
    }

    public synchronized String placeHold(String acctId, BigDecimal amount) {
        holds.computeIfAbsent(acctId, k -> new ArrayList<>()).add(amount);
        return String.format("H%06d", holdSeq.incrementAndGet());
    }

    public static String statusText(String code) {
        return switch (code) {
            case "A" -> "ACTIVE";
            case "C" -> "CLOSED";
            case "F" -> "FROZEN";
            default -> "UNKNOWN";
        };
    }

    public static String isoDate(String ymd) {
        return ymd == null || ymd.length() != 8 ? null : ymd.substring(0, 4) + "-" + ymd.substring(4, 6) + "-" + ymd.substring(6);
    }

    public Map<String, Object> accountJson(Map<String, Object> a) {
        Map<String, Object> j = new LinkedHashMap<>();
        j.put("acctId", a.get("ACCT-ID"));
        j.put("custId", a.get("ACCT-CUST-ID"));
        j.put("type", a.get("ACCT-TYPE"));
        j.put("status", a.get("ACCT-STATUS"));
        j.put("statusText", statusText((String) a.get("ACCT-STATUS")));
        j.put("name", a.get("ACCT-NAME"));
        j.put("balance", a.get("ACCT-BAL"));
        j.put("odLimit", a.get("ACCT-OD-LIMIT"));
        j.put("held", held((String) a.get("ACCT-ID")).setScale(2));
        j.put("available", available(a));
        j.put("lastTxnDate", isoDate((String) a.get("ACCT-LAST-TXN-DATE")));
        return j;
    }

    // ------------------------------------------------------------------ IMS

    public synchronized DliDatabase custdb() throws CopybookException, DliException {
        if (custdb == null) {
            custdb = ImsLoader.loadCustdb(hlq);
        }
        return custdb;
    }

    public synchronized void reload() {
        custdb = null;
        holds.clear();
    }

    /** GU CUSTOMER then GNP ACCOUNT - the classic "customer with accounts" DL/I path. */
    public Optional<Map<String, Object>> customer(String custId) throws CopybookException, DliException {
        DliDatabase db = custdb();
        Pcb pcb = db.pcb();
        Optional<Segment> root = db.gu(pcb, "CUSTOMER(CUSTID =" + custId + ")");
        if (root.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Object> j = new LinkedHashMap<>();
        Segment c = root.get();
        j.put("custId", c.key());
        j.put("name", c.get("NAME"));
        j.put("city", c.get("CITY"));
        j.put("province", c.get("PROV"));
        j.put("customerSince", isoDate(c.get("SINCE")));
        j.put("segment", c.get("SEGMENT"));
        List<Map<String, Object>> accounts = new ArrayList<>();
        Optional<Segment> s;
        while ((s = db.gnp(pcb, "ACCOUNT")).isPresent()) {
            Map<String, Object> a = new LinkedHashMap<>();
            a.put("acctId", s.get().key());
            a.put("type", s.get().get("TYPE"));
            a.put("status", s.get().get("STATUS"));
            a.put("balance", new BigDecimal(s.get().get("BALANCE")));
            accounts.add(a);
        }
        j.put("accounts", accounts);
        j.put("imsStatus", pcb.getStatus());     // GE after the last GNP, as on a real IMS
        return Optional.of(j);
    }

    // ------------------------------------------------------------------ batch status

    @SuppressWarnings("unchecked")
    public Optional<Map<String, Object>> lastJob(String jobname) {
        Path p = LabPaths.sysout(jobname).resolve("job.json");
        try {
            return Files.exists(p) ? Optional.of(Json.parseObject(Files.readString(p))) : Optional.empty();
        } catch (IOException e) {
            return Optional.empty();
        }
    }
}
