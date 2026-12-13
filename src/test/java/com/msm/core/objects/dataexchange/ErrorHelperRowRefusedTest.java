package com.msm.core.objects.dataexchange;

import com.msm.core.objects.dataexchange.imports.ImportCellMappingException;
import com.msm.core.objects.dataexchange.imports.ImportRowException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The message of a row refused by an import handler reaches the error file as written. */
class ErrorHelperRowRefusedTest {

    @Test
    void theMessageOfARefusedRowIsKeptAsWritten() {
        // "invalid" / "required" would otherwise be replaced by a generic text
        ImportCellMappingException error = new ImportCellMappingException("status",
                new ImportRowException("Status invalid: only NEW is required."));

        assertThat(ErrorHelper.resolveErrorMessage(error)).isEqualTo("Status invalid: only NEW is required.");
    }

    @Test
    void otherErrorsAreResolvedAsBefore() {
        assertThat(ErrorHelper.resolveErrorMessage(new IllegalStateException("x")))
                .isEqualTo("The data could not be processed because it is in an invalid state.");
    }
}
