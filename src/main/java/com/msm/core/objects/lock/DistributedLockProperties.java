package com.msm.core.objects.lock;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * <pre>
 * objects:
 *   lock:
 *     registry-key: order-service   # prefix of the Redis keys; default spring.application.name
 *     expire-after-ms: 30000        # the key lives this long without renewal (pod died)
 * </pre>
 */
@Data
@ConfigurationProperties(prefix = "objects.lock")
public class DistributedLockProperties {

    public static final long DEFAULT_EXPIRE_AFTER_MS = 30_000;

    /** Prefix of the Redis keys ({@code <registry-key>:<key>}), one per service: two services never share a lock. */
    private String registryKey;

    /** Lifetime of the Redis key; renewed every third of it while the lock is held. */
    private long expireAfterMs = DEFAULT_EXPIRE_AFTER_MS;
}
