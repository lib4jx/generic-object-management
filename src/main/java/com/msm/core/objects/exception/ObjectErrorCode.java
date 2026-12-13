package com.msm.core.objects.exception;


import com.msm.core.exceptions.common.ErrorCode;

public enum ObjectErrorCode implements ErrorCode {
    OBJECT_NOT_FOUND("OBJECT_NOT_FOUND"),
    INTERNAL_OBJECT_CLIENT("INTERNAL_OBJECT_CLIENT"),
    INTEGRATION_REQUEST_ERROR("INTEGRATION_REQUEST_ERROR"),
    AUTH_ERROR("AUTH_ERROR"),
    RATE_LIMIT("RATE_LIMIT"),
    PAYLOAD_INVALID("PAYLOAD_INVALID"),
    /** The record has an integration task PROCESSING: no write until it ends (HTTP 409). */
    INTEGRATION_TASK_IN_PROGRESS("integration.task.in_progress"),
    /** The task is not in the status the action needs ({@code resolve} needs UNCONFIRMED). */
    INTEGRATION_TASK_INVALID_STATUS("integration.task.invalid_status"),
    /** The action waited {@code async.inline-wait-ms} without a result; the task goes on in the background (HTTP 409). */
    INTEGRATION_TASK_PROCESSING("integration.task.processing"),
    /** The request spent {@code async.request-budget-ms} before the call: nothing sent, no task (since 2.7.8). */
    INTEGRATION_TASK_REQUEST_BUDGET_EXCEEDED("integration.task.request_budget_exceeded"),
    /** {@code DistributedLockService}: the lock stayed held by another request for the whole wait (HTTP 409). */
    LOCK_BUSY("lock.busy"),
    /** Import: the code of a reference column is not found, so the row keeps the code of the file (since 2.8.2). */
    REFERENCE_NOT_FOUND("REFERENCE_NOT_FOUND");

    private final String code;

    ObjectErrorCode(String code) {
        this.code = code;
    }

    public String getCode() {
        return this.code;
    }
}
