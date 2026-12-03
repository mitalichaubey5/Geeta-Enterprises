package com.geeta.enterprises.service;

import com.geeta.enterprises.dto.CustomerRequest;
import com.geeta.enterprises.dto.SaleItemRequest;
import com.geeta.enterprises.dto.SaleRequest;
import com.geeta.enterprises.exception.ConflictException;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.repository.SaleRepository;
import com.geeta.enterprises.repository.SettingsRepository;
import com.geeta.enterprises.util.CollectionNames;
import com.geeta.enterprises.util.Ids;
import com.google.api.core.ApiFutures;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Transaction;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SaleServiceCustomerUpsertTest {

    private static final AuthenticatedOwner OWNER = new AuthenticatedOwner(
            "owner-a", "owner@example.invalid", "Owner", "owner", Map.of()
    );

    @Mock
    private SaleRepository sales;
    @Mock
    private CustomerService customers;
    @Mock
    private SettingsRepository settingsRepository;
    @Mock
    private Transaction transaction;

    private SaleService service;

    @BeforeEach
    void setUp() {
        service = new SaleService(null, sales, customers, settingsRepository, "Asia/Kolkata");
    }

    @Test
    void normalSaleAndCustomerSyncStillSucceed() {
        Map<String, Object> committed = committedSaleResult(false);
        when(sales.inTransaction(any())).thenReturn(committed);
        when(customers.upsert(eq(OWNER), any(CustomerRequest.class))).thenReturn("c-1");

        Map<String, Object> response = service.create(OWNER, saleRequest("normal-key"));

        assertCommittedResult(response, false);
        assertFalse(response.containsKey("customerDirectoryConflict"));
        verify(sales, times(1)).inTransaction(any());
        verify(customers, times(1)).upsert(eq(OWNER), any(CustomerRequest.class));
    }

    @Test
    void reservationConflictAfterCommitReturnsSuccessWithWarning() {
        Map<String, Object> committed = committedSaleResult(false);
        when(sales.inTransaction(any())).thenReturn(committed);
        when(customers.upsert(eq(OWNER), any(CustomerRequest.class)))
                .thenThrow(new ConflictException("Another customer already uses this phone number."));

        Map<String, Object> response = service.create(OWNER, saleRequest("conflict-key"));

        assertCommittedResult(response, false);
        assertEquals(true, response.get("customerDirectoryConflict"));
        verify(sales, times(1)).inTransaction(any());
        verify(customers, times(1)).upsert(eq(OWNER), any(CustomerRequest.class));
    }

    @Test
    void phoneReservationConflictIsReportedWithoutFailingCommittedSale() {
        Map<String, Object> result = saleResult(false);
        when(customers.upsert(eq(OWNER), any(CustomerRequest.class)))
                .thenThrow(new ConflictException("Another customer already uses this phone number."));

        service.syncCustomerDirectory(OWNER, result);

        assertEquals(true, result.get("customerDirectoryConflict"));
        verify(customers, times(1)).upsert(eq(OWNER), any(CustomerRequest.class));
    }

    @Test
    void duplicateRetryWithSameIdempotencyKeyDoesNotCreateAnotherSale() throws Exception {
        String saleId = Ids.saleId(OWNER.uid(), "retry-key");
        DocumentReference saleRef = documentReference(saleId);
        when(sales.docRef(eq(CollectionNames.SALES), eq(saleId))).thenReturn(saleRef);
        when(sales.inTransaction(any())).thenAnswer(invocation -> {
            Transaction.Function<?> function = invocation.getArgument(0);
            return function.updateCallback(transaction);
        });

        Map<String, Object> storedSale = new LinkedHashMap<>();
        storedSale.put("invoiceNumber", "GE-0001");
        storedSale.put("status", "completed");
        DocumentSnapshot existingSale = documentSnapshot(saleId, storedSale);
        when(transaction.get(saleRef)).thenReturn(ApiFutures.immediateFuture(existingSale));

        Map<String, Object> first = service.create(OWNER, saleRequest("retry-key"));
        Map<String, Object> second = service.create(OWNER, saleRequest("retry-key"));

        assertEquals(saleId, first.get("saleId"));
        assertEquals(true, first.get("duplicate"));
        assertEquals("GE-0001", first.get("invoiceNumber"));
        assertEquals(saleId, second.get("saleId"));
        assertEquals(true, second.get("duplicate"));
        assertEquals("GE-0001", second.get("invoiceNumber"));
        assertFalse(first.containsKey("customerDirectoryConflict"));
        assertFalse(second.containsKey("customerDirectoryConflict"));
        verify(sales, times(2)).inTransaction(any());
        verify(customers, never()).upsert(any(), any());
        verify(transaction, never()).set(any(DocumentReference.class), anyMap());
        verify(transaction, never()).update(any(DocumentReference.class), anyMap());
        verify(transaction, never()).create(any(DocumentReference.class), anyMap());
        verify(transaction, never()).delete(any(DocumentReference.class));
    }

    @Test
    void unrelatedCustomerDirectoryFailureRemainsBestEffort() {
        Map<String, Object> result = saleResult(false);
        when(customers.upsert(eq(OWNER), any(CustomerRequest.class)))
                .thenThrow(new IllegalStateException("network"));

        service.syncCustomerDirectory(OWNER, result);

        assertFalse(result.containsKey("customerDirectoryConflict"));
        verify(customers, times(1)).upsert(eq(OWNER), any(CustomerRequest.class));
    }

    @Test
    void duplicateSaleDoesNotTouchCustomerDirectory() {
        Map<String, Object> result = saleResult(true);

        service.syncCustomerDirectory(OWNER, result);

        assertFalse(result.containsKey("customerDirectoryConflict"));
        verify(customers, never()).upsert(any(), any());
    }

    @Test
    void saleUpsertUsesCanonicalCustomerFields() {
        when(customers.upsert(eq(OWNER), any(CustomerRequest.class))).thenReturn("c-1");

        service.syncCustomerDirectory(OWNER, saleResult(false));

        ArgumentCaptor<CustomerRequest> request = ArgumentCaptor.forClass(CustomerRequest.class);
        verify(customers).upsert(eq(OWNER), request.capture());
        assertEquals("Sale Customer", request.getValue().name());
        assertEquals("919876543210", request.getValue().phone());
    }

    private static SaleRequest saleRequest(String idempotencyKey) {
        return new SaleRequest(
                List.<SaleItemRequest>of(),
                new CustomerRequest("Sale Customer", "919876543210", "", ""),
                idempotencyKey,
                0d,
                "Cash",
                null,
                "",
                null,
                0d,
                "intra"
        );
    }

    private static Map<String, Object> committedSaleResult(boolean duplicate) {
        Map<String, Object> result = saleResult(duplicate);
        result.put("saleId", "sale-1");
        result.put("invoiceNumber", "GE-0001");
        result.put("status", "completed");
        return result;
    }

    private static Map<String, Object> saleResult(boolean duplicate) {
        Map<String, Object> customer = new LinkedHashMap<>();
        customer.put("name", "Sale Customer");
        customer.put("phone", "919876543210");
        customer.put("gstin", "");
        customer.put("address", "");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("duplicate", duplicate);
        result.put("customer", customer);
        return result;
    }

    private static void assertCommittedResult(Map<String, Object> response, boolean duplicate) {
        assertEquals("sale-1", response.get("saleId"));
        assertEquals("GE-0001", response.get("invoiceNumber"));
        assertEquals("completed", response.get("status"));
        assertEquals(duplicate, response.get("duplicate"));
    }

    private static DocumentReference documentReference(String id) {
        DocumentReference reference = mock(DocumentReference.class);
        when(reference.getId()).thenReturn(id);
        return reference;
    }

    private static DocumentSnapshot documentSnapshot(String id, Map<String, Object> data) {
        DocumentSnapshot snapshot = mock(DocumentSnapshot.class);
        when(snapshot.exists()).thenReturn(true);
        when(snapshot.getId()).thenReturn(id);
        when(snapshot.getData()).thenReturn(data);
        return snapshot;
    }
}
