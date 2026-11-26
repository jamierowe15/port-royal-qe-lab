package com.portroyal.unit;

import com.portroyal.copybook.CopybookException;
import com.portroyal.copybook.CopybookParser;
import com.portroyal.copybook.Layout;
import com.portroyal.copybook.RecordCodec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecordCodecTest {
    private RecordCodec codec;

    @BeforeEach
    void setUp() throws CopybookException {
        Layout l = CopybookParser.parse(List.of(
                "       01 R.",
                "          05 ID    PIC X(4).",
                "          05 BAL   PIC S9(5)V99 SIGN TRAILING SEPARATE.",
                "          05 ZON   PIC S9(3)V9.",
                "          05 QTY   PIC 9(3)."));
        codec = new RecordCodec(l);
    }

    @Test
    void roundTrip() throws CopybookException {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("ID", "AB");
        v.put("BAL", new BigDecimal("-123.45"));
        v.put("ZON", new BigDecimal("12.3"));
        v.put("QTY", 7);
        String rec = codec.encode(v);
        assertThat(rec).isEqualTo("AB  0012345-012C007");
        Map<String, Object> back = codec.decode(rec);
        assertThat(back.get("ID")).isEqualTo("AB");
        assertThat((BigDecimal) back.get("BAL")).isEqualByComparingTo("-123.45");
        assertThat((BigDecimal) back.get("ZON")).isEqualByComparingTo("12.3");
    }

    @ParameterizedTest(name = "overpunch {0} = {1}")
    @CsvSource({
            "012C, 12.3",     // EBCDIC-style positive
            "012L, -12.3",    // EBCDIC-style negative
            "012s, -12.3",    // GnuCOBOL ASCII negative
            "0123, 12.3"})    // unsigned digit
    void overpunchDecoding(String zoned, String expected) throws CopybookException {
        String rec = "AB  0000000+" + zoned + "000";
        assertThat((BigDecimal) codec.decode(rec).get("ZON")).isEqualByComparingTo(expected);
    }

    @Test
    void invalidNumericIsAnS0C7Candidate() {
        assertThatThrownBy(() -> codec.decode("AB  00A0000+0123000"))
                .isInstanceOf(CopybookException.class)
                .hasMessageContaining("BAL")
                .hasMessageContaining("S0C7");
    }

    @Test
    void overflowAndPrecisionAreRejected() {
        assertThatThrownBy(() -> codec.with("AB", "QTY", 1000)).isInstanceOf(CopybookException.class).hasMessageContaining("overflows");
        assertThatThrownBy(() -> codec.with("AB", "BAL", "1.234")).isInstanceOf(CopybookException.class);
        assertThatThrownBy(() -> codec.with("AB", "QTY", -1)).isInstanceOf(CopybookException.class).hasMessageContaining("unsigned");
        assertThatThrownBy(() -> codec.with("AB", "ID", "TOOLONG")).isInstanceOf(CopybookException.class);
    }
}
