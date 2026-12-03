package com.geeta.enterprises;

import com.geeta.enterprises.dto.CustomerRequest;
import com.geeta.enterprises.dto.PageResponse;
import com.geeta.enterprises.exception.BadRequestException;
import com.geeta.enterprises.exception.ConflictException;
import com.geeta.enterprises.exception.NotFoundException;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.repository.CustomerRepository;
import com.geeta.enterprises.service.CustomerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CustomerServiceTest {

    private static final AuthenticatedOwner OWNER = new AuthenticatedOwner(
            "owner-a", "owner@example.invalid", "Owner", "owner", Map.of()
    );

    @Mock
    private CustomerRepository customers;

    private CustomerService service;

    @BeforeEach
    void setUp() {
        service = new CustomerService(customers);
    }

    @Test
    void createRejectsCustomerWithoutNameOrPhone() {
        BadRequestException exception = assertThrows(
                BadRequestException.class,
                () -> service.create(OWNER, request("  ", "  ", null, null))
        );

        assertEquals("Customer name or phone is required.", exception.getMessage());
        verify(customers, never()).createWithReservation(any(), anyMap());
        verify(customers, never()).create(any(), anyMap());
    }

    @Test
    void createUsesReservationForNonblankPhone() {
        Map<String, Object> existing = customer("c-1", "Existing Customer", "919876543210");
        when(customers.createWithReservation(eq(OWNER), anyMap())).thenReturn(existing);

        Map<String, Object> result = service.create(
                OWNER,
                request("New Name", "+91 98765 43210", null, null)
        );

        assertEquals("c-1", result.get("id"));
        ArgumentCaptor<Map<String, Object>> payload = ArgumentCaptor.forClass(Map.class);
        verify(customers).createWithReservation(eq(OWNER), payload.capture());
        assertEquals("919876543210", payload.getValue().get("phone"));
        assertEquals("New Name", payload.getValue().get("name"));
        verify(customers, never()).create(any(), anyMap());
    }

    @Test
    void createWithBlankPhoneDoesNotReserve() {
        when(customers.create(eq(OWNER), anyMap())).thenReturn("c-2");

        Map<String, Object> result = service.create(OWNER, request("Name Only", "", null, null));

        assertEquals("c-2", result.get("id"));
        verify(customers).create(eq(OWNER), anyMap());
        verify(customers, never()).createWithReservation(any(), anyMap());
    }

    @Test
    void createPropagatesReservationConflict() {
        when(customers.createWithReservation(eq(OWNER), anyMap()))
                .thenThrow(new ConflictException("Another customer already uses this phone number."));

        ConflictException exception = assertThrows(
                ConflictException.class,
                () -> service.create(OWNER, request("Name", "9876543210", null, null))
        );

        assertEquals("Another customer already uses this phone number.", exception.getMessage());
    }

    @Test
    void updatePreservesOmittedFieldsAndNormalisesPhone() {
        Map<String, Object> current = customer("c-1", "Old Name", "98765 43210");
        current.put("gstin", "OLD-GST");
        current.put("address", "Old Address");
        stubUpdate(current);

        Map<String, Object> result = service.update(
                OWNER,
                "c-1",
                request(null, "+91 98765 43210", null, null)
        );

        ArgumentCaptor<Map<String, Object>> payload = ArgumentCaptor.forClass(Map.class);
        verify(customers).updateWithReservation(eq(OWNER), eq("c-1"), any());
        assertEquals("Old Name", result.get("name"));
        assertEquals("919876543210", result.get("phone"));
        assertEquals("OLD-GST", result.get("gstin"));
        assertEquals("Old Address", result.get("address"));
        assertEquals("c-1", result.get("id"));
    }

    @Test
    void updateExplicitEmptyPhoneClearsIt() {
        Map<String, Object> current = customer("c-1", "Name", "9876543210");
        stubUpdate(current);

        Map<String, Object> result = service.update(OWNER, "c-1", request(null, "", null, null));

        assertEquals("", result.get("phone"));
        assertEquals("Name", result.get("name"));
    }

    @Test
    void updateRejectsBothNameAndPhoneBlank() {
        stubUpdate(customer("c-1", "Old Name", "919876543210"));

        BadRequestException exception = assertThrows(
                BadRequestException.class,
                () -> service.update(OWNER, "c-1", request("", "", null, null))
        );

        assertEquals("Customer name or phone is required.", exception.getMessage());
        verify(customers).updateWithReservation(eq(OWNER), eq("c-1"), any());
    }

    @Test
    void updatePropagatesNotFound() {
        when(customers.updateWithReservation(eq(OWNER), eq("c-1"), any()))
                .thenThrow(new NotFoundException("Customer not found."));

        assertThrows(
                NotFoundException.class,
                () -> service.update(OWNER, "c-1", request("Name", null, null, null))
        );
    }

    @Test
    void upsertUsesReservationForNonblankPhone() {
        when(customers.upsertWithReservation(eq(OWNER), anyMap())).thenReturn("c-1");

        String id = service.upsert(
                OWNER,
                request("Sale Customer", "91 98765 43210", "GST-2", "Sale Address")
        );

        assertEquals("c-1", id);
        ArgumentCaptor<Map<String, Object>> payload = ArgumentCaptor.forClass(Map.class);
        verify(customers).upsertWithReservation(eq(OWNER), payload.capture());
        assertEquals("919876543210", payload.getValue().get("phone"));
        assertEquals("Sale Customer", payload.getValue().get("name"));
        verify(customers, never()).create(any(), anyMap());
    }

    @Test
    void upsertWithBlankPhoneCreatesDirectCustomer() {
        when(customers.create(eq(OWNER), anyMap())).thenReturn("c-2");

        String id = service.upsert(OWNER, request("Name Only", "", null, null));

        assertEquals("c-2", id);
        verify(customers).create(eq(OWNER), anyMap());
        verify(customers, never()).upsertWithReservation(any(), anyMap());
    }

    @Test
    void normalisePhoneUsesOneCanonicalDigitsOnlyFormat() {
        assertEquals("919876543210", CustomerRepository.normalisePhone("+91 98765-43210"));
        assertEquals("919876543210", CustomerRepository.normalisePhone("91+98765 43210"));
        assertEquals("919876543210", CustomerRepository.normalisePhone("++919876543210"));
        assertEquals("", CustomerRepository.normalisePhone(null));
    }

    @Test
    void listPageDelegatesToRepositoryPagination() {
        PageResponse<Map<String, Object>> expected = new PageResponse<>(
                List.of(Map.of("id", "c-1")), 2, 25, 51, true
        );
        when(customers.page(OWNER, 2, 25)).thenReturn(expected);

        PageResponse<Map<String, Object>> result = service.listPage(OWNER, 2, 25);

        assertEquals(expected, result);
        verify(customers).page(OWNER, 2, 25);
    }

    private void stubUpdate(Map<String, Object> current) {
        when(customers.updateWithReservation(eq(OWNER), eq("c-1"), any())).thenAnswer(invocation -> {
            UnaryOperator<Map<String, Object>> resolver = invocation.getArgument(2);
            Map<String, Object> result = resolver.apply(new LinkedHashMap<>(current));
            result.put("id", "c-1");
            return result;
        });
    }

    private static CustomerRequest request(String name, String phone, String gstin, String address) {
        return new CustomerRequest(name, phone, gstin, address);
    }

    private static Map<String, Object> customer(String id, String name, String phone) {
        Map<String, Object> customer = new LinkedHashMap<>();
        customer.put("id", id);
        customer.put("ownerId", OWNER.uid());
        customer.put("name", name);
        customer.put("phone", phone);
        customer.put("gstin", "");
        customer.put("address", "");
        return customer;
    }
}
