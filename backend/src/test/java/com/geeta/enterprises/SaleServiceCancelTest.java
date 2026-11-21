package com.geeta.enterprises;

import com.geeta.enterprises.config.FirebaseAdmin;
import com.geeta.enterprises.exception.NotFoundException;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.repository.SaleRepository;
import com.geeta.enterprises.repository.SettingsRepository;
import com.geeta.enterprises.service.CustomerService;
import com.geeta.enterprises.service.NotificationService;
import com.geeta.enterprises.service.SaleService;
import com.google.api.core.ApiFutures;
import com.google.cloud.firestore.DocumentReference;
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

import static com.geeta.enterprises.FirestoreTestSupport.missingSnapshot;
import static com.geeta.enterprises.FirestoreTestSupport.ref;
import static com.geeta.enterprises.FirestoreTestSupport.snapshot;
import static com.geeta.enterprises.FirestoreTestSupport.stubGet;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SaleServiceCancelTest {

    private static final AuthenticatedOwner OWNER = new AuthenticatedOwner(
            "owner-a", "owner@example.invalid", "Owner", "owner", Map.of()
    );

    @Mock
    private FirebaseAdmin firebase;
    @Mock
    private SaleRepository sales;
    @Mock
    private CustomerService customers;
    @Mock
    private SettingsRepository settingsRepository;
    @Mock
    private Transaction transaction;

    private SaleService service;
    private DocumentReference saleRef;
    private DocumentReference invoiceRef;
    private DocumentReference productRef1;
    private DocumentReference productRef2;
    private DocumentReference notificationRef1;
    private DocumentReference notificationRef2;
    private DocumentReference historyRef;

    @BeforeEach
    void setUp() {
        service = new SaleService(firebase, sales, customers, settingsRepository, "Asia/Kolkata");
        saleRef = ref("sales", "sale-1");
        invoiceRef = ref("invoices", "sale-1");
        productRef1 = ref("products", "p1");
        productRef2 = ref("products", "p2");
        notificationRef1 = ref("notifications", NotificationService.key("p1"));
        notificationRef2 = ref("notifications", NotificationService.key("p2"));
        historyRef = ref("stockHistory", "history-1");

        when(sales.docRef("sales", "sale-1")).thenReturn(saleRef);
        when(sales.docRef("invoices", "sale-1")).thenReturn(invoiceRef);
        when(sales.docRef("products", "p1")).thenReturn(productRef1);
        when(sales.docRef("products", "p2")).thenReturn(productRef2);
        when(sales.docRef("notifications", NotificationService.key("p1"))).thenReturn(notificationRef1);
        when(sales.docRef("notifications", NotificationService.key("p2"))).thenReturn(notificationRef2);
        when(sales.newDocRef("stockHistory")).thenReturn(historyRef);
        when(sales.inTransaction(any())).thenAnswer(invocation -> {
            Transaction.Function<?> function = invocation.getArgument(0);
            return function.updateCallback(transaction);
        });

        stubGet(transaction, invoiceRef, missingSnapshot("sale-1"));
        stubGet(transaction, notificationRef1, missingSnapshot("p1"));
        stubGet(transaction, notificationRef2, missingSnapshot("p2"));
    }

    @Test
    void repeatedCancellationDoesNotRestoreStockTwice() {
        com.google.cloud.firestore.DocumentSnapshot completedSale =
                saleSnapshot("completed", false, List.of(item("p1", 2)));
        com.google.cloud.firestore.DocumentSnapshot cancelledSale =
                saleSnapshot("cancelled", true, List.of(item("p1", 2)));
        when(transaction.get(saleRef))
                .thenReturn(ApiFutures.immediateFuture(completedSale))
                .thenReturn(ApiFutures.immediateFuture(cancelledSale));
        stubGet(transaction, productRef1, productSnapshot("p1", OWNER.uid(), 5, 2, true));

        Map<String, Object> first = service.cancel(OWNER, "sale-1", "First cancellation");
        Map<String, Object> second = service.cancel(OWNER, "sale-1", "Duplicate request");

        assertEquals(false, first.get("alreadyCancelled"));
        assertEquals(true, first.get("stockRestored"));
        assertEquals(true, second.get("alreadyCancelled"));
        verify(transaction, times(1)).update(eq(saleRef), anyMap());
        verify(transaction, times(1)).update(eq(productRef1), anyMap());
        verify(transaction, times(1)).set(eq(historyRef), anyMap());
    }

    @Test
    void missingProductSkipsRestorationAndMarksStockRestoredFalse() {
        stubGet(transaction, saleRef, saleSnapshot("completed", false, List.of(item("p1", 2), item("p2", 3))));
        stubGet(transaction, productRef1, productSnapshot("p1", OWNER.uid(), 5, 2, true));
        stubGet(transaction, productRef2, missingSnapshot("p2"));

        Map<String, Object> result = service.cancel(OWNER, "sale-1", "Customer returned goods");

        assertFalse(Boolean.TRUE.equals(result.get("stockRestored")));
        ArgumentCaptor<Map<String, Object>> patch = ArgumentCaptor.forClass(Map.class);
        verify(transaction).update(eq(saleRef), patch.capture());
        assertEquals(false, patch.getValue().get("stockRestored"));
        verify(transaction, times(1)).update(eq(productRef1), anyMap());
        verify(transaction, never()).update(eq(productRef2), anyMap());
        verify(transaction, times(1)).set(eq(historyRef), anyMap());
    }

    @Test
    void foreignProductAbortsCancellationBeforeAnyWrite() {
        stubGet(transaction, saleRef, saleSnapshot("completed", false, List.of(item("p1", 2))));
        stubGet(transaction, productRef1, productSnapshot("p1", "owner-b", 5, 2, true));

        NotFoundException exception = assertThrows(
                NotFoundException.class,
                () -> service.cancel(OWNER, "sale-1", "Customer returned goods")
        );

        assertEquals("Product not found.", exception.getMessage());
        verify(transaction, never()).update(eq(saleRef), anyMap());
        verify(transaction, never()).update(eq(productRef1), anyMap());
        verify(transaction, never()).set(eq(historyRef), anyMap());
    }

    @Test
    void previouslyRestoredFlagPreventsSecondRestoration() {
        stubGet(transaction, saleRef, saleSnapshot("completed", true, List.of(item("p1", 2))));
        stubGet(transaction, productRef1, productSnapshot("p1", OWNER.uid(), 5, 2, true));

        Map<String, Object> result = service.cancel(OWNER, "sale-1", "Retry after partial failure");

        assertEquals(true, result.get("alreadyRestored"));
        ArgumentCaptor<Map<String, Object>> patch = ArgumentCaptor.forClass(Map.class);
        verify(transaction).update(eq(saleRef), patch.capture());
        assertEquals(true, patch.getValue().get("stockRestored"));
        verify(transaction, never()).update(eq(productRef1), anyMap());
        verify(transaction, never()).set(eq(historyRef), anyMap());
    }

    @Test
    void foreignLowStockNotificationIsNotModified() {
        stubGet(transaction, saleRef, saleSnapshot("completed", false, List.of(item("p1", 2))));
        stubGet(transaction, productRef1, productSnapshot("p1", OWNER.uid(), 0, 5, true));
        stubGet(transaction, notificationRef1, snapshot("lowstock_p1", Map.of("ownerId", "owner-b", "read", false)));

        service.cancel(OWNER, "sale-1", "Customer returned goods");

        verify(transaction, times(1)).update(eq(productRef1), anyMap());
        verify(transaction, never()).update(eq(notificationRef1), anyMap());
    }

    @Test
    void archivedProductRestoresStockButSkipsNotificationResolution() {
        stubGet(transaction, saleRef, saleSnapshot("completed", false, List.of(item("p1", 2))));
        stubGet(transaction, productRef1, productSnapshot("p1", OWNER.uid(), 0, 5, false));
        stubGet(transaction, notificationRef1, snapshot("lowstock_p1", Map.of("ownerId", OWNER.uid(), "read", false)));

        service.cancel(OWNER, "sale-1", "Customer returned goods");

        verify(transaction, times(1)).update(eq(productRef1), anyMap());
        verify(transaction, never()).update(eq(notificationRef1), anyMap());
    }

    private static com.google.cloud.firestore.DocumentSnapshot saleSnapshot(
            String status, boolean stockRestored, List<Map<String, Object>> items
    ) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("ownerId", OWNER.uid());
        data.put("invoiceNumber", "GE-0001");
        data.put("status", status);
        data.put("stockRestored", stockRestored);
        data.put("items", items);
        return snapshot("sale-1", data);
    }

    private static Map<String, Object> item(String productId, double quantity) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("productId", productId);
        item.put("productName", "Test Product " + productId);
        item.put("quantity", quantity);
        return item;
    }

    private static com.google.cloud.firestore.DocumentSnapshot productSnapshot(
            String id, String ownerId, double quantity, double minimumStock, boolean active
    ) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("ownerId", ownerId);
        data.put("name", "Test Product " + id);
        data.put("quantity", quantity);
        data.put("minimumStock", minimumStock);
        data.put("active", active);
        return snapshot(id, data);
    }
}
