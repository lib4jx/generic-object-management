package com.msm.core.objects.dataexchange.imports;

import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/** Messages for the user of import errors: a refused row as written, else what a service reads from its exception. */
class ImportErrorMessagesTest {

    private final ImportErrorMessages messages = new ImportErrorMessages(List.of(
            exception -> exception instanceof IllegalStateException ? Optional.of("Khiếu nại đã đóng.") : Optional.empty(),
            exception -> exception instanceof UnsupportedOperationException ? Optional.of(" ") : Optional.empty()));

    @Test
    void aRefusedRowKeepsItsMessage() {
        assertThat(messages.of(new ImportRowException("Trạng thái [CLOSED] không hợp lệ: chỉ nhận NEW.")))
                .contains("Trạng thái [CLOSED] không hợp lệ: chỉ nhận NEW.");
    }

    @Test
    void aServiceExceptionInTheCausesGetsTheMessageItsResolverReads() {
        assertThat(messages.of(new RuntimeException("wrapper", new IllegalStateException("[ErrorDetail(...)]"))))
                .contains("Khiếu nại đã đóng.");
    }

    @Test
    void aBlankMessageOfAResolverIsIgnored() {
        assertThat(messages.of(new UnsupportedOperationException("x"))).isEmpty();
    }

    @Test
    void anExceptionNoResolverReadsIsLeftToTheLib() {
        assertThat(messages.of(new SQLException("duplicate key"))).isEmpty();
    }
}
