/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.opencode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class JsonTest {

    @Test
    void parsesObjectsArraysAndEscapes() {
        Object parsed = Json.parse("{\"a\":1,\"b\":[true,false,null,\"x\\ny\"],\"c\":{\"d\":-2.5},\"u\":\"\\u3042\"}");
        Map<String, Object> map = Json.map(parsed);
        assertEquals(1L, map.get("a"));
        List<Object> list = Json.list(map.get("b"));
        assertEquals(Boolean.TRUE, list.get(0));
        assertEquals(Boolean.FALSE, list.get(1));
        assertNull(list.get(2));
        assertEquals("x\ny", list.get(3));
        assertEquals(-2.5, Json.map(map.get("c")).get("d"));
        assertEquals("あ", map.get("u"));
    }

    @Test
    void writesCompactAndPrettyJson() {
        Map<String, Object> value = Json.object("text", "hi \"there\"\n", "files", List.of(Json.object("uri", "file:///a")));
        assertEquals("{\"text\":\"hi \\\"there\\\"\\n\",\"files\":[{\"uri\":\"file:///a\"}]}", Json.write(value));
        assertTrue(Json.pretty(value).contains("\n"));
        assertEquals(value.get("files"), Json.parse(Json.write(value)) instanceof Map<?, ?> m ? m.get("files") : null);
    }

    @Test
    void omitsNullPairValuesInObjectHelper() {
        assertTrue(Json.object("a", null, "b", "c").size() == 1);
    }

    @Test
    void rejectsInvalidJson() {
        assertThrows(IllegalArgumentException.class, () -> Json.parse("{\"a\":"));
        assertThrows(IllegalArgumentException.class, () -> Json.parse("\"unterminated"));
    }
}
