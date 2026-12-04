package com.msm.core.objects.lock;

import com.msm.core.exceptions.GenericBaseException;
import com.msm.core.objects.exception.ObjectErrorCode;

import java.time.Duration;
import java.util.Map;

/**
 * The lock was held by another request or instance for the whole wait. Services answer it with HTTP 409, code
 * {@code lock.busy}.
 */
public class DistributedLockBusyException extends GenericBaseException {
    public static final String KEY_PARAM = "key";
    public static final String WAIT_MS_PARAM = "waitMs";
    private static final String MESSAGE = "Dữ liệu đang được một thao tác khác xử lý, vui lòng thử lại sau ít phút";

    public DistributedLockBusyException(String key, Duration wait) {
        super(ObjectErrorCode.LOCK_BUSY, MESSAGE, Map.<String, Object>of(KEY_PARAM, key, WAIT_MS_PARAM, wait.toMillis()));
    }
}
