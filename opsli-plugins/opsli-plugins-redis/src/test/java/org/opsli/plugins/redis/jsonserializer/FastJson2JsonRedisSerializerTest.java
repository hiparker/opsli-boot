package org.opsli.plugins.redis.jsonserializer;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class FastJson2JsonRedisSerializerTest {

    private final FastJson2JsonRedisSerializer<Object> serializer =
            new FastJson2JsonRedisSerializer<>(Object.class);

    @Test
    void readsExistingJsonValues() {
        byte[] cached = "{\"code\":\"0012\",\"name\":\"上海\"}".getBytes(StandardCharsets.UTF_8);
        assertEquals(Map.of("code", "0012", "name", "上海"), serializer.deserialize(cached));
    }

    @Test
    void preservesNumericStringsAndCounters() {
        assertEquals("0012", serializer.deserialize(serializer.serialize("0012")));
        assertEquals(12, serializer.deserialize(serializer.serialize(12)));
    }

    @Test
    void preservesEmptyCacheEntries() {
        assertNull(serializer.deserialize(null));
        assertNull(serializer.deserialize(serializer.serialize(null)));
    }
}
