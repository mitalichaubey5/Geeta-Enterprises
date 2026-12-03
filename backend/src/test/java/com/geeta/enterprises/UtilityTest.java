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
import static org.junit.jupiter.api.Assertions.assertThrows;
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
    void customerPhoneKeyIsDeterministicFullHashAndOwnerScoped() {
        String first = Ids.customerPhoneKeyId("owner-a", "919876543210");
        assertEquals(first, Ids.customerPhoneKeyId("owner-a", "919876543210"));
        assertNotEquals(first, Ids.customerPhoneKeyId("owner-b", "919876543210"));
        assertNotEquals(first, Ids.customerPhoneKeyId("owner-a", "919876543211"));
        assertTrue(first.startsWith("cph_"));
        assertEquals(68, first.length());
        assertTrue(first.substring(4).matches("[0-9a-f]{64}"));
        assertTrue(!first.contains("919876543210"));
    }

    @Test
    void customerPhoneKeyRejectsNonCanonicalPhone() {
        assertThrows(
                com.geeta.enterprises.exception.BadRequestException.class,
                () -> Ids.customerPhoneKeyId("owner-a", "+91 98765 43210")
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
