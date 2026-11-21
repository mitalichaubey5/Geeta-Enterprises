package com.geeta.enterprises;

import com.geeta.enterprises.util.Dates;
import com.geeta.enterprises.util.Ids;
import com.geeta.enterprises.util.Numbers;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UtilityTest {

    @Test
    void idempotencyKeyIsDeterministicForSameOwner() {
        assertEquals(
                Ids.saleId("owner-a", "retry-key-1"),
                Ids.saleId("owner-a", "retry-key-1")
        );
        assertNotEquals(
                Ids.saleId("owner-a", "retry-key-1"),
                Ids.saleId("owner-b", "retry-key-1")
        );
    }

    @Test
    void moneyIsRoundedToTwoDecimals() {
        assertEquals(12.35, Numbers.round2(12.345));
        assertEquals(0.0, Numbers.round2(Double.NaN));
    }

    @Test
    void datesAreParsedAndRenderedInShopTimezone() {
        ZoneId zone = Dates.zone("Asia/Kolkata");
        assertNotNull(Dates.parseDate("2026-11-12"));
        assertNull(Dates.parseDate("2026-13-40"));
        assertNull(Dates.parseDate(""));
        String before = LocalDate.now(zone).toString();
        String today = Dates.todayKey(zone);
        String after = LocalDate.now(zone).toString();
        assertTrue(today.equals(before) || today.equals(after));
        assertNotNull(Dates.billTimestamp("2026-11-12", zone));
    }
}
