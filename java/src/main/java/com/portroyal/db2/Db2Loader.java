package com.portroyal.db2;

import com.portroyal.copybook.CopybookException;
import com.portroyal.fileaid.FileAid;
import com.portroyal.util.LabPaths;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/**
 * DB2 LOAD step of the nightly cycle: (re)creates the PRQE schema from
 * db2/ddl.sql and loads ACCOUNT and TXN_HISTORY from the batch outputs.
 * Uses plain JDBC, so it runs against IBM Db2 (jcc driver) or H2 in MODE=DB2.
 */
public final class Db2Loader {
    private static final DateTimeFormatter YMD = DateTimeFormatter.BASIC_ISO_DATE;

    private final Connection con;

    public Db2Loader(Connection con) {
        this.con = con;
    }

    public void createSchema() throws SQLException {
        String ddl;
        try (InputStream in = Db2Loader.class.getResourceAsStream("/db2/ddl.sql")) {
            if (in == null) {
                throw new SQLException("db2/ddl.sql missing from classpath");
            }
            ddl = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new SQLException(e);
        }
        // remove "--" comments BEFORE splitting: a comment may itself contain a ';'
        String sqlOnly = ddl.replaceAll("(?m)--.*$", "");
        try (Statement st = con.createStatement()) {
            for (String sql : sqlOnly.split(";")) {
                String s = sql.trim();
                if (s.isEmpty()) {
                    continue;
                }
                try {
                    st.execute(s);
                } catch (SQLException e) {
                    // DROP of a table that does not exist yet, or CREATE SCHEMA that exists: ignore
                    if (!s.toUpperCase().startsWith("DROP") && !s.toUpperCase().startsWith("CREATE SCHEMA")) {
                        throw e;
                    }
                }
            }
        }
    }

    /** Loads ACCOUNT from the new master and TXN_HISTORY from the TXNLOG. Returns {accounts, txns}. */
    public int[] load(String hlq) throws SQLException, CopybookException {
        int accounts = 0;
        int txns = 0;
        boolean auto = con.getAutoCommit();
        con.setAutoCommit(false);
        try (PreparedStatement pa = con.prepareStatement(
                "INSERT INTO PRQE.ACCOUNT (ACCT_ID, CUST_ID, ACCT_TYPE, STATUS, NAME, BALANCE, OD_LIMIT, LAST_TXN_DATE) "
                        + "VALUES (?,?,?,?,?,?,?,?)");
             PreparedStatement pt = con.prepareStatement(
                     "INSERT INTO PRQE.TXN_HISTORY (ACCT_ID, SEQ, CODE, AMOUNT, TXN_DATE, CHANNEL, NEW_BALANCE) "
                             + "VALUES (?,?,?,?,?,?,?)")) {
            for (Map<String, Object> a : FileAid.forCopybook("ACCTREC").load(LabPaths.dataset(hlq + ".ACCT.MASTER.NEW"))) {
                pa.setString(1, (String) a.get("ACCT-ID"));
                pa.setString(2, (String) a.get("ACCT-CUST-ID"));
                pa.setString(3, (String) a.get("ACCT-TYPE"));
                pa.setString(4, (String) a.get("ACCT-STATUS"));
                pa.setString(5, (String) a.get("ACCT-NAME"));
                pa.setBigDecimal(6, (BigDecimal) a.get("ACCT-BAL"));
                pa.setBigDecimal(7, (BigDecimal) a.get("ACCT-OD-LIMIT"));
                pa.setDate(8, date((String) a.get("ACCT-LAST-TXN-DATE")));
                pa.addBatch();
                accounts++;
            }
            pa.executeBatch();
            for (Map<String, Object> t : FileAid.forCopybook("TXNLOG").load(LabPaths.dataset(hlq + ".ACCT.TXNLOG"))) {
                pt.setString(1, (String) t.get("LOG-ACCT-ID"));
                pt.setInt(2, ((BigDecimal) t.get("LOG-SEQ")).intValue());
                pt.setString(3, (String) t.get("LOG-CODE"));
                pt.setBigDecimal(4, (BigDecimal) t.get("LOG-AMT"));
                pt.setDate(5, date((String) t.get("LOG-DATE")));
                pt.setString(6, (String) t.get("LOG-CHANNEL"));
                pt.setBigDecimal(7, (BigDecimal) t.get("LOG-NEW-BAL"));
                pt.addBatch();
                txns++;
            }
            pt.executeBatch();
            con.commit();
        } catch (SQLException | CopybookException e) {
            con.rollback();
            throw e;
        } finally {
            con.setAutoCommit(auto);
        }
        return new int[] {accounts, txns};
    }

    private static Date date(String ymd) {
        return ymd == null || ymd.isBlank() ? null : Date.valueOf(LocalDate.parse(ymd, YMD));
    }
}
