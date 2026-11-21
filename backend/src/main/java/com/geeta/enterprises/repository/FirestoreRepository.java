package com.geeta.enterprises.repository;

import com.geeta.enterprises.config.FirebaseAdmin;
import com.geeta.enterprises.exception.NotFoundException;
import com.geeta.enterprises.exception.ServiceUnavailableException;
import com.geeta.enterprises.util.Maps;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.FirestoreException;
import com.google.cloud.firestore.Query;
import com.google.cloud.firestore.QuerySnapshot;
import com.google.cloud.firestore.Transaction;
import io.grpc.Status;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public abstract class FirestoreRepository {

    private static final Logger log = LoggerFactory.getLogger(FirestoreRepository.class);

    protected final FirebaseAdmin firebase;

    protected FirestoreRepository(FirebaseAdmin firebase) {
        this.firebase = firebase;
    }

    protected Firestore db() {
        return firebase.firestore();
    }

    protected DocumentReference reference(String collection, String id) {
        return db().collection(collection).document(id);
    }

    protected DocumentSnapshot get(String collection, String id) {
        try {
            return reference(collection, id).get().get(20, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("The database request was interrupted.", exception);
        } catch (ExecutionException | TimeoutException exception) {
            throw new ServiceUnavailableException("The database request could not be completed.", exception);
        }
    }

    protected Map<String, Object> requireOwned(String collection, String id, String ownerId, String notFoundMessage) {
        DocumentSnapshot snapshot = get(collection, id);
        Map<String, Object> document = Maps.document(snapshot);
        if (document == null || !ownerId.equals(Maps.string(document, "ownerId"))) {
            throw new NotFoundException(notFoundMessage);
        }
        return document;
    }

    protected List<Map<String, Object>> listOwner(String collection, String ownerId, int max) {
        try {
            Query query = db().collection(collection)
                    .whereEqualTo("ownerId", ownerId)
                    .limit(clamp(max));
            QuerySnapshot snapshot = query.get().get(25, TimeUnit.SECONDS);
            List<Map<String, Object>> result = new ArrayList<>();
            snapshot.getDocuments().forEach(document -> {
                Map<String, Object> data = Maps.document(document);
                if (data != null) {
                    result.add(data);
                }
            });
            return result;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("The database request was interrupted.", exception);
        } catch (ExecutionException | TimeoutException exception) {
            throw new ServiceUnavailableException("The database query could not be completed.", exception);
        }
    }

    protected List<Map<String, Object>> listOwnerOrdered(
            String collection,
            String ownerId,
            String orderField,
            boolean descending,
            int max
    ) {
        try {
            Query query = db().collection(collection)
                    .whereEqualTo("ownerId", ownerId)
                    .orderBy(orderField, descending ? Query.Direction.DESCENDING : Query.Direction.ASCENDING)
                    .limit(clamp(max));
            QuerySnapshot snapshot = query.get().get(25, TimeUnit.SECONDS);
            List<Map<String, Object>> result = new ArrayList<>();
            snapshot.getDocuments().forEach(document -> {
                Map<String, Object> data = Maps.document(document);
                if (data != null) {
                    result.add(data);
                }
            });
            return result;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("The database request was interrupted.", exception);
        } catch (ExecutionException exception) {
            if (isMissingIndex(exception)) {
                log.warn("Firestore index for {}.{} is not available; using an unordered fallback.", collection, orderField);
                return listOwner(collection, ownerId, max);
            }
            throw new ServiceUnavailableException("The database query could not be completed.", exception);
        } catch (TimeoutException exception) {
            throw new ServiceUnavailableException("The database query could not be completed.", exception);
        }
    }

    protected List<Map<String, Object>> listOwnerFiltered(
            String collection,
            String ownerId,
            Map<String, Object> filters,
            int max
    ) {
        try {
            Query query = db().collection(collection).whereEqualTo("ownerId", ownerId);
            for (Map.Entry<String, Object> filter : filters.entrySet()) {
                query = query.whereEqualTo(filter.getKey(), filter.getValue());
            }
            QuerySnapshot snapshot = query.limit(clamp(max)).get().get(25, TimeUnit.SECONDS);
            List<Map<String, Object>> result = new ArrayList<>();
            snapshot.getDocuments().forEach(document -> {
                Map<String, Object> data = Maps.document(document);
                if (data != null) {
                    result.add(data);
                }
            });
            return result;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("The database request was interrupted.", exception);
        } catch (ExecutionException exception) {
            if (isMissingIndex(exception)) {
                log.warn("Firestore index for {} filters is not available; using an unordered fallback.", collection);
                return listOwner(collection, ownerId, max);
            }
            throw new ServiceUnavailableException("The database query could not be completed.", exception);
        } catch (TimeoutException exception) {
            throw new ServiceUnavailableException("The database query could not be completed.", exception);
        }
    }

    protected List<Map<String, Object>> listOwnerRange(
            String collection,
            String ownerId,
            String field,
            Object startInclusive,
            Object endExclusive,
            int max
    ) {
        try {
            Query query = db().collection(collection)
                    .whereEqualTo("ownerId", ownerId)
                    .whereGreaterThanOrEqualTo(field, startInclusive)
                    .whereLessThan(field, endExclusive)
                    .limit(clamp(max));
            QuerySnapshot snapshot = query.get().get(25, TimeUnit.SECONDS);
            List<Map<String, Object>> result = new ArrayList<>();
            snapshot.getDocuments().forEach(document -> {
                Map<String, Object> data = Maps.document(document);
                if (data != null) {
                    result.add(data);
                }
            });
            return result;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("The database request was interrupted.", exception);
        } catch (ExecutionException exception) {
            if (isMissingIndex(exception)) {
                log.warn("Firestore index for {}.{} range is not available; using an unordered fallback.", collection, field);
                return listOwner(collection, ownerId, max);
            }
            throw new ServiceUnavailableException("The database query could not be completed.", exception);
        } catch (TimeoutException exception) {
            throw new ServiceUnavailableException("The database query could not be completed.", exception);
        }
    }

    static boolean isMissingIndex(Throwable throwable) {
        Throwable cause = throwable;
        while (cause != null) {
            if (cause instanceof FirestoreException firestoreException
                    && firestoreException.getStatus().getCode() == Status.Code.FAILED_PRECONDITION) {
                return true;
            }
            // The Firestore client wraps gRPC failures in a gax ApiException, so
            // checking only FirestoreException misses actual missing-index errors.
            if (cause instanceof com.google.api.gax.rpc.ApiException apiException
                    && apiException.getStatusCode().getCode()
                    == com.google.api.gax.rpc.StatusCode.Code.FAILED_PRECONDITION) {
                return true;
            }
            cause = cause.getCause();
        }
        return Status.fromThrowable(throwable).getCode() == Status.Code.FAILED_PRECONDITION;
    }

    protected String create(String collection, Map<String, Object> payload) {
        try {
            return db().collection(collection).add(payload).get(20, TimeUnit.SECONDS).getId();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("The database request was interrupted.", exception);
        } catch (ExecutionException | TimeoutException exception) {
            throw new ServiceUnavailableException("The record could not be saved.", exception);
        }
    }

    protected void update(String collection, String id, Map<String, Object> payload) {
        try {
            reference(collection, id).update(payload).get(20, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("The database request was interrupted.", exception);
        } catch (ExecutionException | TimeoutException exception) {
            throw new ServiceUnavailableException("The record could not be updated.", exception);
        }
    }

    protected <T> T transaction(Transaction.Function<T> function) {
        try {
            return db().runTransaction(function).get(30, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("The database transaction was interrupted.", exception);
        } catch (ExecutionException | TimeoutException exception) {
            Throwable cause = exception.getCause() == null ? exception : exception.getCause();
            if (cause instanceof com.geeta.enterprises.exception.ApiException apiException) {
                throw apiException;
            }
            throw new ServiceUnavailableException("The database transaction could not be completed. Please retry.", cause);
        }
    }

    protected int clamp(int max) {
        return Math.max(1, Math.min(max, 2000));
    }

    public <T> T inTransaction(Transaction.Function<T> function) {
        return transaction(function);
    }

    public DocumentReference docRef(String collection, String id) {
        return reference(collection, id);
    }

    public DocumentSnapshot docSnapshot(String collection, String id) {
        return get(collection, id);
    }

    public DocumentReference newDocRef(String collection) {
        return db().collection(collection).document();
    }
}
