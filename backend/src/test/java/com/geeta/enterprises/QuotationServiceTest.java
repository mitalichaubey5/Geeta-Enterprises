package com.geeta.enterprises;

import com.geeta.enterprises.exception.BadRequestException;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.repository.QuotationRepository;
import com.geeta.enterprises.repository.SettingsRepository;
import com.geeta.enterprises.service.QuotationService;
import com.geeta.enterprises.service.SaleService;
import com.google.cloud.firestore.DocumentReference;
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
import java.util.Map;

import static com.geeta.enterprises.FirestoreTestSupport.ref;
import static com.geeta.enterprises.FirestoreTestSupport.snapshot;
import static com.geeta.enterprises.FirestoreTestSupport.stubGet;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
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

    @BeforeEach
    void setUp() {
        service = new QuotationService(quotations, settingsRepository, sales);
        quoteRef = ref("quotations", "quote-1");
        when(quotations.docRef("quotations", "quote-1")).thenReturn(quoteRef);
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

    private void givenQuotation(String status) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("ownerId", OWNER.uid());
        data.put("status", status);
        data.put("quotationNumber", "QTN-0001");
        stubGet(transaction, quoteRef, snapshot("quote-1", data));
    }
}
