package com.msm.core.objects.dataexchange.imports;

import org.junit.jupiter.api.Test;

import java.sql.SQLIntegrityConstraintViolationException;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** A row refused when written: the message a service gives for its own exception (a hook) comes first. */
class ImportDataProcessorMessageTest {

    private final ImportDataProcessor processor = new ImportDataProcessor(mock(ImportDataTransactionExecutor.class),
            new ImportErrorMessages(List.of(exception -> exception instanceof IllegalStateException
                    ? Optional.of("code đã tồn tại. Vui lòng nhập giá trị khác.") : Optional.empty())));

    @Test
    void aHookRefusalGetsTheServiceMessage() {
        assertThat(processor.resolveErrorMessage(new RuntimeException(new IllegalStateException("[ErrorDetail(code=0203400001, ...)]"))))
                .isEqualTo("code đã tồn tại. Vui lòng nhập giá trị khác.");
    }

    @Test
    void aDatabaseErrorIsResolvedAsBefore() {
        assertThat(processor.resolveErrorMessage(new RuntimeException(new SQLIntegrityConstraintViolationException("duplicate key value"))))
                .isEqualTo("The record already exists. Please check the unique/identity fields.");
    }
}
