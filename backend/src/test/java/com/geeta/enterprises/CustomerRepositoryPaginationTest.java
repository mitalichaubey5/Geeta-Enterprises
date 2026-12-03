package com.geeta.enterprises;

import com.geeta.enterprises.config.FirebaseAdmin;
import com.geeta.enterprises.dto.PageResponse;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.repository.CustomerRepository;
import com.google.api.core.ApiFutures;
import com.google.cloud.firestore.AggregateQuery;
import com.google.cloud.firestore.AggregateQuerySnapshot;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Query;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.QuerySnapshot;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CustomerRepositoryPaginationTest {

    private static final AuthenticatedOwner OWNER = new AuthenticatedOwner(
            "owner-a", "owner@example.invalid", "Owner", "owner", Map.of()
    );

    @Mock
    private FirebaseAdmin firebase;
    @Mock
    private Firestore firestore;
    @Mock
    private CollectionReference customersCollection;
    @Mock
    private Query baseQuery;
    @Mock
    private Query orderedQuery;
    @Mock
    private Query pageQuery;
    @Mock
    private Query unorderedQuery;
    @Mock
    private AggregateQuery countQuery;
    @Mock
    private AggregateQuerySnapshot countSnapshot;
    @Mock
    private QuerySnapshot pageSnapshot;

    private CustomerRepository repository;

    @BeforeEach
    void setUp() throws Exception {
        repository = new CustomerRepository(firebase);
        when(firebase.firestore()).thenReturn(firestore);
        when(firestore.collection("customers")).thenReturn(customersCollection);
        when(customersCollection.whereEqualTo("ownerId", OWNER.uid())).thenReturn(baseQuery);
        when(baseQuery.count()).thenReturn(countQuery);
        when(countQuery.get()).thenReturn(ApiFutures.immediateFuture(countSnapshot));
        when(countSnapshot.getCount()).thenReturn(250L);
        when(baseQuery.orderBy("name")).thenReturn(orderedQuery);
        when(orderedQuery.offset(100)).thenReturn(pageQuery);
        when(pageQuery.limit(100)).thenReturn(pageQuery);
        List<QueryDocumentSnapshot> documents = List.of(
                queryDocument("c-2", Map.of("id", "c-2", "ownerId", OWNER.uid(), "name", "Beta")),
                queryDocument("c-1", Map.of("id", "c-1", "ownerId", OWNER.uid(), "name", "Alpha"))
        );
        when(pageSnapshot.getDocuments()).thenReturn(documents);
    }

    @Test
    void pageUsesOffsetPaginationAndReportsTotal() {
        when(pageQuery.get()).thenReturn(ApiFutures.immediateFuture(pageSnapshot));

        PageResponse<Map<String, Object>> result = repository.page(OWNER, 1, 100);

        assertEquals(1, result.page());
        assertEquals(100, result.size());
        assertEquals(250L, result.total());
        assertTrue(result.hasMore());
        assertEquals(2, result.items().size());
        assertEquals("Alpha", result.items().get(0).get("name"));
        verify(orderedQuery).offset(100);
        verify(pageQuery).limit(100);
    }

    @Test
    void pageFallsBackToUnorderedOffsetWithoutTruncating() {
        when(pageQuery.get()).thenReturn(ApiFutures.immediateFailedFuture(
                new StatusRuntimeException(Status.FAILED_PRECONDITION.withDescription("Index missing"))
        ));
        when(baseQuery.offset(100)).thenReturn(unorderedQuery);
        when(unorderedQuery.limit(100)).thenReturn(unorderedQuery);
        when(unorderedQuery.get()).thenReturn(ApiFutures.immediateFuture(pageSnapshot));

        PageResponse<Map<String, Object>> result = repository.page(OWNER, 1, 100);

        assertEquals(2, result.items().size());
        assertEquals("Alpha", result.items().get(0).get("name"));
        assertEquals(250L, result.total());
        assertTrue(result.hasMore());
        verify(baseQuery).offset(100);
        verify(unorderedQuery).limit(100);
    }

    private static QueryDocumentSnapshot queryDocument(String id, Map<String, Object> data) {
        QueryDocumentSnapshot document = mock(QueryDocumentSnapshot.class);
        when(document.exists()).thenReturn(true);
        when(document.getId()).thenReturn(id);
        when(document.getData()).thenReturn(data);
        return document;
    }
}
