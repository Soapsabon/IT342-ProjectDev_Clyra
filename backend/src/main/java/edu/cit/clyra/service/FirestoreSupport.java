package edu.cit.clyra.service;

import com.google.api.core.ApiFuture;
import edu.cit.clyra.exception.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * One place that waits for Firestore. Every call has a timeout, so a slow or unreachable
 * database produces a clear 503 instead of hanging the request thread forever.
 */
final class FirestoreSupport {

    private static final Logger log = LoggerFactory.getLogger(FirestoreSupport.class);
    static final long TIMEOUT_SECONDS = 8;

    private FirestoreSupport() {
    }

    static <T> T await(ApiFuture<T> future) {
        try {
            return future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "The database request was interrupted.", ex);
        } catch (TimeoutException ex) {
            future.cancel(true);
            log.error("Firestore did not answer within {} seconds", TIMEOUT_SECONDS);
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "The database is taking too long to respond. Please try again.", ex);
        } catch (ExecutionException ex) {
            for (Throwable t = ex; t != null; t = t.getCause()) {
                if (t instanceof ApiException api) {
                    throw api; // a business rule rejected the request inside a transaction
                }
            }
            log.error("Firestore error: {}", ex.getCause() == null ? ex.getMessage() : ex.getCause().getMessage());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "The database is temporarily unavailable. Please try again.", ex);
        }
    }
}