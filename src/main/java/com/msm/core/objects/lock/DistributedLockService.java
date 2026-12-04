package com.msm.core.objects.lock;

import java.time.Duration;
import java.util.function.Supplier;

/**
 * Lock shared by every instance of the service (Redis), for work that must not run twice at once: two clicks on the
 * same record, a job on several pods. Take it outside {@code @Transactional}, so the lock still holds while the
 * transaction commits. The lock is renewed while the action runs; a pod that dies frees it after
 * {@code objects.lock.expire-after-ms}.
 *
 * <p>Only when the service has {@code org.springframework.integration:spring-integration-redis} on its classpath.
 */
public interface DistributedLockService {

    /**
     * Runs {@code action} holding the lock {@code key}, waiting at most {@code wait} for it.
     *
     * @throws DistributedLockBusyException the lock was not free within {@code wait} (HTTP 409, {@code lock.busy})
     */
    <T> T executeLocked(String key, Duration wait, Supplier<T> action);

    /** As {@link #executeLocked(String, Duration, Supplier)}, for an action without a result. */
    void runLocked(String key, Duration wait, Runnable action);

    /** Runs {@code action} only if the lock {@code key} is free now: false when another holds it (a job skips this round). */
    boolean tryRunLocked(String key, Runnable action);
}
