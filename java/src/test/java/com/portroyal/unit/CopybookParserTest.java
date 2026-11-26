package com.portroyal.unit;

import com.portroyal.copybook.CopybookException;
import com.portroyal.copybook.CopybookParser;
import com.portroyal.copybook.Field;
import com.portroyal.copybook.FieldType;
import com.portroyal.copybook.Layout;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CopybookParserTest {

    private static List<String> cpy(String... entries) {
        return java.util.Arrays.stream(entries).map(e -> "       " + e).toList();
    }

    @Test
    @DisplayName("offsets and lengths accumulate across group and elementary items")
    void offsets() throws CopybookException {
        Layout l = CopybookParser.parse(cpy(
                "01  REC.",
                "    05  KEY        PIC X(05).",
                "    05  GRP.",
                "        10  AMT    PIC S9(5)V99 SIGN TRAILING SEPARATE.",
                "        10  QTY    PIC 9(03).",
                "    05  FILLER     PIC X(10)."));
        assertThat(l.getRecordName()).isEqualTo("REC");
        assertThat(l.getRecordLength()).isEqualTo(5 + 8 + 3 + 10);
        Field amt = l.get("AMT");
        assertThat(amt.getStart()).isEqualTo(6);
        assertThat(amt.getLength()).isEqualTo(8);
        assertThat(amt.getScale()).isEqualTo(2);
        assertThat(amt.getType()).isEqualTo(FieldType.SIGNED_TRAILING_SEPARATE);
        assertThat(l.fieldNames()).containsExactly("KEY", "AMT", "QTY");
    }

    @ParameterizedTest(name = "{0} -> {1} bytes, type {2}")
    @CsvSource({
            "X(10),10,ALPHANUMERIC",
            "9(07)V99,9,UNSIGNED_NUMERIC",
            "S9(4),4,SIGNED_OVERPUNCH",
            "XXX,3,ALPHANUMERIC"})
    void pictures(String pic, int len, FieldType type) throws CopybookException {
        Layout l = CopybookParser.parse(cpy("01 R.", "   05 F PIC " + pic + "."));
        assertThat(l.get("F").getLength()).isEqualTo(len);
        assertThat(l.get("F").getType()).isEqualTo(type);
    }

    @Test
    void occursExpandsElementaryItems() throws CopybookException {
        Layout l = CopybookParser.parse(cpy("01 R.", "   05 MONTH-AMT PIC 9(5) OCCURS 3 TIMES."));
        assertThat(l.fieldNames()).containsExactly("MONTH-AMT-1", "MONTH-AMT-2", "MONTH-AMT-3");
        assertThat(l.get("MONTH-AMT-3").getStart()).isEqualTo(11);
    }

    @Test
    void conditionNamesAttachToTheirField() throws CopybookException {
        Layout l = CopybookParser.parse(cpy("01 R.", "   05 STATUS PIC X.", "      88 ACTIVE VALUE 'A'.", "      88 CLOSED VALUE 'C'."));
        assertThat(l.get("STATUS").getConditions()).containsEntry("ACTIVE", "A").containsEntry("CLOSED", "C");
    }

    @Test
    void commentsAndSequenceAreaAreIgnored() throws CopybookException {
        Layout l = CopybookParser.parse(List.of(
                "000100*  THIS IS A COMMENT",
                "000200 01  R.",
                "000300     05  A  PIC X(2)."));
        assertThat(l.getRecordLength()).isEqualTo(2);
    }

    @Test
    void unsupportedPictureReportsTheLine() {
        assertThatThrownBy(() -> CopybookParser.parse(cpy("01 R.", "   05 F PIC Z(5)9.")))
                .isInstanceOf(CopybookException.class)
                .hasMessageContaining("line 2")
                .hasMessageContaining("unsupported PICTURE");
    }

    @Test
    void redefinesIsRejectedClearly() {
        assertThatThrownBy(() -> CopybookParser.parse(cpy("01 R.", "   05 A PIC X(2).", "   05 B REDEFINES A PIC 9(2).")))
                .isInstanceOf(CopybookException.class)
                .hasMessageContaining("REDEFINES");
    }

    @Test
    void unknownFieldLookupNamesTheCopybook() throws CopybookException {
        Layout l = CopybookParser.parse(cpy("01 R.", "   05 A PIC X."));
        assertThatThrownBy(() -> l.get("NOPE")).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("R");
    }
}
