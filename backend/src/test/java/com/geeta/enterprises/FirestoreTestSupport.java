package com.geeta.enterprises;

import com.google.api.core.ApiFutures;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Transaction;

import java.util.Map;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

final class FirestoreTestSupport {

    private FirestoreTestSupport() {
    }

    static DocumentReference ref(String collection, String id) {
        DocumentReference reference = mock(DocumentReference.class);
        when(reference.getId()).thenReturn(id);
        when(reference.getPath()).thenReturn(collection + "/" + id);
        return reference;
    }

    static DocumentSnapshot snapshot(String id, Map<String, Object> data) {
        DocumentSnapshot snapshot = mock(DocumentSnapshot.class);
        when(snapshot.exists()).thenReturn(data != null);
        when(snapshot.getId()).thenReturn(id);
        when(snapshot.getData()).thenReturn(data);
        return snapshot;
    }

    static DocumentSnapshot missingSnapshot(String id) {
        return snapshot(id, null);
    }

    static void stubGet(Transaction transaction, DocumentReference reference, DocumentSnapshot snapshot) {
        when(transaction.get(reference)).thenReturn(ApiFutures.immediateFuture(snapshot));
    }
}
