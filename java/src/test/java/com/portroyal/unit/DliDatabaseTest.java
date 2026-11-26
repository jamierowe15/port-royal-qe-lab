package com.portroyal.unit;

import com.portroyal.ims.Dbd;
import com.portroyal.ims.DliDatabase;
import com.portroyal.ims.DliException;
import com.portroyal.ims.Pcb;
import com.portroyal.ims.Segment;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DliDatabaseTest {
    private DliDatabase db;
    private Pcb pcb;

    @BeforeEach
    void load() throws DliException {
        db = new DliDatabase(Dbd.custdb());
        pcb = db.pcb();
        db.isrt(pcb, "CUSTOMER", Map.of("CUSTID", "C2"));
        db.isrt(pcb, "CUSTOMER", Map.of("CUSTID", "C1"));
        db.isrt(pcb, "ACCOUNT", Map.of("ACCTID", "A2"), "CUSTOMER(CUSTID =C1)");
        db.isrt(pcb, "ACCOUNT", Map.of("ACCTID", "A1"), "CUSTOMER(CUSTID =C1)");
        db.isrt(pcb, "ACCOUNT", Map.of("ACCTID", "A3"), "CUSTOMER(CUSTID =C2)");
        pcb = db.pcb();
    }

    @Test
    void rootsAndChildrenAreKeptInKeySequence() {
        assertThat(db.hierarchicSequence().stream().map(s -> s.key()).toList())
                .containsExactly("C1", "A1", "A2", "C2", "A3");
    }

    @Test
    void gnpStopsAtTheEndOfTheParent() throws DliException {
        db.gu(pcb, "CUSTOMER(CUSTID =C1)");
        assertThat(db.gnp(pcb, "ACCOUNT").map(Segment::key)).contains("A1");
        assertThat(db.gnp(pcb, "ACCOUNT").map(Segment::key)).contains("A2");
        assertThat(db.gnp(pcb, "ACCOUNT")).isEmpty();
        assertThat(pcb.getStatus()).isEqualTo("GE");
    }

    @Test
    void qualifiedGnWithRelationalOperator() throws DliException {
        assertThat(db.gn(pcb, "ACCOUNT(ACCTID >A1)").map(Segment::key)).contains("A2");
        assertThat(db.gn(pcb, "ACCOUNT(ACCTID >A1)").map(Segment::key)).contains("A3");
        assertThat(db.gn(pcb, "ACCOUNT(ACCTID >A1)")).isEmpty();
        assertThat(pcb.getStatus()).isEqualTo("GB");
    }

    @Test
    void gnpWithoutParentageIsGp() throws DliException {
        db.gnp(pcb, "ACCOUNT");
        assertThat(pcb.getStatus()).isEqualTo("GP");
    }

    @Test
    void insertUnderMissingParentIsGe() throws DliException {
        db.isrt(pcb, "ACCOUNT", Map.of("ACCTID", "A9"), "CUSTOMER(CUSTID =C9)");
        assertThat(pcb.getStatus()).isEqualTo("GE");
    }

    @Test
    void badSsaRaisesAj() {
        DliException e = org.junit.jupiter.api.Assertions.assertThrows(DliException.class, () -> db.gu(pcb, "NOSUCHSEG"));
        assertThat(e.getStatus()).isEqualTo("AJ");
        assertThatThrownBy(() -> db.gu(pcb, "CUSTOMER(CUSTID ~C1)")).isInstanceOf(DliException.class);
    }

    @Test
    void deleteRemovesDependents() throws DliException {
        db.ghu(pcb, "CUSTOMER(CUSTID =C1)");
        db.dlet(pcb);
        assertThat(db.count("ACCOUNT")).isEqualTo(1);
        assertThat(db.count("CUSTOMER")).isEqualTo(1);
    }
}
