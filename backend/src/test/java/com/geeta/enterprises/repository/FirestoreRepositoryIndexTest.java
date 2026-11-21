package com.geeta.enterprises.repository;

import com.google.api.gax.rpc.FailedPreconditionException;
import com.google.api.gax.rpc.StatusCode;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.junit.jupiter.api.Test;

import java.util.concurrent.ExecutionException;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FirestoreRepositoryIndexTest {

    @Test
    void detectsMissingIndexWhenGaxFailureIsWrappedByExecutionException() {
        StatusCode statusCode = new StatusCode() {
            @Override
            public Code getCode() {
                return Code.FAILED_PRECONDITION;
            }

            @Override
            public Object getTransportCode() {
                return Status.Code.FAILED_PRECONDITION;
            }
        };
        ExecutionException exception = new ExecutionException(
                new FailedPreconditionException("The query requires an index.", null, statusCode, false)
        );

        assertTrue(FirestoreRepository.isMissingIndex(exception));
    }

    @Test
    void detectsMissingIndexWhenGrpcFailureIsWrappedByExecutionException() {
        ExecutionException exception = new ExecutionException(
                new StatusRuntimeException(
                        Status.FAILED_PRECONDITION.withDescription(
                                "The query requires an index. You can create it here: https://example.invalid/index"
                        )
                )
        );

        assertTrue(FirestoreRepository.isMissingIndex(exception));
    }

    @Test
    void ignoresOtherExecutionFailures() {
        ExecutionException exception = new ExecutionException(
                new StatusRuntimeException(Status.INVALID_ARGUMENT.withDescription("Invalid query"))
        );

        assertFalse(FirestoreRepository.isMissingIndex(exception));
    }
}
