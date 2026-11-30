package com.msm.core.objects.dataexchange.exports.excel;

import com.msm.core.action.executor.ActionExecutor;
import com.msm.core.filter.domain.PageResponse;
import com.msm.core.metadata.typesafe.DataRecord;
import com.msm.core.objects.config.ObjectExportRegistry;
import com.msm.core.objects.dataexchange.exports.ExportConfigService;
import com.msm.core.objects.dataexchange.exports.ExportJobTransactionService;
import com.msm.core.objects.dataexchange.exports.model.ColumnHeaderPath;
import com.msm.core.objects.dataexchange.exports.model.ExportStatus;
import com.msm.core.objects.dataexchange.imports.s3.S3FileUtils;
import com.msm.core.objects.entity.metadata.ExportJobMeta;
import com.msm.core.objects.repository.ObjectQueryRepository;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.AbortMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CompleteMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CompleteMultipartUploadResponse;
import software.amazon.awssdk.services.s3.model.CreateMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CreateMultipartUploadResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.UploadPartRequest;
import software.amazon.awssdk.services.s3.model.UploadPartResponse;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Every failure of an export ends its job FAILED; the upload is aborted only once created (NOJIRA-20261130). */
class ExportExcelServiceTest {

    private static final String OBJECT_NAME = "v2deliveryscheduleproduct";
    private static final String BUCKET = "bucket";
    private static final String TEMPLATE = "bhc/template/KHGH_Template.xlsx";
    private static final String S3_KEY = "bhc/export/v2deliveryscheduleproduct/file.xlsx";
    private static final String UPLOAD_ID = "upload-1";

    private final ExportExcelTemplateService templateService = mock(ExportExcelTemplateService.class);
    private final ObjectQueryRepository repository = mock(ObjectQueryRepository.class);
    private final S3Client s3Client = mock(S3Client.class);
    private final S3FileUtils s3FileUtils = mock(S3FileUtils.class);
    private final ActionExecutor actionExecutor = mock(ActionExecutor.class);
    private final ExportJobTransactionService jobTransactions = mock(ExportJobTransactionService.class);
    private final ExportConfigService configService = mock(ExportConfigService.class);
    private final ExportExcelService service = new ExportExcelService(templateService, repository, s3Client, s3FileUtils,
            actionExecutor, jobTransactions, configService);

    private final UUID exportId = UUID.randomUUID();
    private byte[] templateBytes;

    @BeforeEach
    void setUp() throws IOException {
        templateBytes = emptyTemplate();
        when(configService.getExportTemplate(OBJECT_NAME)).thenReturn(TEMPLATE);
        when(configService.getProcessingConfig(OBJECT_NAME)).thenReturn(new ObjectExportRegistry.ProcessingConfig());
        when(s3FileUtils.getBucketName()).thenReturn(BUCKET);
        when(s3FileUtils.generateFileName(any(), anyString())).thenReturn("file.xlsx");
        when(s3FileUtils.getS3Key(anyString(), anyString(), anyString())).thenReturn(S3_KEY);
        when(templateService.getTemplateBytes(BUCKET, TEMPLATE)).thenReturn(templateBytes);
        when(templateService.extractColumnHeaderMap(templateBytes, exportId, OBJECT_NAME))
                .thenReturn(Map.of(0, new ColumnHeaderPath(false, null, "code")));
        when(s3Client.createMultipartUpload(any(CreateMultipartUploadRequest.class)))
                .thenReturn(CreateMultipartUploadResponse.builder().uploadId(UPLOAD_ID).build());
        when(s3Client.uploadPart(any(UploadPartRequest.class), any(RequestBody.class)))
                .thenReturn(UploadPartResponse.builder().eTag("part-etag").build());
        when(s3Client.completeMultipartUpload(any(CompleteMultipartUploadRequest.class)))
                .thenReturn(CompleteMultipartUploadResponse.builder().eTag("file-etag").build());
        when(repository.filter(any())).thenReturn(PageResponse.of(List.of()));
    }

    @Test
    void markExportingFailureMarksJobFailedWithoutUpload() {
        // Arrange: the job row is not visible to the export thread
        RuntimeException notFound = new IllegalStateException("Object[exportjob] not found");
        doThrow(notFound).when(jobTransactions).markExporting(any());

        // Act + Assert
        assertThatThrownBy(() -> service.exportExcelData("bhc", job())).isSameAs(notFound);
        assertFailedWith(notFound.getMessage());
        verify(s3Client, never()).createMultipartUpload(any(CreateMultipartUploadRequest.class));
        verify(s3Client, never()).abortMultipartUpload(any(AbortMultipartUploadRequest.class));
    }

    @Test
    void missingTemplateMarksJobFailedWithoutUpload() {
        // Arrange
        NoSuchKeyException noSuchKey = NoSuchKeyException.builder().message("The specified key does not exist.").build();
        when(templateService.getTemplateBytes(BUCKET, TEMPLATE)).thenThrow(noSuchKey);

        // Act + Assert
        assertThatThrownBy(() -> service.exportExcelData("bhc", job())).isSameAs(noSuchKey);
        assertFailedWith(noSuchKey.getMessage());
        verify(s3Client, never()).createMultipartUpload(any(CreateMultipartUploadRequest.class));
        verify(s3Client, never()).abortMultipartUpload(any(AbortMultipartUploadRequest.class));
    }

    @Test
    void headerDetectionFailureMarksJobFailed() {
        // Arrange
        RuntimeException noHeader = new IllegalArgumentException("no column of the template maps an attribute");
        when(templateService.extractColumnHeaderMap(templateBytes, exportId, OBJECT_NAME)).thenThrow(noHeader);

        // Act + Assert
        assertThatThrownBy(() -> service.exportExcelData("bhc", job())).isSameAs(noHeader);
        assertFailedWith(noHeader.getMessage());
        verify(s3Client, never()).abortMultipartUpload(any(AbortMultipartUploadRequest.class));
    }

    @Test
    void createMultipartUploadFailureMarksJobFailedWithoutAbort() {
        // Arrange
        SdkClientException s3Down = SdkClientException.create("Unable to execute HTTP request");
        when(s3Client.createMultipartUpload(any(CreateMultipartUploadRequest.class))).thenThrow(s3Down);

        // Act + Assert
        assertThatThrownBy(() -> service.exportExcelData("bhc", job())).isSameAs(s3Down);
        assertFailedWith(s3Down.getMessage());
        verify(s3Client, never()).abortMultipartUpload(any(AbortMultipartUploadRequest.class));
    }

    @Test
    void failureAfterUploadCreatedAbortsItAndMarksJobFailed() {
        // Arrange
        RuntimeException filterFailed = new IllegalStateException("filter failed");
        when(repository.filter(any())).thenThrow(filterFailed);

        // Act + Assert
        assertThatThrownBy(() -> service.exportExcelData("bhc", job())).isSameAs(filterFailed);
        assertFailedWith(filterFailed.getMessage());
        ArgumentCaptor<AbortMultipartUploadRequest> abort = ArgumentCaptor.forClass(AbortMultipartUploadRequest.class);
        verify(s3Client).abortMultipartUpload(abort.capture());
        assertThat(abort.getValue().uploadId()).isEqualTo(UPLOAD_ID);
        assertThat(abort.getValue().key()).isEqualTo(S3_KEY);
    }

    @Test
    void abortFailureStillMarksJobFailed() {
        // Arrange
        RuntimeException filterFailed = new IllegalStateException("filter failed");
        SdkClientException abortFailed = SdkClientException.create("abort failed");
        when(repository.filter(any())).thenThrow(filterFailed);
        when(s3Client.abortMultipartUpload(any(AbortMultipartUploadRequest.class))).thenThrow(abortFailed);

        // Act + Assert
        assertThatThrownBy(() -> service.exportExcelData("bhc", job()))
                .isSameAs(filterFailed)
                .hasSuppressedException(abortFailed);
        assertFailedWith(filterFailed.getMessage());
    }

    @Test
    void markFailedFailureKeepsTheOriginalError() {
        // Arrange
        RuntimeException filterFailed = new IllegalStateException("filter failed");
        RuntimeException dbDown = new IllegalStateException("database down");
        when(repository.filter(any())).thenThrow(filterFailed);
        doThrow(dbDown).when(jobTransactions).markFailed(any());

        // Act + Assert
        assertThatThrownBy(() -> service.exportExcelData("bhc", job()))
                .isSameAs(filterFailed)
                .hasSuppressedException(dbDown);
    }

    @Test
    void exportWithoutRowsMarksJobCompleted() {
        // Arrange: the filter returns an empty first page

        // Act
        service.exportExcelData("bhc", job());

        // Assert
        ArgumentCaptor<DataRecord> completed = ArgumentCaptor.forClass(DataRecord.class);
        verify(jobTransactions).markCompleted(completed.capture());
        assertThat(completed.getValue().get(ExportJobMeta.STATUS)).isEqualTo(ExportStatus.COMPLETED.name());
        assertThat(completed.getValue().get(ExportJobMeta.TOTAL_ROWS)).isZero();
        verify(jobTransactions, never()).markFailed(any());
        verify(s3Client, never()).abortMultipartUpload(any(AbortMultipartUploadRequest.class));
    }

    private Map<String, Object> job() {
        Map<String, Object> job = new HashMap<>();
        job.put(ExportJobMeta.ID.getFieldName(), exportId);
        job.put(ExportJobMeta.OBJECT_NAME_FIELD.getFieldName(), OBJECT_NAME);
        job.put(ExportJobMeta.STATUS.getFieldName(), ExportStatus.PENDING_EXPORT.name());
        job.put(ExportJobMeta.FILTER_CRITERIA.getFieldName(), Map.of("pageRequest", Map.of("page", 1, "size", 50)));
        return job;
    }

    private void assertFailedWith(String message) {
        ArgumentCaptor<DataRecord> failed = ArgumentCaptor.forClass(DataRecord.class);
        verify(jobTransactions).markFailed(failed.capture());
        assertThat(failed.getValue().get(ExportJobMeta.STATUS)).isEqualTo(ExportStatus.FAILED.name());
        assertThat(failed.getValue().get(ExportJobMeta.ERROR_MESSAGE)).isEqualTo(message);
        assertThat(failed.getValue().get(ExportJobMeta.COMPLETED_AT)).isNotNull();
        verify(jobTransactions, never()).markCompleted(any());
    }

    private static byte[] emptyTemplate() throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            workbook.createSheet("Data").createRow(0).createCell(0).setCellValue("code");
            workbook.write(out);
            return out.toByteArray();
        }
    }
}
