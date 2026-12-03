package com.geeta.enterprises.repository;

import com.geeta.enterprises.config.FirebaseAdmin;
import com.geeta.enterprises.dto.PageResponse;
import com.geeta.enterprises.exception.BadRequestException;
import com.geeta.enterprises.exception.ConflictException;
import com.geeta.enterprises.exception.NotFoundException;
import com.geeta.enterprises.exception.ServiceUnavailableException;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.util.CollectionNames;
import com.geeta.enterprises.util.Ids;
import com.geeta.enterprises.util.Maps;
import com.geeta.enterprises.util.Transactions;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Query;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.QuerySnapshot;
import com.google.cloud.firestore.Transaction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.UnaryOperator;

@Repository
public class CustomerRepository extends FirestoreRepository {

    private static final Logger log = LoggerFactory.getLogger(CustomerRepository.class);
    private static final int RESERVATION_SCHEMA_VERSION = 1;
    private static final int LEGACY_GUARD_SCAN_LIMIT = 2000;

    public CustomerRepository(FirebaseAdmin firebase) {
        super(firebase);
    }

    public List<Map<String, Object>> list(AuthenticatedOwner owner, int max) {
        return listOwner(CollectionNames.CUSTOMERS, owner.uid(), max).stream()
                .sorted(Comparator.comparing(customer -> Maps.string(customer, "name").toLowerCase()))
                .toList();
    }

    public PageResponse<Map<String, Object>> page(AuthenticatedOwner owner, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = clamp(size);
        long offset = (long) safePage * safeSize;
        Query baseQuery = db().collection(CollectionNames.CUSTOMERS).whereEqualTo("ownerId", owner.uid());
        long total = count(baseQuery);

        if (offset > Integer.MAX_VALUE) {
            return new PageResponse<>(List.of(), safePage, safeSize, total, false);
        }

        List<Map<String, Object>> rows = fetchPage(baseQuery, (int) offset, safeSize);
        boolean hasMore = offset + rows.size() < total;
        return new PageResponse<>(rows, safePage, safeSize, total, hasMore);
    }

    private long count(Query query) {
        try {
            return query.count().get().get(20, TimeUnit.SECONDS).getCount();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("The customer count could not be completed.", exception);
        } catch (ExecutionException | TimeoutException exception) {
            throw new ServiceUnavailableException("The customer count could not be completed.", exception);
        }
    }

    private List<Map<String, Object>> fetchPage(Query baseQuery, int offset, int size) {
        try {
            Query pagedQuery = baseQuery.orderBy("name").offset(offset).limit(size);
            return documents(pagedQuery.get().get(25, TimeUnit.SECONDS));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("The customer page could not be completed.", exception);
        } catch (ExecutionException exception) {
            if (!isMissingIndex(exception)) {
                throw new ServiceUnavailableException("The customer page could not be completed.", exception);
            }
            log.warn("Firestore customer name index is unavailable; using an unordered page fallback.");
            return fetchUnorderedPage(baseQuery, offset, size);
        } catch (TimeoutException exception) {
            throw new ServiceUnavailableException("The customer page could not be completed.", exception);
        }
    }

    private List<Map<String, Object>> fetchUnorderedPage(Query baseQuery, int offset, int size) {
        try {
            return documents(baseQuery.offset(offset).limit(size).get().get(25, TimeUnit.SECONDS));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("The customer page could not be completed.", exception);
        } catch (ExecutionException | TimeoutException exception) {
            throw new ServiceUnavailableException("The customer page could not be completed.", exception);
        }
    }

    private List<Map<String, Object>> documents(QuerySnapshot snapshot) {
        List<Map<String, Object>> result = new ArrayList<>();
        snapshot.getDocuments().forEach(document -> {
            Map<String, Object> data = Maps.document(document);
            if (data != null) {
                result.add(data);
            }
        });
        result.sort(Comparator.comparing(customer -> Maps.string(customer, "name").toLowerCase()));
        return result;
    }

    public Optional<Map<String, Object>> findByPhone(AuthenticatedOwner owner, String phone) {
        String normalized = normalisePhone(phone);
        if (normalized.isBlank()) {
            return Optional.empty();
        }
        List<Map<String, Object>> candidates = listOwnerFiltered(
                CollectionNames.CUSTOMERS,
                owner.uid(),
                Map.of("phone", normalized),
                2000
        );
        Optional<Map<String, Object>> match = candidates.stream()
                .filter(customer -> normalized.equals(normalisePhone(Maps.string(customer, "phone"))))
                .findFirst();
        if (match.isPresent()) {
            return match;
        }
        return list(owner, 2000).stream()
                .filter(customer -> normalized.equals(normalisePhone(Maps.string(customer, "phone"))))
                .findFirst();
    }

    public Map<String, Object> require(AuthenticatedOwner owner, String customerId) {
        return requireOwned(CollectionNames.CUSTOMERS, customerId, owner.uid(), "Customer not found.");
    }

    public static String normalisePhone(String phone) {
        return phone == null ? "" : phone.replaceAll("\\D", "");
    }

    public String create(AuthenticatedOwner owner, Map<String, Object> payload) {
        payload.put("ownerId", owner.uid());
        return create(CollectionNames.CUSTOMERS, payload);
    }

    public void update(AuthenticatedOwner owner, String customerId, Map<String, Object> payload) {
        requireOwned(CollectionNames.CUSTOMERS, customerId, owner.uid(), "Customer not found.");
        update(CollectionNames.CUSTOMERS, customerId, payload);
    }

    /**
     * Creates a customer and its deterministic phone reservation atomically.
     * An existing valid reservation preserves the API's existing reuse behavior.
     */
    public Map<String, Object> createWithReservation(AuthenticatedOwner owner, Map<String, Object> payload) {
        String phone = requiredCanonicalPhone(payload);
        DocumentReference keyRef = phoneKeyRef(owner, phone);
        return inTransaction(transaction -> {
            DocumentSnapshot keySnapshot = Transactions.get(transaction, keyRef);
            if (keySnapshot.exists()) {
                return reuseReservedCustomer(transaction, owner, phone, keySnapshot);
            }

            rejectLegacyPhone(transaction, owner, phone);
            DocumentReference customerRef = newDocRef(CollectionNames.CUSTOMERS);
            Map<String, Object> customerPayload = customerPayload(owner, payload, false);
            transaction.create(customerRef, customerPayload);
            transaction.create(keyRef, reservationPayload(owner, customerRef.getId(), reservationTimestamp(payload)));

            Map<String, Object> result = new LinkedHashMap<>(customerPayload);
            result.put("id", customerRef.getId());
            return result;
        });
    }

    /**
     * Sale-time directory upsert using the same reservation mechanism. Existing
     * reservations are refreshed; missing reservations create customer and key
     * atomically. Conflicts are never silently consumed.
     */
    public String upsertWithReservation(AuthenticatedOwner owner, Map<String, Object> payload) {
        String phone = requiredCanonicalPhone(payload);
        DocumentReference keyRef = phoneKeyRef(owner, phone);
        return inTransaction(transaction -> {
            DocumentSnapshot keySnapshot = Transactions.get(transaction, keyRef);
            if (keySnapshot.exists()) {
                if (!validReservation(keySnapshot, owner, null)) {
                    throw new ConflictException("Customer phone reservation requires repair.");
                }
                Map<String, Object> keyData = keySnapshot.getData();
                String customerId = Maps.string(keyData, "customerId");
                DocumentReference customerRef = docRef(CollectionNames.CUSTOMERS, customerId);
                DocumentSnapshot customerSnapshot = Transactions.get(transaction, customerRef);
                Map<String, Object> customer = Maps.document(customerSnapshot);
                if (customer == null
                        || !owner.uid().equals(Maps.string(customer, "ownerId"))
                        || !phone.equals(normalisePhone(Maps.string(customer, "phone")))) {
                    throw new ConflictException("Customer phone reservation requires repair.");
                }
                transaction.update(customerRef, payload);
                return customerId;
            }

            rejectLegacyPhone(transaction, owner, phone);
            DocumentReference customerRef = newDocRef(CollectionNames.CUSTOMERS);
            Map<String, Object> customerPayload = customerPayload(owner, payload, true);
            transaction.create(customerRef, customerPayload);
            transaction.create(keyRef, reservationPayload(owner, customerRef.getId(), reservationTimestamp(payload)));
            return customerRef.getId();
        });
    }

    /**
     * Updates a customer and all affected reservations atomically. The resolver
     * receives the transactionally read customer and returns the complete
     * customer payload after applying changed fields.
     */
    public Map<String, Object> updateWithReservation(
            AuthenticatedOwner owner,
            String customerId,
            UnaryOperator<Map<String, Object>> resolver
    ) {
        return inTransaction(transaction -> {
            DocumentReference customerRef = docRef(CollectionNames.CUSTOMERS, customerId);
            DocumentSnapshot customerSnapshot = Transactions.get(transaction, customerRef);
            Map<String, Object> current = Maps.document(customerSnapshot);
            if (current == null || !owner.uid().equals(Maps.string(current, "ownerId"))) {
                throw new NotFoundException("Customer not found.");
            }

            Map<String, Object> resolved = resolver.apply(new LinkedHashMap<>(current));
            String newPhone = normalisePhone(Maps.string(resolved, "phone"));
            resolved.put("phone", newPhone);
            String oldPhone = normalisePhone(Maps.string(current, "phone"));

            DocumentReference oldKeyRef = oldPhone.isBlank() ? null : phoneKeyRef(owner, oldPhone);
            DocumentReference newKeyRef = newPhone.isBlank() ? null : phoneKeyRef(owner, newPhone);
            DocumentSnapshot oldKeySnapshot = oldKeyRef == null ? null : Transactions.get(transaction, oldKeyRef);
            DocumentSnapshot newKeySnapshot = newKeyRef == null
                    ? null
                    : newPhone.equals(oldPhone) ? oldKeySnapshot : Transactions.get(transaction, newKeyRef);

            boolean createNewKey = false;
            boolean deleteOldKey = false;
            if (oldPhone.equals(newPhone)) {
                if (!newPhone.isBlank() && !validReservation(oldKeySnapshot, owner, customerId)) {
                    throw new ConflictException("Customer phone reservation requires repair.");
                }
            } else {
                if (!newPhone.isBlank()) {
                    if (newKeySnapshot.exists()) {
                        if (!validReservation(newKeySnapshot, owner, customerId)) {
                            throw new ConflictException("Another customer already uses this phone number.");
                        }
                    } else {
                        createNewKey = true;
                    }
                }
                if (!oldPhone.isBlank()) {
                    if (!validReservation(oldKeySnapshot, owner, customerId)) {
                        throw new ConflictException("Customer phone reservation requires repair.");
                    }
                    deleteOldKey = true;
                }
            }

            transaction.update(customerRef, resolved);
            if (createNewKey) {
                transaction.create(newKeyRef, reservationPayload(owner, customerId, reservationTimestamp(resolved)));
            }
            if (deleteOldKey) {
                transaction.delete(oldKeyRef);
            }

            Map<String, Object> result = new LinkedHashMap<>(current);
            result.putAll(resolved);
            result.put("id", customerId);
            return result;
        });
    }

    private Map<String, Object> reuseReservedCustomer(
            Transaction transaction,
            AuthenticatedOwner owner,
            String phone,
            DocumentSnapshot keySnapshot
    ) {
        if (!validReservation(keySnapshot, owner, null)) {
            throw new ConflictException("Customer phone reservation requires repair.");
        }
        String customerId = Maps.string(keySnapshot.getData(), "customerId");
        DocumentReference customerRef = docRef(CollectionNames.CUSTOMERS, customerId);
        DocumentSnapshot customerSnapshot = Transactions.get(transaction, customerRef);
        Map<String, Object> customer = Maps.document(customerSnapshot);
        if (customer == null
                || !owner.uid().equals(Maps.string(customer, "ownerId"))
                || !phone.equals(normalisePhone(Maps.string(customer, "phone")))) {
            throw new ConflictException("Customer phone reservation requires repair.");
        }
        return customer;
    }

    private void rejectLegacyPhone(Transaction transaction, AuthenticatedOwner owner, String phone) {
        Query exactQuery = db().collection(CollectionNames.CUSTOMERS)
                .whereEqualTo("ownerId", owner.uid())
                .whereEqualTo("phone", phone)
                .limit(1);
        Query normalizedQuery = db().collection(CollectionNames.CUSTOMERS)
                .whereEqualTo("ownerId", owner.uid())
                .limit(LEGACY_GUARD_SCAN_LIMIT);
        try {
            QuerySnapshot exactSnapshot = transaction.get(exactQuery).get(20, TimeUnit.SECONDS);
            if (exactSnapshot != null && !exactSnapshot.getDocuments().isEmpty()) {
                throw legacyConflict();
            }

            QuerySnapshot ownerSnapshot = transaction.get(normalizedQuery).get(20, TimeUnit.SECONDS);
            if (ownerSnapshot == null) {
                throw new ServiceUnavailableException("The customer reservation check could not be completed.");
            }
            List<QueryDocumentSnapshot> documents = ownerSnapshot.getDocuments();
            if (documents.size() >= LEGACY_GUARD_SCAN_LIMIT) {
                throw new ServiceUnavailableException("The customer reservation check could not scan all legacy customers.");
            }
            for (QueryDocumentSnapshot document : documents) {
                Map<String, Object> data = document.getData();
                if (data == null || !owner.uid().equals(Maps.string(data, "ownerId"))) {
                    continue;
                }
                if (phone.equals(normalisePhone(Maps.string(data, "phone")))) {
                    throw legacyConflict();
                }
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("The customer reservation check was interrupted.", exception);
        } catch (ExecutionException | TimeoutException exception) {
            Throwable cause = exception.getCause() == null ? exception : exception.getCause();
            if (cause instanceof ConflictException conflictException) {
                throw conflictException;
            }
            throw new ServiceUnavailableException("The customer reservation check could not be completed.", exception);
        }
    }

    private static ConflictException legacyConflict() {
        return new ConflictException("An existing customer requires phone reservation repair.");
    }

    private boolean validReservation(DocumentSnapshot snapshot, AuthenticatedOwner owner, String customerId) {
        if (snapshot == null || !snapshot.exists()) {
            return false;
        }
        Map<String, Object> data = snapshot.getData();
        if (data == null
                || !owner.uid().equals(Maps.string(data, "ownerId"))
                || Maps.string(data, "customerId").isBlank()) {
            return false;
        }
        Object version = data.get("schemaVersion");
        if (!(version instanceof Number number) || number.intValue() != RESERVATION_SCHEMA_VERSION) {
            return false;
        }
        return customerId == null || customerId.equals(Maps.string(data, "customerId"));
    }

    private DocumentReference phoneKeyRef(AuthenticatedOwner owner, String canonicalPhone) {
        return docRef(CollectionNames.CUSTOMER_PHONE_KEYS, Ids.customerPhoneKeyId(owner.uid(), canonicalPhone));
    }

    private String requiredCanonicalPhone(Map<String, Object> payload) {
        String phone = normalisePhone(Maps.string(payload, "phone"));
        if (phone.isBlank()) {
            throw new BadRequestException("A phone number is required for reservation.");
        }
        return phone;
    }

    private Map<String, Object> customerPayload(AuthenticatedOwner owner, Map<String, Object> payload, boolean includeUpdatedAt) {
        Map<String, Object> result = new LinkedHashMap<>(payload);
        result.put("ownerId", owner.uid());
        result.put("phone", normalisePhone(Maps.string(payload, "phone")));
        if (!result.containsKey("createdAt")) {
            result.put("createdAt", reservationTimestamp(payload));
        }
        if (includeUpdatedAt && !result.containsKey("updatedAt")) {
            result.put("updatedAt", reservationTimestamp(payload));
        }
        return result;
    }

    private Map<String, Object> reservationPayload(AuthenticatedOwner owner, String customerId, Object now) {
        Map<String, Object> reservation = new LinkedHashMap<>();
        reservation.put("ownerId", owner.uid());
        reservation.put("customerId", customerId);
        reservation.put("schemaVersion", RESERVATION_SCHEMA_VERSION);
        reservation.put("createdAt", now);
        reservation.put("updatedAt", now);
        return reservation;
    }

    private Object reservationTimestamp(Map<String, Object> payload) {
        Object created = payload.get("createdAt");
        if (created != null) {
            return created;
        }
        Object updated = payload.get("updatedAt");
        return updated == null ? Timestamp.now() : updated;
    }
}
