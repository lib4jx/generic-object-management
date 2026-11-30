package com.msm.core.objects.dataexchange.exports;

import com.msm.core.action.context.ActionContext;
import com.msm.core.objects.dataexchange.exports.excel.ExportExcelService;
import com.msm.core.objects.dataexchange.exports.model.ExportStatus;
import com.msm.core.objects.dataexchange.imports.s3.S3FileUtils;
import com.msm.core.objects.entity.metadata.ExportJobMeta;
import com.msm.core.objects.repository.ObjectQueryRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The export is handed to its executor only once the job row is committed (NOJIRA-20261130). */
class ExportJobServiceTest {

    private static final String OBJECT_NAME = "v2deliveryscheduleproduct";
    private static final String ROOT_FOLDER = "bhc";

    private final ObjectQueryRepository repository = mock(ObjectQueryRepository.class);
    private final ExportExcelService exportExcelService = mock(ExportExcelService.class);
    private final S3FileUtils s3FileUtils = mock(S3FileUtils.class);
    private final ExportJobService service = new ExportJobService(repository, exportExcelService, s3FileUtils);

    @BeforeEach
    void setUp() {
        when(repository.save(eq(ExportJobMeta.OBJECT_NAME), any())).thenAnswer(call -> call.getArgument(1));
        when(s3FileUtils.getOrDefaultRootFolder()).thenReturn(ROOT_FOLDER);
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void exportOutsideTransactionIsSubmittedAtOnce() {
        // Arrange: no transaction on the calling thread

        // Act
        service.exportJob(createRequest());

        // Assert
        verify(exportExcelService, times(1)).exportExcelData(eq(ROOT_FOLDER), anyMap());
    }

    @Test
    void exportInsideTransactionIsSubmittedOnlyAfterCommit() {
        // Arrange
        TransactionSynchronizationManager.initSynchronization();

        // Act
        service.exportJob(createRequest());

        // Assert: nothing before the commit, exactly once after it
        verify(exportExcelService, never()).exportExcelData(anyString(), anyMap());
        commit();
        verify(exportExcelService, times(1)).exportExcelData(eq(ROOT_FOLDER), anyMap());
    }

    @Test
    void exportOfRolledBackTransactionIsNeverSubmitted() {
        // Arrange
        TransactionSynchronizationManager.initSynchronization();

        // Act
        service.exportJob(createRequest());
        rollback();

        // Assert
        verify(exportExcelService, never()).exportExcelData(anyString(), anyMap());
    }

    @Test
    void createReturnsSavedJobPendingExportAndExportGetsItsOwnCopy() {
        // Arrange
        TransactionSynchronizationManager.initSynchronization();

        // Act
        Map<String, Object> response = service.exportJob(createRequest());
        commit();

        // Assert
        assertThat(response.get(ExportJobMeta.STATUS.getFieldName())).isEqualTo(ExportStatus.PENDING_EXPORT.name());
        assertThat(response.get(ExportJobMeta.OBJECT_NAME_FIELD.getFieldName())).isEqualTo(OBJECT_NAME);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> exported = ArgumentCaptor.forClass(Map.class);
        verify(exportExcelService).exportExcelData(eq(ROOT_FOLDER), exported.capture());
        assertThat(exported.getValue()).isEqualTo(response).isNotSameAs(response);
    }

    private ActionContext<Map<String, Object>> createRequest() {
        Map<String, Object> payload = Map.of(
                ExportJobMeta.OBJECT_NAME_FIELD.getFieldName(), OBJECT_NAME,
                ExportJobMeta.FILTER_CRITERIA.getFieldName(), Map.of("pageRequest", Map.of("page", 1, "size", 50)));
        return ActionContext.<Map<String, Object>>builder()
                .resource(ExportJobMeta.OBJECT_NAME)
                .payload(payload)
                .build();
    }

    private void commit() {
        List<TransactionSynchronization> synchronizations = TransactionSynchronizationManager.getSynchronizations();
        TransactionSynchronizationManager.clearSynchronization();
        synchronizations.forEach(TransactionSynchronization::afterCommit);
    }

    private void rollback() {
        List<TransactionSynchronization> synchronizations = TransactionSynchronizationManager.getSynchronizations();
        TransactionSynchronizationManager.clearSynchronization();
        synchronizations.forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
    }
}
