package com.geeta.enterprises;

import com.geeta.enterprises.config.FirebaseAdmin;
import com.geeta.enterprises.exception.BadRequestException;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.repository.NotificationRepository;
import com.geeta.enterprises.repository.ProductRepository;
import com.geeta.enterprises.service.NotificationService;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.WriteBatch;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class NotificationServiceTest {

    private static final AuthenticatedOwner OWNER = new AuthenticatedOwner(
            "owner-a", "owner@example.invalid", "Owner", "owner", Map.of()
    );

    @Mock
    private FirebaseAdmin firebase;
    @Mock
    private NotificationRepository notificationRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private Firestore firestore;
    @Mock
    private CollectionReference collection;
    @Mock
    private WriteBatch batch;

    @Test
    void lowStockPayloadRejectsForeignProduct() {
        Map<String, Object> foreignProduct = product("p1", "owner-b");

        BadRequestException exception = assertThrows(
                BadRequestException.class,
                () -> NotificationService.lowStockPayload(OWNER, foreignProduct)
        );

        assertEquals("Product does not belong to this owner.", exception.getMessage());
    }

    @Test
    void lowStockPayloadAcceptsOwnedProduct() {
        Map<String, Object> payload = NotificationService.lowStockPayload(OWNER, product("p1", OWNER.uid()));

        assertEquals(OWNER.uid(), payload.get("ownerId"));
        assertEquals("p1", payload.get("productId"));
        assertEquals("lowstock_p1", payload.get("dedupeKey"));
    }

    @Test
    void canWriteLowStockNotificationChecksDocumentOwner() {
        assertTrue(NotificationService.canWriteLowStockNotification(missingSnapshot("lowstock_p1"), OWNER.uid()));
        assertTrue(NotificationService.canWriteLowStockNotification(
                snapshot("lowstock_p1", Map.of("ownerId", OWNER.uid())), OWNER.uid()
        ));
        assertFalse(NotificationService.canWriteLowStockNotification(
                snapshot("lowstock_p1", Map.of("ownerId", "owner-b")), OWNER.uid()
        ));
    }

    @Test
    void syncSkipsLowStockTargetOwnedByAnotherOwner() {
        NotificationService service = new NotificationService(firebase, notificationRepository, productRepository);
        DocumentReference notificationRef = ref("notifications", "lowstock_p1");
        when(firebase.firestore()).thenReturn(firestore);
        when(firestore.batch()).thenReturn(batch);
        when(firestore.collection("notifications")).thenReturn(collection);
        when(collection.document("lowstock_p1")).thenReturn(notificationRef);
        when(productRepository.list(OWNER, true, 1000)).thenReturn(List.of(product("p1", OWNER.uid())));
        when(notificationRepository.list(OWNER, 1000)).thenReturn(List.of());
        com.google.cloud.firestore.DocumentSnapshot foreignTarget =
                snapshot("lowstock_p1", Map.of("ownerId", "owner-b", "read", false));
        when(notificationRepository.getById("lowstock_p1")).thenReturn(foreignTarget);

        Map<String, Object> result = service.sync(OWNER);

        assertEquals(0, result.get("created"));
        assertEquals(0, result.get("resolved"));
        verify(batch, never()).set(any(DocumentReference.class), anyMap());
        verify(batch, never()).commit();
    }

    private static Map<String, Object> product(String id, String ownerId) {
        Map<String, Object> product = new LinkedHashMap<>();
        product.put("id", id);
        product.put("ownerId", ownerId);
        product.put("name", "Low Stock Product");
        product.put("unit", "Piece");
        product.put("quantity", 1d);
        product.put("minimumStock", 5d);
        product.put("active", true);
        return product;
    }
}
