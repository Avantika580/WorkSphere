package com.worksphere.backend.realtime;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class JsonTest {

    @Test
    void escapesQuotesBackslashesAndControlCharacters() {
        assertEquals("\"a\\\"b\\\\c\\nd\"", Json.str("a\"b\\c\nd"));
        assertEquals("\"\\u0001\"", Json.str("\u0001"));
    }

    @Test
    void nullBecomesJsonNull() {
        assertEquals("null", Json.str(null));
    }
}
