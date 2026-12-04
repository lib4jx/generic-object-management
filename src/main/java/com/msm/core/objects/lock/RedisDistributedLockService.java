package com.msm.core.objects.lock;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.integration.redis.util.RedisLockRegistry;
import org.springframework.integration.support.locks.LockRegistry;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.util.Assert;

import java.time.Duration;
import java.util.ConcurrentModificationException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Lock;
import java.util.function.Supplier;

/**
 * {@link DistributedLockService} on Spring Integration's {@link RedisLockRegistry} (spin lock, renewed every third of
 * {@code expire-after-ms} while held). The renewal scheduler is private, never a bean: a {@code TaskScheduler} bean
 * would replace Boot's default {@code taskScheduler} and move the service's {@code @Scheduled} jobs onto it.
 */
@Slf4j
public class RedisDistributedLockService implements DistributedLockService, DisposableBean {

    private static final String RENEWAL_THREAD_PREFIX = "msm-lock-renewal-";

    private final LockRegistry registry;
    private final ThreadPoolTaskScheduler renewalScheduler;

    public RedisDistributedLockService(RedisConnectionFactory connectionFactory, String registryKey, long expireAfterMs) {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setThreadNamePrefix(RENEWAL_THREAD_PREFIX);
        scheduler.setDaemon(true);
        scheduler.initialize();
        RedisLockRegistry redisRegistry = new RedisLockRegistry(connectionFactory, registryKey, expireAfterMs);
        redisRegistry.setRedisLockType(RedisLockRegistry.RedisLockType.SPIN_LOCK);
        redisRegistry.setRenewalTaskScheduler(scheduler);
        this.registry = redisRegistry;
        this.renewalScheduler = scheduler;
    }

    /** On another {@link LockRegistry}, without renewal (tests). */
    RedisDistributedLockService(LockRegistry registry) {
        this.registry = registry;
        this.renewalScheduler = null;
    }

    @Override
    public <T> T executeLocked(String key, Duration wait, Supplier<T> action) {
        Lock lock = obtain(key);
        if (!acquire(lock, requireWait(wait))) {
            throw new DistributedLockBusyException(key, wait);
        }
        try {
            return action.get();
        } finally {
            release(lock, key);
        }
    }

    @Override
    public void runLocked(String key, Duration wait, Runnable action) {
        executeLocked(key, wait, () -> {
            action.run();
            return null;
        });
    }

    @Override
    public boolean tryRunLocked(String key, Runnable action) {
        Lock lock = obtain(key);
        if (!acquire(lock, Duration.ZERO)) {
            return false;
        }
        try {
            action.run();
            return true;
        } finally {
            release(lock, key);
        }
    }

    private Lock obtain(String key) {
        Assert.hasText(key, "lock key must not be blank");
        return registry.obtain(key);
    }

    private Duration requireWait(Duration wait) {
        Assert.isTrue(wait != null && !wait.isNegative(), "lock wait must be zero or positive");
        return wait;
    }

    /** Interrupted while waiting: the interrupt is kept and the lock counts as not acquired. */
    private boolean acquire(Lock lock, Duration wait) {
        try {
            return lock.tryLock(wait.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /**
     * The action has finished (its data may be committed): a failed release is logged, never turned into an error
     * that would hide the result.
     */
    private void release(Lock lock, String key) {
        try {
            lock.unlock();
        } catch (ConcurrentModificationException e) {
            log.error("[DISTRIBUTED-LOCK] Lock {} expired or was removed before the action ended: another instance may "
                    + "have run the same work at the same time", key, e);
        } catch (DataAccessException e) {
            log.error("[DISTRIBUTED-LOCK] Could not release lock {}; Redis frees it after expire-after-ms", key, e);
        }
    }

    @Override
    public void destroy() throws Exception {
        if (registry instanceof DisposableBean disposable) {
            disposable.destroy();
        }
        if (renewalScheduler != null) {
            renewalScheduler.shutdown();
        }
    }
}
