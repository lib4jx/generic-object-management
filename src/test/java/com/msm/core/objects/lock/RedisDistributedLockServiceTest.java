package com.msm.core.objects.lock;

import com.msm.core.objects.exception.ObjectErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.integration.support.locks.DefaultLockRegistry;
import org.springframework.integration.support.locks.LockRegistry;

import java.time.Duration;
import java.util.ConcurrentModificationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.Lock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Wait, busy, release and the failures around the lock, on an in-memory registry or a mocked lock. */
class RedisDistributedLockServiceTest {

    private static final String KEY = "drp-line:42";
    private static final Duration SHORT_WAIT = Duration.ofMillis(100);
    private static final long HOLDER_TIMEOUT_SECONDS = 5;

    private final RedisDistributedLockService service = new RedisDistributedLockService(new DefaultLockRegistry());
    private final ExecutorService otherInstance = Executors.newSingleThreadExecutor();

    @AfterEach
    void tearDown() {
        otherInstance.shutdownNow();
        // a test that interrupts the thread must not leak the flag to the next one
        Thread.interrupted();
    }

    /** Holds {@link #KEY} on another thread until the returned latch is counted down. */
    private CountDownLatch holdKeyElsewhere() throws InterruptedException {
        CountDownLatch held = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        otherInstance.submit(() -> service.runLocked(KEY, Duration.ZERO, () -> {
            held.countDown();
            try {
                release.await(HOLDER_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));
        assertThat(held.await(HOLDER_TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
        return release;
    }

    private RedisDistributedLockService serviceWith(Lock lock) {
        LockRegistry registry = mock(LockRegistry.class);
        when(registry.obtain(any())).thenReturn(lock);
        return new RedisDistributedLockService(registry);
    }

    @Test
    void freeLockRunsTheActionAndIsReleased() {
        // Act
        String result = service.executeLocked(KEY, SHORT_WAIT, () -> "done");

        // Assert
        assertThat(result).isEqualTo("done");
        assertThat(service.tryRunLocked(KEY, () -> { })).isTrue();
    }

    @Test
    void lockHeldForTheWholeWaitIsBusy() throws InterruptedException {
        // Arrange
        CountDownLatch release = holdKeyElsewhere();
        AtomicBoolean ran = new AtomicBoolean();

        // Act / Assert
        assertThatThrownBy(() -> service.runLocked(KEY, SHORT_WAIT, () -> ran.set(true)))
                .isInstanceOfSatisfying(DistributedLockBusyException.class, e -> {
                    assertThat(e.getCode()).isEqualTo(ObjectErrorCode.LOCK_BUSY);
                    assertThat(e.getParams()).containsEntry(DistributedLockBusyException.KEY_PARAM, KEY)
                            .containsEntry(DistributedLockBusyException.WAIT_MS_PARAM, SHORT_WAIT.toMillis());
                });
        assertThat(ran).isFalse();
        release.countDown();
    }

    @Test
    void lockFreedWithinTheWaitIsTaken() throws InterruptedException {
        // Arrange
        CountDownLatch release = holdKeyElsewhere();
        release.countDown();

        // Act
        String result = service.executeLocked(KEY, Duration.ofSeconds(HOLDER_TIMEOUT_SECONDS), () -> "after");

        // Assert
        assertThat(result).isEqualTo("after");
    }

    @Test
    void tryRunLockedSkipsWhenHeld() throws InterruptedException {
        // Arrange
        CountDownLatch release = holdKeyElsewhere();
        AtomicBoolean ran = new AtomicBoolean();

        // Act
        boolean done = service.tryRunLocked(KEY, () -> ran.set(true));

        // Assert
        assertThat(done).isFalse();
        assertThat(ran).isFalse();
        release.countDown();
    }

    @Test
    void otherKeyIsNotBlocked() throws InterruptedException {
        // Arrange
        CountDownLatch release = holdKeyElsewhere();

        // Act
        boolean done = service.tryRunLocked("drp-line:43", () -> { });

        // Assert
        assertThat(done).isTrue();
        release.countDown();
    }

    @Test
    void failingActionIsRethrownAndTheLockReleased() {
        // Arrange
        IllegalStateException failure = new IllegalStateException("verdict refused");

        // Act / Assert
        assertThatThrownBy(() -> service.runLocked(KEY, SHORT_WAIT, () -> {
            throw failure;
        })).isSameAs(failure);
        assertThat(service.tryRunLocked(KEY, () -> { })).isTrue();
    }

    @Test
    void lockLostBeforeReleaseKeepsTheResult() throws InterruptedException {
        // Arrange
        Lock lock = mock(Lock.class);
        when(lock.tryLock(anyLong(), any())).thenReturn(true);
        doThrow(new ConcurrentModificationException("expired")).when(lock).unlock();

        // Act
        String result = serviceWith(lock).executeLocked(KEY, SHORT_WAIT, () -> "committed");

        // Assert
        assertThat(result).isEqualTo("committed");
        verify(lock).unlock();
    }

    @Test
    void redisFailureOnReleaseKeepsTheResult() throws InterruptedException {
        // Arrange
        Lock lock = mock(Lock.class);
        when(lock.tryLock(anyLong(), any())).thenReturn(true);
        doThrow(new RedisConnectionFailureException("down")).when(lock).unlock();

        // Act
        boolean done = serviceWith(lock).tryRunLocked(KEY, () -> { });

        // Assert
        assertThat(done).isTrue();
    }

    @Test
    void interruptedWhileWaitingIsBusyAndKeepsTheInterrupt() throws InterruptedException {
        // Arrange
        Lock lock = mock(Lock.class);
        when(lock.tryLock(anyLong(), any())).thenThrow(new InterruptedException());

        // Act / Assert
        assertThatThrownBy(() -> serviceWith(lock).executeLocked(KEY, SHORT_WAIT, () -> "never"))
                .isInstanceOf(DistributedLockBusyException.class);
        assertThat(Thread.currentThread().isInterrupted()).isTrue();
    }

    @Test
    void blankKeyOrNegativeWaitIsRefused() {
        // Act / Assert
        assertThatThrownBy(() -> service.executeLocked(" ", SHORT_WAIT, () -> "x"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.executeLocked(KEY, Duration.ofMillis(-1), () -> "x"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.executeLocked(KEY, null, () -> "x"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
