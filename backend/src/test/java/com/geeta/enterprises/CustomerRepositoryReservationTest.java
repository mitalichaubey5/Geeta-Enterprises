package com.geeta.enterprises;

import com.geeta.enterprises.config.FirebaseAdmin;
import com.geeta.enterprises.exception.ConflictException;
import com.geeta.enterprises.exception.ServiceUnavailableException;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.repository.CustomerRepository;
import com.geeta.enterprises.util.Ids;
import com.google.api.core.ApiFutures;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Query;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.QuerySnapshot;
import com.google.cloud.firestore.Transaction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static com.geeta.enterprises.FirestoreTestSupport.missingSnapshot;
import static com.geeta.enterprises.FirestoreTestSupport.ref;
import static com.geeta.enterprises.FirestoreTestSupport.snapshot;
import static com.geeta.enterprises.FirestoreTestSupport.stubGet;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CustomerRepositoryReservationTest {

    private static final AuthenticatedOwner OWNER = new AuthenticatedOwner(
            "owner-a", "owner@example.invalid", "Owner", "owner", Map.of()
    );
    private static final String PHONE = "919876543210";
    private static final String LOCAL_PHONE = "9876543210";
    private static final String OLD_PHONE = "1111111111";
    private static final int LEGACY_SCAN_LIMIT = 2000;
    private static final String KEY_ID = Ids.customerPhoneKeyId(OWNER.uid(), PHONE);
    private static final String LOCAL_KEY_ID = Ids.customerPhoneKeyId(OWNER.uid(), LOCAL_PHONE);
    private static final String OLD_KEY_ID = Ids.customerPhoneKeyId(OWNER.uid(), OLD_PHONE);

    @Mock
    private FirebaseAdmin firebase;
    @Mock
    private Firestore firestore;
    @Mock
    private CollectionReference customersCollection;
    @Mock
    private CollectionReference keysCollection;
    @Mock
    private Query ownerQuery;
    @Mock
    private Query phoneQuery;
    @Mock
    private Query limitQuery;
    @Mock
    private Query legacyScanQuery;
    @Mock
    private QuerySnapshot emptyLegacySnapshot;
    @Mock
    private QuerySnapshot emptyLegacyScanSnapshot;
    @Mock
    private Transaction transaction;

    private CustomerRepository repository;
    private DocumentReference keyRef;
    private DocumentReference localKeyRef;
    private DocumentReference oldKeyRef;
    private DocumentReference customerRef;
    private DocumentReference newCustomerRef;
    private final AtomicReference<Transaction.Function<?>> capturedFunction = new AtomicReference<>();

    @BeforeEach
    void setUp() {
        repository = spy(new CustomerRepository(firebase));
        keyRef = ref("customerPhoneKeys", KEY_ID);
        localKeyRef = ref("customerPhoneKeys", LOCAL_KEY_ID);
        oldKeyRef = ref("customerPhoneKeys", OLD_KEY_ID);
        customerRef = ref("customers", "c-1");
        newCustomerRef = ref("customers", "c-new");

        when(firebase.firestore()).thenReturn(firestore);
        when(firestore.collection("customers")).thenReturn(customersCollection);
        when(firestore.collection("customerPhoneKeys")).thenReturn(keysCollection);
        when(keysCollection.document(KEY_ID)).thenReturn(keyRef);
        when(keysCollection.document(LOCAL_KEY_ID)).thenReturn(localKeyRef);
        when(keysCollection.document(OLD_KEY_ID)).thenReturn(oldKeyRef);
        when(customersCollection.document()).thenReturn(newCustomerRef);
        when(customersCollection.document("c-1")).thenReturn(customerRef);
        when(customersCollection.document("c-new")).thenReturn(newCustomerRef);
        when(newCustomerRef.getId()).thenReturn("c-new");

        when(customersCollection.whereEqualTo("ownerId", OWNER.uid())).thenReturn(ownerQuery);
        when(ownerQuery.whereEqualTo(eq("phone"), any())).thenReturn(phoneQuery);
        when(phoneQuery.limit(1)).thenReturn(limitQuery);
        when(transaction.get(limitQuery)).thenReturn(ApiFutures.immediateFuture(emptyLegacySnapshot));
        when(emptyLegacySnapshot.getDocuments()).thenReturn(List.of());
        when(ownerQuery.limit(LEGACY_SCAN_LIMIT)).thenReturn(legacyScanQuery);
        when(transaction.get(legacyScanQuery)).thenReturn(ApiFutures.immediateFuture(emptyLegacyScanSnapshot));
        when(emptyLegacyScanSnapshot.getDocuments()).thenReturn(List.of());

        doAnswer(invocation -> {
            Transaction.Function<?> function = invocation.getArgument(0);
            capturedFunction.set(function);
            return function.updateCallback(transaction);
        }).when(repository).inTransaction(any());
    }

    @Test
    void createWritesCustomerAndReservationAtomically() {
        stubGet(transaction, keyRef, missingSnapshot(KEY_ID));

        Map<String, Object> result = repository.createWithReservation(OWNER, payload("+91 98765 43210"));

        assertEquals("c-new", result.get("id"));
        assertEquals(PHONE, result.get("phone"));
        verify(transaction).create(eq(newCustomerRef), anyMap());
        ArgumentCaptor<Map<String, Object>> reservation = ArgumentCaptor.forClass(Map.class);
        verify(transaction).create(eq(keyRef), reservation.capture());
        assertEquals(OWNER.uid(), reservation.getValue().get("ownerId"));
        assertEquals("c-new", reservation.getValue().get("customerId"));
        assertEquals(1, reservation.getValue().get("schemaVersion"));
        assertTrue(reservation.getValue().containsKey("createdAt"));
        assertTrue(reservation.getValue().containsKey("updatedAt"));
    }

    @Test
    void createReusesValidReservationWithoutWrites() {
        stubGet(transaction, keyRef, validKey(KEY_ID, "c-1"));
        when(customersCollection.document("c-1")).thenReturn(customerRef);
        stubGet(transaction, customerRef, snapshot("c-1", customer("c-1", PHONE)));

        Map<String, Object> result = repository.createWithReservation(OWNER, payload(PHONE));

        assertEquals("c-1", result.get("id"));
        verify(transaction, never()).create(any(DocumentReference.class), anyMap());
        verify(transaction, never()).update(any(DocumentReference.class), anyMap());
        verify(transaction, never()).delete(any(DocumentReference.class));
    }

    @Test
    void createRejectsOrphanedReservation() {
        stubGet(transaction, keyRef, validKey(KEY_ID, "missing"));
        DocumentReference missingRef = ref("customers", "missing");
        when(customersCollection.document("missing")).thenReturn(missingRef);
        stubGet(transaction, missingRef, missingSnapshot("missing"));

        assertThrows(
                ConflictException.class,
                () -> repository.createWithReservation(OWNER, payload(PHONE))
        );
        verify(transaction, never()).create(any(DocumentReference.class), anyMap());
    }

    @Test
    void createRejectsOwnerMismatchReservation() {
        Map<String, Object> malformed = new LinkedHashMap<>();
        malformed.put("ownerId", "owner-b");
        malformed.put("customerId", "c-1");
        malformed.put("schemaVersion", 1);
        stubGet(transaction, keyRef, snapshot(KEY_ID, malformed));

        assertThrows(
                ConflictException.class,
                () -> repository.createWithReservation(OWNER, payload(PHONE))
        );
        verify(transaction, never()).create(any(DocumentReference.class), anyMap());
    }

    @Test
    void createRejectsExactLegacyCustomerWhenReservationMissing() {
        stubGet(transaction, keyRef, missingSnapshot(KEY_ID));
        when(emptyLegacySnapshot.getDocuments()).thenReturn(List.of(mock(QueryDocumentSnapshot.class)));

        assertThrows(
                ConflictException.class,
                () -> repository.createWithReservation(OWNER, payload(PHONE))
        );
        verify(transaction, never()).create(any(DocumentReference.class), anyMap());
    }

    @Test
    void createRejectsFormattedLegacyPhoneWithCountryCode() {
        stubGet(transaction, keyRef, missingSnapshot(KEY_ID));
        stubLegacyScan(List.of(legacyDocument("c-legacy", OWNER.uid(), "+91 98765 43210")));

        ConflictException exception = assertThrows(
                ConflictException.class,
                () -> repository.createWithReservation(OWNER, payload(PHONE))
        );

        assertEquals("An existing customer requires phone reservation repair.", exception.getMessage());
        verify(transaction, never()).create(any(DocumentReference.class), anyMap());
        verify(transaction, never()).create(eq(keyRef), anyMap());
    }

    @Test
    void createRejectsLegacyPhoneWithSeparators() {
        stubGet(transaction, localKeyRef, missingSnapshot(LOCAL_KEY_ID));
        stubLegacyScan(List.of(legacyDocument("c-local", OWNER.uid(), "98765-43210")));

        ConflictException exception = assertThrows(
                ConflictException.class,
                () -> repository.createWithReservation(OWNER, payload(LOCAL_PHONE))
        );

        assertEquals("An existing customer requires phone reservation repair.", exception.getMessage());
        verify(transaction, never()).create(any(DocumentReference.class), anyMap());
        verify(transaction, never()).create(eq(localKeyRef), anyMap());
    }

    @Test
    void createIgnoresLegacyPhoneBelongingToAnotherOwner() {
        stubGet(transaction, keyRef, missingSnapshot(KEY_ID));
        stubLegacyScan(List.of(legacyDocument("c-foreign", "owner-b", "+91 98765 43210")));

        Map<String, Object> result = repository.createWithReservation(OWNER, payload(PHONE));

        assertEquals("c-new", result.get("id"));
        verify(transaction).create(eq(newCustomerRef), anyMap());
        verify(transaction).create(eq(keyRef), anyMap());
    }

    @Test
    void existingReservationDoesNotRunLegacyScan() {
        stubGet(transaction, keyRef, validKey(KEY_ID, "c-1"));
        stubGet(transaction, customerRef, snapshot("c-1", customer("c-1", PHONE)));

        repository.createWithReservation(OWNER, payload(PHONE));

        verify(transaction, never()).get(legacyScanQuery);
        verify(transaction, never()).create(any(DocumentReference.class), anyMap());
    }

    @Test
    void createDoesNotConflictForDifferentNormalizedNumber() {
        stubGet(transaction, keyRef, missingSnapshot(KEY_ID));
        stubLegacyScan(List.of(legacyDocument("c-other", OWNER.uid(), OLD_PHONE)));

        Map<String, Object> result = repository.createWithReservation(OWNER, payload(PHONE));

        assertEquals("c-new", result.get("id"));
        verify(transaction).create(eq(newCustomerRef), anyMap());
        verify(transaction).create(eq(keyRef), anyMap());
    }

    @Test
    void createFailsClosedWhenLegacyScanIsTruncated() {
        stubGet(transaction, keyRef, missingSnapshot(KEY_ID));
        stubLegacyScan(Collections.nCopies(LEGACY_SCAN_LIMIT, mock(QueryDocumentSnapshot.class)));

        assertThrows(
                ServiceUnavailableException.class,
                () -> repository.createWithReservation(OWNER, payload(PHONE))
        );
        verify(transaction, never()).create(any(DocumentReference.class), anyMap());
        verify(transaction, never()).create(eq(keyRef), anyMap());
    }

    @Test
    void createRetrySeesCommittedReservationAndDoesNotWriteAgain() throws Exception {
        stubGet(transaction, keyRef, missingSnapshot(KEY_ID));
        repository.createWithReservation(OWNER, payload(PHONE));
        verify(transaction, times(1)).create(eq(newCustomerRef), anyMap());

        stubGet(transaction, keyRef, validKey(KEY_ID, "c-new"));
        stubGet(transaction, newCustomerRef, snapshot("c-new", customer("c-new", PHONE)));
        Object retried = capturedFunction.get().updateCallback(transaction);

        assertEquals("c-new", ((Map<?, ?>) retried).get("id"));
        verify(transaction, times(1)).create(eq(newCustomerRef), anyMap());
        verify(transaction, times(1)).create(eq(keyRef), anyMap());
    }

    @Test
    void updateWithUnchangedPhoneVerifiesReservationAndUpdatesOnlyCustomer() {
        stubGet(transaction, customerRef, snapshot("c-1", customer("c-1", PHONE)));
        stubGet(transaction, keyRef, validKey(KEY_ID, "c-1"));

        Map<String, Object> result = repository.updateWithReservation(
                OWNER,
                "c-1",
                current -> updatePayload(current, PHONE)
        );

        assertEquals("c-1", result.get("id"));
        verify(transaction).update(eq(customerRef), anyMap());
        verify(transaction, never()).create(any(DocumentReference.class), anyMap());
        verify(transaction, never()).delete(any(DocumentReference.class));
    }

    @Test
    void updatePhoneChangeReleasesOldReservationAndReservesNewOne() {
        stubGet(transaction, customerRef, snapshot("c-1", customer("c-1", OLD_PHONE)));
        stubGet(transaction, oldKeyRef, validKey(OLD_KEY_ID, "c-1"));
        stubGet(transaction, keyRef, missingSnapshot(KEY_ID));

        Map<String, Object> result = repository.updateWithReservation(
                OWNER,
                "c-1",
                current -> updatePayload(current, PHONE)
        );

        assertEquals(PHONE, result.get("phone"));
        verify(transaction).update(eq(customerRef), anyMap());
        verify(transaction).create(eq(keyRef), anyMap());
        verify(transaction).delete(oldKeyRef);
    }

    @Test
    void updateClearsPhoneAndReleasesOwnReservation() {
        stubGet(transaction, customerRef, snapshot("c-1", customer("c-1", OLD_PHONE)));
        stubGet(transaction, oldKeyRef, validKey(OLD_KEY_ID, "c-1"));

        Map<String, Object> result = repository.updateWithReservation(
                OWNER,
                "c-1",
                current -> updatePayload(current, "")
        );

        assertEquals("", result.get("phone"));
        verify(transaction).update(eq(customerRef), anyMap());
        verify(transaction).delete(oldKeyRef);
        verify(transaction, never()).create(any(DocumentReference.class), anyMap());
    }

    @Test
    void updateFailsClosedWhenOldReservationMissing() {
        stubGet(transaction, customerRef, snapshot("c-1", customer("c-1", OLD_PHONE)));
        stubGet(transaction, oldKeyRef, missingSnapshot(OLD_KEY_ID));
        stubGet(transaction, keyRef, missingSnapshot(KEY_ID));

        assertThrows(
                ConflictException.class,
                () -> repository.updateWithReservation(OWNER, "c-1", current -> updatePayload(current, PHONE))
        );
        verify(transaction, never()).update(any(DocumentReference.class), anyMap());
    }

    @Test
    void updateFailsClosedWhenNewReservationBelongsToAnotherCustomer() {
        stubGet(transaction, customerRef, snapshot("c-1", customer("c-1", OLD_PHONE)));
        stubGet(transaction, oldKeyRef, validKey(OLD_KEY_ID, "c-1"));
        stubGet(transaction, keyRef, validKey(KEY_ID, "c-other"));

        assertThrows(
                ConflictException.class,
                () -> repository.updateWithReservation(OWNER, "c-1", current -> updatePayload(current, PHONE))
        );
        verify(transaction, never()).update(any(DocumentReference.class), anyMap());
        verify(transaction, never()).delete(any(DocumentReference.class));
    }

    @Test
    void createDoesNotReportSuccessWhenReservationWriteFails() {
        stubGet(transaction, keyRef, missingSnapshot(KEY_ID));
        doThrow(new IllegalStateException("write failed"))
                .when(transaction).create(eq(keyRef), anyMap());

        assertThrows(
                IllegalStateException.class,
                () -> repository.createWithReservation(OWNER, payload(PHONE))
        );
        verify(transaction).create(eq(newCustomerRef), anyMap());
    }

    private static Map<String, Object> payload(String phone) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("name", "Name");
        result.put("phone", phone);
        result.put("gstin", "");
        result.put("address", "");
        result.put("createdAt", "now");
        return result;
    }

    private static Map<String, Object> updatePayload(Map<String, Object> current, String phone) {
        Map<String, Object> result = new LinkedHashMap<>(current);
        result.put("phone", phone);
        result.put("updatedAt", "later");
        return result;
    }

    private static Map<String, Object> customer(String id, String phone) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id);
        result.put("ownerId", OWNER.uid());
        result.put("name", "Name");
        result.put("phone", phone);
        result.put("gstin", "");
        result.put("address", "");
        return result;
    }

    private static DocumentSnapshot validKey(String id, String customerId) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("ownerId", OWNER.uid());
        data.put("customerId", customerId);
        data.put("schemaVersion", 1);
        data.put("createdAt", "now");
        data.put("updatedAt", "now");
        return snapshot(id, data);
    }

    private static QueryDocumentSnapshot legacyDocument(String id, String ownerId, String phone) {
        QueryDocumentSnapshot document = mock(QueryDocumentSnapshot.class);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", id);
        data.put("ownerId", ownerId);
        data.put("name", "Legacy");
        data.put("phone", phone);
        when(document.getData()).thenReturn(data);
        return document;
    }

    private void stubLegacyScan(List<QueryDocumentSnapshot> documents) {
        QuerySnapshot scanSnapshot = mock(QuerySnapshot.class);
        when(scanSnapshot.getDocuments()).thenReturn(documents);
        when(transaction.get(legacyScanQuery)).thenReturn(ApiFutures.immediateFuture(scanSnapshot));
    }
}
