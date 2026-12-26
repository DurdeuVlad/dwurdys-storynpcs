package com.storynpcs.domain.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ItemKindTest {

    @Test
    @DisplayName("An item is written like in /give, and ids without a namespace are Minecraft's")
    void text() throws Exception {
        assertEquals(ItemKind.EMERALD, ItemKind.of("emerald"));
        ItemKind token = ItemKind.of("mymod:coin{\"minecraft:rarity\":\"epic\"}");
        assertEquals("mymod:coin", token.itemId().toString());
        assertEquals("{\"minecraft:rarity\":\"epic\"}", token.data());
        var json = new ObjectMapper();
        assertEquals(token, json.readValue(json.writeValueAsString(token), ItemKind.class));
        assertEquals("\"minecraft:emerald\"", json.writeValueAsString(ItemKind.EMERALD));
    }

    @Test
    void refusesWhatIsNoItem() {
        for (String bad : new String[] {"", " ", "no item", "{}", "a:b:c"}) {
            assertThrows(IllegalArgumentException.class, () -> ItemKind.of(bad), bad);
        }
    }
}
