package com.geeta.enterprises;

import com.geeta.enterprises.config.FirebaseAdmin;
import com.geeta.enterprises.dto.CustomerRequest;
import com.geeta.enterprises.dto.PageResponse;
import com.geeta.enterprises.exception.ConflictException;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.repository.CustomerRepository;
import com.geeta.enterprises.service.CustomerService;
import com.geeta.enterprises.util.CollectionNames;
import com.geeta.enterprises.util.Ids;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.FirestoreOptions;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.QuerySnapshot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs only under the Maven "emulator" profile with an explicit local
 * FIRESTORE_EMULATOR_HOST. It never reads production credentials or project IDs.
 */
class CustomerPhoneKeysEmulatorIT {

    private static final String PROJECT = "geeta-emulator-test";
    private static final AuthenticatedOwner OWNER_A = new AuthenticatedOwner(
            "owner-a", "owner-a@example.invalid", "Owner", "owner", Map.of()
    );
    private static final AuthenticatedOwner OWNER_B = new AuthenticatedOwner(
            "owner-b", "owner-b@example.invalid", "Owner", "owner", Map.of()
    );

    private static Firestore firestore;
    private CustomerRepository repository;
    private CustomerService service;

    @BeforeAll
    static void connectToEmulatorOnly() throws Exception {
        String host = requiredEmulatorHost();
        firestore = FirestoreOptions.newBuilder()
                .setProjectId(PROJECT)
                .setEmulatorHost(host)
                .build()
                .getService();
        firestore.getAll(firestore.collection("health").document("emulator")).get(5, TimeUnit.SECONDS);
    }

    @BeforeEach
    void setUp() {
        FirebaseAdmin firebase = new FirebaseAdmin(false, PROJECT, "") {
            @Override
            public Firestore firestore() {
                return firestore;
            }
        };
        repository = new CustomerRepository(firebase);
        service = new CustomerService(repository);
        deleteCollections();
    }

    @AfterEach
    void tearDown() throws Exception {
        deleteCollections();
    }

    @Test
    void competingCreatesForSameOwnerAndPhoneDoNotDuplicate() throws Exception {
        List<Object> results = runConcurrently(
                () -> service.create(OWNER_A, request("First", "919876543210")),
                () -> service.create(OWNER_A, request("Second", "+91 98765 43210"))
        );

        assertEquals(2, results.size());
        assertEquals(1, count(CollectionNames.CUSTOMERS));
        assertEquals(1, count(CollectionNames.CUSTOMER_PHONE_KEYS));
        String keyId = Ids.customerPhoneKeyId(OWNER_A.uid(), "919876543210");
        Map<String, Object> key = document(CollectionNames.CUSTOMER_PHONE_KEYS, keyId);
        assertEquals(OWNER_A.uid(), key.get("ownerId"));
        Map<String, Object> customer = document(CollectionNames.CUSTOMERS, String.valueOf(key.get("customerId")));
        assertEquals("919876543210", customer.get("phone"));
    }

    @Test
    void samePhoneUnderDifferentOwnersUsesDifferentReservations() throws Exception {
        service.create(OWNER_A, request("Owner A", "9990000002"));
        service.create(OWNER_B, request("Owner B", "9990000002"));

        assertEquals(2, count(CollectionNames.CUSTOMERS));
        assertEquals(2, count(CollectionNames.CUSTOMER_PHONE_KEYS));
        assertTrue(documentExists(
                CollectionNames.CUSTOMER_PHONE_KEYS,
                Ids.customerPhoneKeyId(OWNER_A.uid(), "9990000002")
        ));
        assertTrue(documentExists(
                CollectionNames.CUSTOMER_PHONE_KEYS,
                Ids.customerPhoneKeyId(OWNER_B.uid(), "9990000002")
        ));
    }

    @Test
    void competingPhoneChangesDoNotPartiallySwapReservations() throws Exception {
        Map<String, Object> first = service.create(OWNER_A, request("First", "9990000011"));
        Map<String, Object> second = service.create(OWNER_A, request("Second", "9990000022"));

        List<Object> results = runConcurrently(
                () -> service.update(OWNER_A, String.valueOf(first.get("id")), request(null, "9990000022", null, null)),
                () -> service.update(OWNER_A, String.valueOf(second.get("id")), request(null, "9990000011", null, null))
        );

        assertTrue(results.stream().anyMatch(ConflictException.class::isInstance));
        assertTrue(documentExists(
                CollectionNames.CUSTOMER_PHONE_KEYS,
                Ids.customerPhoneKeyId(OWNER_A.uid(), "9990000011")
        ));
        assertTrue(documentExists(
                CollectionNames.CUSTOMER_PHONE_KEYS,
                Ids.customerPhoneKeyId(OWNER_A.uid(), "9990000022")
        ));
        Map<String, Object> firstKey = document(
                CollectionNames.CUSTOMER_PHONE_KEYS,
                Ids.customerPhoneKeyId(OWNER_A.uid(), "9990000011")
        );
        Map<String, Object> secondKey = document(
                CollectionNames.CUSTOMER_PHONE_KEYS,
                Ids.customerPhoneKeyId(OWNER_A.uid(), "9990000022")
        );
        assertEquals("9990000011", document(
                CollectionNames.CUSTOMERS,
                String.valueOf(firstKey.get("customerId"))
        ).get("phone"));
        assertEquals("9990000022", document(
                CollectionNames.CUSTOMERS,
                String.valueOf(secondKey.get("customerId"))
        ).get("phone"));
    }

    @Test
    void conflictingPhoneClaimLeavesCustomerAndReservationsUnchanged() {
        Map<String, Object> customer = service.create(OWNER_A, request("Customer", "9990000033"));
        String customerId = String.valueOf(customer.get("id"));
        String targetKeyId = Ids.customerPhoneKeyId(OWNER_A.uid(), "9990000044");

        Map<String, Object> conflictingKey = new LinkedHashMap<>();
        conflictingKey.put("ownerId", OWNER_A.uid());
        conflictingKey.put("customerId", "other-customer");
        conflictingKey.put("schemaVersion", 1);
        conflictingKey.put("createdAt", "now");
        conflictingKey.put("updatedAt", "now");
        firestore.collection(CollectionNames.CUSTOMER_PHONE_KEYS)
                .document(targetKeyId).set(conflictingKey);

        assertThrows(
                ConflictException.class,
                () -> service.update(OWNER_A, customerId, request(null, "9990000044", null, null))
        );

        assertEquals("9990000033", document(CollectionNames.CUSTOMERS, customerId).get("phone"));
        assertEquals("other-customer", document(CollectionNames.CUSTOMER_PHONE_KEYS, targetKeyId).get("customerId"));
        assertTrue(documentExists(
                CollectionNames.CUSTOMER_PHONE_KEYS,
                Ids.customerPhoneKeyId(OWNER_A.uid(), "9990000033")
        ));
    }

    private static String requiredEmulatorHost() {
        String host = System.getenv("FIRESTORE_EMULATOR_HOST");
        if (host == null || host.isBlank()) {
            throw new IllegalStateException(
                    "FIRESTORE_EMULATOR_HOST must be set to a local Firestore emulator before running emulator tests."
            );
        }
        String uriValue = host.contains("://") ? host : "http://" + host;
        String hostname = URI.create(uriValue).getHost();
        if (hostname == null || !Set.of("localhost", "127.0.0.1", "[::1]").contains(hostname)) {
            throw new IllegalStateException("Refusing to run emulator tests against non-local host: " + host);
        }
        return host;
    }

    private static CustomerRequest request(String name, String phone) {
        return new CustomerRequest(name, phone, null, null);
    }

    private static CustomerRequest request(String name, String phone, String gstin, String address) {
        return new CustomerRequest(name, phone, gstin, address);
    }

    private static List<Object> runConcurrently(Callable<?>... tasks) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(tasks.length);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        for (Callable<?> task : tasks) {
            futures.add(executor.submit(() -> {
                start.await();
                return task.call();
            }));
        }
        start.countDown();
        List<Object> results = new ArrayList<>();
        try {
            for (Future<?> future : futures) {
                try {
                    results.add(future.get(30, TimeUnit.SECONDS));
                } catch (ExecutionException exception) {
                    results.add(exception.getCause() == null ? exception : exception.getCause());
                }
            }
        } finally {
            executor.shutdownNow();
        }
        return results;
    }

    private long count(String collection) throws Exception {
        QuerySnapshot snapshot = firestore.collection(collection).get().get(15, TimeUnit.SECONDS);
        return snapshot.getDocuments().size();
    }

    private boolean documentExists(String collection, String id) {
        try {
            return firestore.collection(collection).document(id).get().get(10, TimeUnit.SECONDS).exists();
        } catch (Exception exception) {
            throw new IllegalStateException("Emulator read failed.", exception);
        }
    }

    private Map<String, Object> document(String collection, String id) {
        try {
            Map<String, Object> data = firestore.collection(collection).document(id)
                    .get().get(10, TimeUnit.SECONDS).getData();
            return data == null ? Map.of() : data;
        } catch (Exception exception) {
            throw new IllegalStateException("Emulator read failed.", exception);
        }
    }

    private static void deleteCollections() {
        try {
            for (String collection : List.of(CollectionNames.CUSTOMERS, CollectionNames.CUSTOMER_PHONE_KEYS)) {
                QuerySnapshot snapshot = firestore.collection(collection).get().get(15, TimeUnit.SECONDS);
                for (QueryDocumentSnapshot document : snapshot.getDocuments()) {
                    DocumentReference reference = firestore.collection(collection).document(document.getId());
                    reference.delete().get(10, TimeUnit.SECONDS);
                }
            }
        } catch (Exception exception) {
            throw new IllegalStateException("Emulator cleanup failed.", exception);
        }
    }
}
