package com.geeta.enterprises;

import com.geeta.enterprises.dto.CustomerRequest;
import com.geeta.enterprises.dto.QuotationItemRequest;
import com.geeta.enterprises.dto.QuotationRequest;
import com.geeta.enterprises.exception.BadRequestException;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.repository.QuotationRepository;
import com.geeta.enterprises.repository.SettingsRepository;
import com.geeta.enterprises.service.QuotationService;
import com.geeta.enterprises.service.SaleService;
import com.geeta.enterprises.util.Maps;
import com.google.api.core.ApiFutures;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Transaction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.geeta.enterprises.FirestoreTestSupport.ref;
import static com.geeta.enterprises.FirestoreTestSupport.snapshot;
import static com.geeta.enterprises.FirestoreTestSupport.stubGet;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class QuotationServiceTest {

    private static final AuthenticatedOwner OWNER = new AuthenticatedOwner(
            "owner-a", "owner@example.invalid", "Owner", "owner", Map.of()
    );

    @Mock
    private QuotationRepository quotations;
    @Mock
    private SettingsRepository settingsRepository;
    @Mock
    private SaleService sales;
    @Mock
    private Transaction transaction;

    private QuotationService service;
    private DocumentReference quoteRef;
    private DocumentReference settingsRef;

    @BeforeEach
    void setUp() {
        service = new QuotationService(quotations, settingsRepository, sales);
        quoteRef = ref("quotations", "quote-1");
        settingsRef = ref("settings", OWNER.uid());
        DocumentReference createdQuoteRef = ref("quotations", "quote-created");
        when(quotations.docRef("quotations", "quote-1")).thenReturn(quoteRef);
        when(quotations.docRef("settings", OWNER.uid())).thenReturn(settingsRef);
        when(quotations.newDocRef("quotations")).thenReturn(createdQuoteRef);
        stubGet(transaction, settingsRef, snapshot("settings", Map.of()));
        when(quotations.inTransaction(any())).thenAnswer(invocation -> {
            Transaction.Function<?> function = invocation.getArgument(0);
            return function.updateCallback(transaction);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"draft", "sent", "accepted", "rejected", "converted"})
    void cancelledQuotationCannotChangeToAnyStatus(String requestedStatus) {
        givenQuotation("cancelled");

        BadRequestException exception = assertThrows(
                BadRequestException.class,
                () -> service.updateStatus(OWNER, "quote-1", requestedStatus)
        );

        assertEquals("A cancelled quotation cannot change status.", exception.getMessage());
        verify(transaction, never()).update(any(DocumentReference.class), anyMap());
    }

    @Test
    void convertedQuotationCannotChangeStatus() {
        givenQuotation("converted");

        BadRequestException exception = assertThrows(
                BadRequestException.class,
                () -> service.updateStatus(OWNER, "quote-1", "draft")
        );

        assertEquals("A converted quotation cannot change status.", exception.getMessage());
        verify(transaction, never()).update(any(DocumentReference.class), anyMap());
    }

    @Test
    void convertedCannotBeSetThroughStatusEndpoint() {
        givenQuotation("draft");

        BadRequestException exception = assertThrows(
                BadRequestException.class,
                () -> service.updateStatus(OWNER, "quote-1", "converted")
        );

        assertEquals("Use the convert action to mark a quotation as converted.", exception.getMessage());
        verify(transaction, never()).update(any(DocumentReference.class), anyMap());
    }

    @Test
    void validDraftToSentTransitionStillWorks() {
        givenQuotation("draft");

        Map<String, Object> result = service.updateStatus(OWNER, "quote-1", "sent");

        assertEquals("sent", result.get("status"));
        ArgumentCaptor<Map<String, Object>> patch = ArgumentCaptor.forClass(Map.class);
        verify(transaction).update(eq(quoteRef), patch.capture());
        assertEquals("sent", patch.getValue().get("status"));
    }

    @Test
    void sameStatusIsAllowedAsNoOp() {
        givenQuotation("sent");

        Map<String, Object> result = service.updateStatus(OWNER, "quote-1", "sent");

        assertEquals("sent", result.get("status"));
        verify(transaction).update(eq(quoteRef), anyMap());
    }

    @Test
    void createSplitsOddPaisaGstLikeSaleMath() {
        givenProduct("p-odd", "Odd Paisa Item", 100.05, 18);

        Map<String, Object> result = service.create(OWNER, request(item("p-odd", 1, 0d, null, null)));

        assertEquals(100.05, result.get("subtotal"));
        assertEquals(100.05, result.get("taxableAmount"));
        assertEquals(18.01, result.get("gstTotal"));
        assertEquals(9.01, result.get("cgstAmount"));
        assertEquals(9.00, result.get("sgstAmount"));
        assertEquals(
                (double) result.get("gstTotal"),
                (double) result.get("cgstAmount") + (double) result.get("sgstAmount"),
                0.0001
        );
        assertEquals(118.06, result.get("grandTotal"));
    }

    @Test
    void createSplitsRoundedGstAcrossMultipleLines() {
        givenProduct("p-one", "Item One", 100.05, 18);
        givenProduct("p-two", "Item Two", 50.20, 12);

        Map<String, Object> result = service.create(OWNER, request(
                item("p-one", 1, 0d, null, null),
                item("p-two", 1, 0d, null, null)
        ));

        assertEquals(150.25, result.get("subtotal"));
        assertEquals(24.03, result.get("gstTotal"));
        assertEquals(12.02, result.get("cgstAmount"));
        assertEquals(12.01, result.get("sgstAmount"));
        assertEquals(
                (double) result.get("gstTotal"),
                (double) result.get("cgstAmount") + (double) result.get("sgstAmount"),
                0.0001
        );
        assertEquals(174.28, result.get("grandTotal"));

        List<Map<String, Object>> lines = Maps.mapList(result.get("items"));
        assertEquals(2, lines.size());
        assertEquals(18.01, lines.get(0).get("gstAmount"));
        assertEquals(6.02, lines.get(1).get("gstAmount"));
    }

    @Test
    void createKeepsCgstAndSgstZeroWhenNoTaxApplies() {
        givenProduct("p-zero", "Zero Tax Item", 100, 0);

        Map<String, Object> result = service.create(OWNER, request(item("p-zero", 2, 0d, null, null)));

        assertEquals(200.0, result.get("taxableAmount"));
        assertEquals(0.0, result.get("gstTotal"));
        assertEquals(0.0, result.get("cgstAmount"));
        assertEquals(0.0, result.get("sgstAmount"));
        assertEquals(200.0, result.get("grandTotal"));
    }

    @Test
    void firstCancellationWritesExpectedUpdate() {
        givenCancellationQuotation("draft", null, List.<Map<String, Object>>of(Map.of("status", "draft")));

        Map<String, Object> result = service.cancel(OWNER, "quote-1", "Customer changed mind");

        assertEquals("cancelled", result.get("status"));
        assertEquals("Customer changed mind", result.get("cancellationReason"));
        assertNotNull(result.get("cancelledAt"));

        ArgumentCaptor<Map<String, Object>> patch = ArgumentCaptor.forClass(Map.class);
        verify(transaction).update(eq(quoteRef), patch.capture());
        assertEquals("cancelled", patch.getValue().get("status"));
        assertEquals("Customer changed mind", patch.getValue().get("cancellationReason"));
        assertNotNull(patch.getValue().get("cancelledAt"));
        assertNotNull(patch.getValue().get("updatedAt"));

        List<Map<String, Object>> history = Maps.mapList(patch.getValue().get("statusHistory"));
        assertEquals(2, history.size());
        assertEquals("cancelled", history.get(1).get("status"));
        assertEquals("Customer changed mind", history.get(1).get("reason"));
    }

    @Test
    void repeatedCancellationDoesNotWriteAgainOrChangeOriginalDetails() {
        List<Map<String, Object>> originalHistory = List.<Map<String, Object>>of(
                Map.of("status", "cancelled", "reason", "Original reason")
        );
        givenCancellationQuotation("cancelled", "Original reason", originalHistory);

        Map<String, Object> result = service.cancel(OWNER, "quote-1", "Duplicate reason");

        assertEquals("cancelled", result.get("status"));
        assertEquals("Original reason", result.get("cancellationReason"));
        assertEquals("2026-01-01T00:00:00Z", result.get("cancelledAt"));
        assertEquals("2026-01-01T00:00:00Z", result.get("updatedAt"));
        assertEquals(originalHistory, Maps.mapList(result.get("statusHistory")));
        verify(transaction, never()).update(eq(quoteRef), anyMap());
    }

    @Test
    void convertedQuotationCancellationIsRejectedWithoutWrites() {
        givenCancellationQuotation("converted", null, List.<Map<String, Object>>of(Map.of("status", "converted")));

        BadRequestException exception = assertThrows(
                BadRequestException.class,
                () -> service.cancel(OWNER, "quote-1", "Reason")
        );

        assertEquals("A converted quotation cannot be cancelled.", exception.getMessage());
        verify(transaction, never()).update(eq(quoteRef), anyMap());
    }

    @Test
    void simulatedConcurrentCancellationDoesNotAppendDuplicateHistory() {
        Map<String, Object> draftData = cancellationData(
                "draft", null, List.<Map<String, Object>>of(Map.of("status", "draft"))
        );
        Map<String, Object> cancelledData = cancellationData(
                "cancelled", "Original reason", List.<Map<String, Object>>of(
                        Map.of("status", "cancelled", "reason", "Original reason")
                )
        );
        DocumentSnapshot draftSnapshot = snapshot("quote-1", draftData);
        DocumentSnapshot cancelledSnapshot = snapshot("quote-1", cancelledData);
        when(transaction.get(quoteRef))
                .thenReturn(ApiFutures.immediateFuture(draftSnapshot))
                .thenReturn(ApiFutures.immediateFuture(cancelledSnapshot));

        Map<String, Object> first = service.cancel(OWNER, "quote-1", "First reason");
        Map<String, Object> second = service.cancel(OWNER, "quote-1", "Duplicate reason");

        assertEquals("First reason", first.get("cancellationReason"));
        assertEquals("Original reason", second.get("cancellationReason"));
        assertEquals(1, Maps.mapList(second.get("statusHistory")).size());

        ArgumentCaptor<Map<String, Object>> patch = ArgumentCaptor.forClass(Map.class);
        verify(transaction, times(1)).update(eq(quoteRef), patch.capture());
        List<Map<String, Object>> writtenHistory = Maps.mapList(patch.getValue().get("statusHistory"));
        assertEquals(2, writtenHistory.size());
        assertEquals("First reason", writtenHistory.get(1).get("reason"));
    }

    private void givenQuotation(String status) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("ownerId", OWNER.uid());
        data.put("status", status);
        data.put("quotationNumber", "QTN-0001");
        stubGet(transaction, quoteRef, snapshot("quote-1", data));
    }

    private void givenCancellationQuotation(String status, String reason, List<Map<String, Object>> history) {
        stubGet(transaction, quoteRef, snapshot("quote-1", cancellationData(status, reason, history)));
    }

    private Map<String, Object> cancellationData(String status, String reason, List<Map<String, Object>> history) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("ownerId", OWNER.uid());
        data.put("quotationNumber", "QTN-0001");
        data.put("status", status);
        if (reason != null) {
            data.put("cancellationReason", reason);
            data.put("cancelledAt", "2026-01-01T00:00:00Z");
            data.put("updatedAt", "2026-01-01T00:00:00Z");
        }
        if (history != null) {
            data.put("statusHistory", history);
        }
        return data;
    }

    private void givenProduct(String id, String name, double rate, double gstRate) {
        DocumentReference productRef = ref("products", id);
        when(quotations.docRef("products", id)).thenReturn(productRef);

        Map<String, Object> product = new LinkedHashMap<>();
        product.put("ownerId", OWNER.uid());
        product.put("id", id);
        product.put("name", name);
        product.put("code", "CODE-" + id);
        product.put("hsnCode", "123456");
        product.put("unit", "Piece");
        product.put("sellingPrice", rate);
        product.put("gstRate", gstRate);
        product.put("active", true);
        stubGet(transaction, productRef, snapshot(id, product));
    }

    private QuotationRequest request(QuotationItemRequest... items) {
        return new QuotationRequest(
                List.of(items),
                new CustomerRequest("Test Customer", "9876543210", "", ""),
                "",
                "",
                "draft"
        );
    }

    private QuotationItemRequest item(String productId, double quantity, Double discount, Double rate, Double gstRate) {
        return new QuotationItemRequest(productId, quantity, discount, rate, gstRate);
    }
}
