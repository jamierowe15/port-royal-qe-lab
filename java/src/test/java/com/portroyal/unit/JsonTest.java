package com.portroyal.unit;

import com.portroyal.util.Json;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JsonTest {
    @Test
    void writesAndParsesNestedStructures() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("a", "x\"y");
        m.put("n", new BigDecimal("-505.00"));
        m.put("l", List.of(1, true));
        String s = Json.write(m);
        assertThat(s).isEqualTo("{\"a\":\"x\\\"y\",\"n\":-505.00,\"l\":[1,true]}");
        Map<String, Object> back = Json.parseObject(s);
        assertThat(back.get("a")).isEqualTo("x\"y");
        assertThat((BigDecimal) back.get("n")).isEqualByComparingTo("-505");
    }

    @Test
    void malformedJsonFailsFast() {
        assertThatThrownBy(() -> Json.parse("{\"amount\": 10,")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Json.parse("{} extra")).isInstanceOf(IllegalArgumentException.class);
    }
}
