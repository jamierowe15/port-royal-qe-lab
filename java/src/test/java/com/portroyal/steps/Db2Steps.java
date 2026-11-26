package com.portroyal.steps;

import com.portroyal.copybook.CopybookException;
import com.portroyal.db2.Db2Loader;
import com.portroyal.support.ScenarioContext;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.math.BigDecimal;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * DB2 checks. Default target is H2 in MODE=DB2 (in memory); point at a real Db2 with
 * -Pdb2 -Ddb2.url=jdbc:db2://localhost:50000/PRQEDB -Ddb2.user=db2inst1 -Ddb2.password=...
 */
public class Db2Steps {
    private final ScenarioContext ctx;

    public Db2Steps(ScenarioContext ctx) {
        this.ctx = ctx;
    }

    @Given("the DB2 LOAD step has run")
    public void load() throws SQLException, CopybookException {
        String url = System.getProperty("db2.url", "jdbc:h2:mem:prqedb;MODE=DB2;DB_CLOSE_DELAY=-1");
        ctx.db2 = DriverManager.getConnection(url, System.getProperty("db2.user", "sa"), System.getProperty("db2.password", ""));
        Db2Loader loader = new Db2Loader(ctx.db2);
        loader.createSchema();
        int[] n = loader.load(BatchSteps.HLQ);
        ctx.scenario.log("DB2 LOAD: " + n[0] + " ACCOUNT rows, " + n[1] + " TXN_HISTORY rows into " + ctx.db2.getMetaData().getDatabaseProductName());
    }

    private long count(String sql) throws SQLException {
        try (Statement st = ctx.db2.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        }
    }

    @Then("table {word} has {int} rows")
    public void rows(String table, int expected) throws SQLException {
        if (!table.matches("PRQE\\.[A-Z_]+")) {
            throw new IllegalArgumentException("unexpected table name " + table);
        }
        assertThat(count("SELECT COUNT(*) FROM " + table)).isEqualTo(expected);
    }

    @Then("the sum of BALANCE in PRQE.ACCOUNT equals the sum of ACCT-BAL in {word}")
    public void balancesReconcile(String dsn) throws SQLException, CopybookException {
        BigDecimal fileTotal = BatchSteps.newMaster().values().stream()
                .map(a -> (BigDecimal) a.get("ACCT-BAL")).reduce(BigDecimal.ZERO, BigDecimal::add);
        try (Statement st = ctx.db2.createStatement(); ResultSet rs = st.executeQuery("SELECT SUM(BALANCE) FROM PRQE.ACCOUNT")) {
            rs.next();
            assertThat(rs.getBigDecimal(1)).isEqualByComparingTo(fileTotal);
        }
    }

    @Then("the SQL {string} returns:")
    public void sqlReturns(String sql, List<String> expected) throws SQLException {
        List<String> actual = new ArrayList<>();
        try (Statement st = ctx.db2.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                actual.add(rs.getString(1).trim());
            }
        }
        assertThat(actual).containsExactlyElementsOf(expected);
    }

    @Then("TXN_HISTORY for account {word} has {int} rows and the last NEW_BALANCE is {bigdecimal}")
    public void history(String acct, int rows, BigDecimal last) throws SQLException {
        try (PreparedStatement ps = ctx.db2.prepareStatement(
                "SELECT COUNT(*) FROM PRQE.TXN_HISTORY WHERE ACCT_ID = ?")) {
            ps.setString(1, acct);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                assertThat(rs.getInt(1)).isEqualTo(rows);
            }
        }
        try (PreparedStatement ps = ctx.db2.prepareStatement(
                "SELECT NEW_BALANCE FROM PRQE.TXN_HISTORY WHERE ACCT_ID = ? ORDER BY SEQ DESC FETCH FIRST 1 ROW ONLY")) {
            ps.setString(1, acct);
            try (ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getBigDecimal(1)).isEqualByComparingTo(last);
            }
        }
    }

    @When("a TXN_HISTORY row is inserted for account {word}")
    public void insertOrphan(String acct) {
        try (PreparedStatement ps = ctx.db2.prepareStatement(
                "INSERT INTO PRQE.TXN_HISTORY (ACCT_ID, SEQ, CODE, AMOUNT, TXN_DATE, CHANNEL, NEW_BALANCE) "
                        + "VALUES (?, 1, 'DP', 1.00, DATE '2026-11-26', 'ATM', 1.00)")) {
            ps.setString(1, acct);
            ps.executeUpdate();
            ctx.lastSqlError = null;
        } catch (SQLException e) {
            ctx.lastSqlError = e;
        }
    }

    @When("account {word} is updated to status {string}")
    public void badStatus(String acct, String status) {
        try (PreparedStatement ps = ctx.db2.prepareStatement("UPDATE PRQE.ACCOUNT SET STATUS = ? WHERE ACCT_ID = ?")) {
            ps.setString(1, status);
            ps.setString(2, acct);
            ps.executeUpdate();
            ctx.lastSqlError = null;
        } catch (SQLException e) {
            ctx.lastSqlError = e;
        }
    }

    @Then("DB2 rejects it with an SQLSTATE starting {string}")
    public void sqlState(String prefix) {
        assertThat(ctx.lastSqlError).as("an SQL error was expected").isInstanceOf(SQLException.class);
        String state = ((SQLException) ctx.lastSqlError).getSQLState();
        ctx.scenario.log("SQLSTATE " + state + ": " + ctx.lastSqlError.getMessage());
        assertThat(state).startsWith(prefix);
    }
}
