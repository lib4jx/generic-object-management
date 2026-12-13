package com.msm.core.objects.dataexchange.imports;

import lombok.Getter;

/** A cell mapping of the field failed; the cause is the handler's exception (since 2.8.2). */
@Getter
public class ImportCellMappingException extends RuntimeException {

    private final String fieldName;

    public ImportCellMappingException(String fieldName, Throwable cause) {
        super(cause.getMessage(), cause);
        this.fieldName = fieldName;
    }
}
