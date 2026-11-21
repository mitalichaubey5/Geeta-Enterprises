package com.geeta.enterprises.util;

import com.geeta.enterprises.exception.ServiceUnavailableException;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Transaction;

import java.util.concurrent.TimeUnit;

public final class Transactions {

    private Transactions() {
    }

    /**
     * The Admin SDK exposes transaction reads as ApiFuture values. Blocking here
     * is intentional: the surrounding transaction function is already async.
     */
    public static DocumentSnapshot get(Transaction transaction, DocumentReference reference) {
        try {
            return transaction.get(reference).get(20, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("The database transaction was interrupted.", exception);
        } catch (Exception exception) {
            throw new ServiceUnavailableException("A transaction read could not be completed.", exception);
        }
    }
}
