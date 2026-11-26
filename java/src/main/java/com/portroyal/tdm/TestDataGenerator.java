package com.portroyal.tdm;

import com.portroyal.copybook.CopybookException;
import com.portroyal.fileaid.FileAid;
import com.portroyal.util.LabPaths;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Copybook-driven synthetic test data (no production data needed) plus
 * "provisioning" profiles that put a known data set into the test datasets:
 *
 *   smoke      - the hand-built seed records (one per business rule)
 *   regression - seed + 500 generated accounts / 2,000 transactions
 *   volume     - 20,000 accounts / 100,000 transactions for the batch NFR test
 */
public final class TestDataGenerator {

    public static final String HLQ = "PRQE.TEST";
    private static final String[] CODES = {"DP", "DP", "DP", "WD", "WD", "WD", "WD", "FE", "CL", "XX"};
    private static final String[] CHANNELS = {"ATM", "WEB", "MOB", "BCH"};

    private final Random rnd;
    private final DataMasker masker = new DataMasker("port-royal");

    public TestDataGenerator(long seed) {
        this.rnd = new Random(seed);
    }

    public record DataSet(List<String> master, List<String> trans, List<String> customers) {
    }

    public DataSet generate(int accounts, int transactions, int startIndex) throws CopybookException {
        FileAid acct = FileAid.forCopybook("ACCTREC");
        FileAid tran = FileAid.forCopybook("TRANREC");
        FileAid cust = FileAid.forCopybook("CUSTREC");
        List<String> m = new ArrayList<>();
        List<String> c = new ArrayList<>();
        List<String> t = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < accounts; i++) {
            String id = String.format("A%09d", startIndex + i);
            String custId = String.format("C%07d", startIndex + i / 2);
            ids.add(id);
            String name = masker.maskName("CUSTOMER-" + custId);
            Map<String, Object> a = new LinkedHashMap<>();
            a.put("ACCT-ID", id);
            a.put("ACCT-CUST-ID", custId);
            a.put("ACCT-TYPE", rnd.nextBoolean() ? "CHQ" : "SAV");
            int s = rnd.nextInt(100);
            a.put("ACCT-STATUS", s < 90 ? "A" : s < 95 ? "F" : "C");
            a.put("ACCT-NAME", name);
            BigDecimal bal = BigDecimal.valueOf(rnd.nextInt(500_000) - 20_000, 2);
            a.put("ACCT-BAL", "C".equals(a.get("ACCT-STATUS")) ? BigDecimal.ZERO.setScale(2) : bal);
            a.put("ACCT-OD-LIMIT", BigDecimal.valueOf(rnd.nextInt(5) * 25_000L, 2));
            a.put("ACCT-LAST-TXN-DATE", "20261120");
            m.add(acct.getCodec().encode(a));
            if (i % 2 == 0) {
                Map<String, Object> cu = new LinkedHashMap<>();
                cu.put("CUST-ID", custId);
                cu.put("CUST-NAME", name);
                cu.put("CUST-CITY", "TORONTO");
                cu.put("CUST-PROV", "ON");
                cu.put("CUST-SINCE", "20200101");
                cu.put("CUST-SEGMENT", "RTL");
                c.add(cust.getCodec().encode(cu));
            }
        }
        for (int j = 0; j < transactions; j++) {
            Map<String, Object> tr = new LinkedHashMap<>();
            boolean orphan = rnd.nextInt(200) == 0;
            tr.put("TRN-ACCT-ID", orphan ? String.format("A%09d", 900_000_000 + j) : ids.get(rnd.nextInt(ids.size())));
            tr.put("TRN-SEQ", BigDecimal.valueOf(j + 1));
            tr.put("TRN-CODE", CODES[rnd.nextInt(CODES.length)]);
            tr.put("TRN-AMT", BigDecimal.valueOf(rnd.nextInt(300_000), 2));
            tr.put("TRN-DATE", "20261126");
            tr.put("TRN-CHANNEL", CHANNELS[rnd.nextInt(CHANNELS.length)]);
            t.add(tran.getCodec().encode(tr));
        }
        return new DataSet(m, t, c);
    }

    /** Copy the data for a profile into the PRQE.TEST datasets the JCL reads. */
    public static void provision(String profile, long seed) throws CopybookException {
        try {
            var seedDir = LabPaths.datasets().resolve("seed");
            List<String> m = new ArrayList<>(Files.readAllLines(seedDir.resolve("ACCT.MASTER.dat")));
            List<String> t = new ArrayList<>(Files.readAllLines(seedDir.resolve("TRAN.DAILY.dat")));
            List<String> c = new ArrayList<>(Files.readAllLines(seedDir.resolve("CUST.PROFILE.dat")));
            switch (profile.toLowerCase()) {
                case "smoke" -> { }
                case "regression" -> {
                    DataSet d = new TestDataGenerator(seed).generate(500, 2_000, 100_000);
                    m.addAll(d.master());
                    t.addAll(d.trans());
                    c.addAll(d.customers());
                }
                case "volume" -> {
                    DataSet d = new TestDataGenerator(seed).generate(20_000, 100_000, 100_000);
                    m = d.master();
                    t = d.trans();
                    c = d.customers();
                }
                default -> throw new IllegalArgumentException("unknown TDM profile " + profile);
            }
            m.removeIf(String::isEmpty);
            t.removeIf(String::isEmpty);
            c.removeIf(String::isEmpty);
            Files.createDirectories(LabPaths.datasets());
            Files.write(LabPaths.dataset(HLQ + ".ACCT.MASTER"), m);
            Files.write(LabPaths.dataset(HLQ + ".TRAN.DAILY"), t);
            Files.write(LabPaths.dataset(HLQ + ".CUST.PROFILE"), c);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Back up / restore the current test datasets (a TDM "snapshot"). */
    public static void snapshot(String dsn, String toDsn) {
        try {
            Files.copy(LabPaths.dataset(dsn), LabPaths.dataset(toDsn), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
