package com.geeta.enterprises;

import com.geeta.enterprises.config.FirebaseAdmin;
import com.geeta.enterprises.dto.ConvertQuotationRequest;
import com.geeta.enterprises.exception.BadRequestException;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.repository.SaleRepository;
import com.geeta.enterprises.repository.SettingsRepository;
import com.geeta.enterprises.service.CustomerService;
import com.geeta.enterprises.service.SaleService;
import com.geeta.enterprises.util.Ids;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.Transaction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Map;

import static com.geeta.enterprises.FirestoreTestSupport.missingSnapshot;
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
class SaleServiceConvertTest {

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

    @Test
    void cancelledQuotationCannotBeConverted() {
        String saleId = Ids.saleId(OWNER.uid(), "convert-key");
        DocumentReference saleRef = ref("sales", saleId);
        DocumentReference invoiceRef = ref("invoices", saleId);
        DocumentReference settingsRef = ref("settings", OWNER.uid());
        DocumentReference quotationRef = ref("quotations", "quote-1");

        SaleService service = new SaleService(firebase, sales, customers, settingsRepository, "Asia/Kolkata");
        when(sales.docRef("sales", saleId)).thenReturn(saleRef);
        when(sales.docRef("invoices", saleId)).thenReturn(invoiceRef);
        when(sales.docRef("settings", OWNER.uid())).thenReturn(settingsRef);
        when(sales.docRef("quotations", "quote-1")).thenReturn(quotationRef);
        when(sales.inTransaction(any())).thenAnswer(invocation -> {
            Transaction.Function<?> function = invocation.getArgument(0);
            return function.updateCallback(transaction);
        });
        stubGet(transaction, saleRef, missingSnapshot(saleId));
        stubGet(transaction, settingsRef, missingSnapshot(OWNER.uid()));
        stubGet(transaction, quotationRef, snapshot("quote-1", Map.of(
                "ownerId", OWNER.uid(),
                "status", "cancelled",
                "items", java.util.List.of()
        )));

        ConvertQuotationRequest request = new ConvertQuotationRequest(
                "convert-key", 0d, "Cash", null, ""
        );

        BadRequestException exception = assertThrows(
                BadRequestException.class,
                () -> service.convertQuotation(OWNER, "quote-1", request)
        );

        assertEquals("This quotation cannot be converted.", exception.getMessage());
        verify(transaction, never()).update(eq(quotationRef), anyMap());
        verify(transaction, never()).set(eq(quotationRef), anyMap());
    }
}
