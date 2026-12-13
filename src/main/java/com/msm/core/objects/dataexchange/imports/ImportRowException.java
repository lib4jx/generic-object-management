package com.msm.core.objects.dataexchange.imports;

/**
 * Thrown by an import handler of one row or cell (row mapping, cell mapping) to refuse that row: the row goes to the
 * error file with this message as written, counts as an error row of the job and is not staged (since 2.8.2).
 */
public class ImportRowException extends RuntimeException {

    public ImportRowException(String message) {
        super(message);
    }
}
