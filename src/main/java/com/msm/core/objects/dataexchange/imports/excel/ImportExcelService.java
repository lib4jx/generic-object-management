package com.msm.core.objects.dataexchange.imports.excel;

import com.msm.core.action.annotations.action.Handler;
import com.msm.core.action.context.ActionContext;
import com.msm.core.action.executor.ActionExecutor;
import com.msm.core.commons.Utils;
import com.msm.core.dynamicquery.ObjectMetadataFactory;
import com.msm.core.filter.domain.pageable.Sort;
import com.msm.core.filter.domain.pageable.SortDirection;
import com.msm.core.metadata.ObjectMetadata;
import com.msm.core.metadata.typesafe.DataRecord;
import com.msm.core.objects.ObjectActionNamed;
import com.msm.core.objects.config.ObjectImportRegistry;
import com.msm.core.objects.dataexchange.DataHelper;
import com.msm.core.objects.dataexchange.ErrorHelper;
import com.msm.core.objects.dataexchange.imports.ErrorType;
import com.msm.core.objects.dataexchange.imports.ImportCellMappingException;
import com.msm.core.objects.dataexchange.imports.ImportErrorMessages;
import com.msm.core.objects.dataexchange.imports.ImportConfigService;
import com.msm.core.objects.dataexchange.imports.ImportParentRows;
import com.msm.core.objects.dataexchange.imports.ImportErrorService;
import com.msm.core.objects.dataexchange.imports.ImportJobService;
import com.msm.core.objects.dataexchange.imports.ReferenceProcessService;
import com.msm.core.objects.dataexchange.imports.metadata.AttachmentInfoMeta;
import com.msm.core.objects.dataexchange.imports.metadata.S3FileInfoMeta;
import com.msm.core.objects.dataexchange.imports.model.BatchInsertDataResult;
import com.msm.core.objects.dataexchange.imports.model.DownloadFileContext;
import com.msm.core.objects.dataexchange.imports.model.ImportContext;
import com.msm.core.objects.dataexchange.imports.model.ImportRow;
import com.msm.core.objects.dataexchange.imports.model.ImportStatus;
import com.msm.core.objects.dataexchange.imports.model.ImportValidation;
import com.msm.core.objects.dataexchange.imports.model.ObjectImportContext;
import com.msm.core.objects.dataexchange.imports.model.RawRow;
import com.msm.core.objects.dataexchange.imports.model.ReadActionContext;
import com.msm.core.objects.dataexchange.imports.s3.ExcelOriginalMultipartAsyncService;
import com.msm.core.objects.dataexchange.imports.s3.S3FileUtils;
import com.msm.core.objects.entity.metadata.ImportErrorMeta;
import com.msm.core.objects.entity.metadata.ImportJobMeta;
import com.msm.core.objects.entity.metadata.ImportStagingMeta;
import com.msm.core.objects.repository.ObjectQueryRepository;
import lombok.Lombok;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Row;
import org.jooq.impl.DSL;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * <pre>Import validate flow</pre>
 *<pre>
 * Import
 *    |
 * Import validate handler
 *    |
 * Read handler(CSV, EXCEL, ...)
 *    |
 * Detect header handler(by object)
 *    |
 * Row mapping handler(by object)
 *    |
 * Cell mapping handler(by object.fieldName)
 *    |
 * Reference resolve handler(object, List of row data)
 *    |
 * Batch validate handler(insert db (object, List row))
 *    |
 *  Result
 *</pre>
 * <pre>Import flow</pre>
 *<pre>
 * Import
 *    |
 * Import batch read from import stating(by config)
 *    |
 * Check import mode duplicate(upsert, lookup)
 *    |
 * Execute batch insert(by object)
 *    |
 * Tracking record inserted
 *    |
 *  Result
 *</pre>
 */
@Slf4j
@RequiredArgsConstructor
public class ImportExcelService {

    private static final String IMPORT_JOB_ID_NAME = "importJobId";
    private final ObjectQueryRepository internalObjectQueryRepository;
    private final ActionExecutor actionExecutor;
    private final ReferenceProcessService referenceProcessService;
    private final ExcelOriginalMultipartAsyncService excelOriginalMultipartAsyncService;
    private final S3FileUtils s3FileUtils;
    private final ImportConfigService importConfigService;
    private final ImportDataExecutor importDataExecutor;
    private final ImportJobService importJobService;
    private final ImportErrorService importErrorService;
    private final ImportErrorMessages importErrorMessages;
    private final Map<UUID, Map<Integer, String>> ATTRIBUTE_HEADER_CACHE = new ConcurrentHashMap<>();
    private final ImportParentRows importParentRows = new ImportParentRows();


    @Handler(action = ObjectActionNamed.Excel.IMPORT_DATA)
    public Map<String, Object> importData(ActionContext<ObjectImportContext> actionContext) {
        ObjectImportContext objectImportContext = actionContext.getPayload();
        try {
            importJobService.makeJobImporting(objectImportContext.jobId());
            long lastRowNumber = 0;

            int batchSize = importConfigService.getProcessingConfig(objectImportContext.importObjectName()).getBatchSize();

            while (true) {

                List<Map<String, Object>> rows = internalObjectQueryRepository.findByCondition(
                        ImportStagingMeta.OBJECT_NAME,
                        ImportStagingMeta.IMPORT_ID.getField().eq(objectImportContext.jobId())
                                .and(ImportStagingMeta.ROW_NUMBER.getField().gt(
                                        lastRowNumber
                                )),
                        batchSize,
                        List.of(Sort.of(ImportStagingMeta.ROW_NUMBER.getFieldName(), SortDirection.ASC)),
                        List.of(
                                ImportStagingMeta.ROW_NUMBER.getFieldName(),
                                ImportStagingMeta.IDENTITY_KEY.getFieldName(),
                                ImportStagingMeta.IDENTITY_LEVEL.getFieldName(),
                                ImportStagingMeta.DATA.getFieldName()
                        )
                );

                if (rows.isEmpty()) {
                    break;
                }

                BatchInsertDataResult result = importDataExecutor.batchInsertDataAction(
                        objectImportContext.jobId(),
                        objectImportContext.importObjectName(),
                        rows
                );

                internalObjectQueryRepository.updateWithExpressions(
                        ImportJobMeta.OBJECT_NAME,
                        ImportJobMeta.ID.getField().eq(importJobService.jobIdOf(objectImportContext.jobId())),
                        Map.of(
                                ImportJobMeta.SUCCESS_ROWS.getFieldName(),
                                ImportJobMeta.SUCCESS_ROWS.getField().add(result.successCount()),
                                ImportJobMeta.ERROR_ROWS.getFieldName(),
                                ImportJobMeta.ERROR_ROWS.getField().add(result.failedCount())
                        )
                );


                lastRowNumber = DataRecord.of(rows.getLast()).get(ImportStagingMeta.ROW_NUMBER);
            }

            return finishImport(objectImportContext.jobId());
        } catch (Exception e) {
            log.error("Import failed", e);
            try {
                importJobService.makeJobFailed(objectImportContext.jobId(), e.getMessage());
            } catch (Exception statusError) {
                log.error("Failed to mark import job {} as FAILED", objectImportContext.jobId(), statusError);
            }
            throw Lombok.sneakyThrow(e);
        }
    }

    private Map<String, Object> finishImport(UUID importId) {

        // success/error count
        // COMPLETED hoặc COMPLETED_WITH_ERRORS
        internalObjectQueryRepository.updateWithExpressions(
                ImportJobMeta.OBJECT_NAME,
                ImportJobMeta.ID.getField().eq(importJobService.jobIdOf(importId)),
                Map.of(
                        ImportJobMeta.STATUS.getFieldName(),
                        DSL.choose()
                                .when(ImportJobMeta.ERROR_ROWS.getField().gt(importJobService.errorRowsBefore(importId)), ImportStatus.COMPLETED_WITH_ERRORS.name())
                                .otherwise(ImportStatus.COMPLETED.name()),
                        ImportJobMeta.COMPLETED_AT.getFieldName(), Instant.now()
                )
        );


        return internalObjectQueryRepository.findById(ImportJobMeta.OBJECT_NAME, importJobService.jobIdOf(importId));

    }


    @Handler(action = ObjectActionNamed.Excel.VALIDATION)
    public Map<String, Object> validate(ActionContext<Map<String, Object>> actionContext) {
        UUID importId = DataRecord.of(actionContext.getPayload()).get(IMPORT_JOB_ID_NAME, UUID.class);
        List<DataRecord> errors = new ArrayList<>();
        try {
            DataRecord importJobRecord = DataRecord.of(internalObjectQueryRepository.findById(ImportJobMeta.OBJECT_NAME, importJobService.jobIdOf(importId)));
            DataRecord attachmentRecord = DataRecord.of(s3FileUtils.getDownloadInfo(importJobRecord.asMap()));
            log.info("Processing file: {}", attachmentRecord.get(AttachmentInfoMeta.FILE_NAME));
            String fileUrl = attachmentRecord.get(AttachmentInfoMeta.DOWNLOAD_URL);
            ImportValidation importValidation = ImportValidation.of(importId, actionContext.getResource(), fileUrl);
            importJobService.makeJobValidating(importId);

            ObjectMetadata objectMetadata = ObjectMetadataFactory.getObjectMetadataByName(actionContext.getResource());

            ObjectImportRegistry.HeaderConfig header = importConfigService.getHeader(actionContext.getResource());
            int batchSize = importConfigService.getProcessingConfig(actionContext.getResource()).getBatchSize();
            List<ImportRow> batchBuffer = new ArrayList<>();
            // Import into one header (action import_details): every row gets the header, the file holds at most max-rows
            ImportContext parentContext = importJobService.contextOf(importId);
            ObjectImportRegistry.ParentConfig parentConfig = parentContext == null ? null : importConfigService.getParent(actionContext.getResource());
            RowReadState state = new RowReadState(errors);
            Consumer<RawRow<Row>> rowConsumer = rowRawRow -> {

                Map<Integer, String> attributeHeader = getAttributeHeader(importId, objectMetadata, header, rowRawRow);
                if(attributeHeader == null) {
                    return;
                }

                ImportRow row = readRow(importId, objectMetadata, attributeHeader, rowRawRow, parentContext, parentConfig, state);
                if (row != null) {
                    batchBuffer.add(row);
                    if (batchBuffer.size() >= batchSize) {
                        executeBatchProcessing(importValidation.importId(), importValidation.importObjectName(), batchBuffer);
                        batchBuffer.clear();
                    }
                }
            };

            ReadActionContext<Row> request = ReadActionContext.of(importValidation.importObjectName(), importId, importValidation.fileUrl(), rowConsumer);

            ActionContext<ReadActionContext<Row>> actionRequest = ActionContext
                    .<ReadActionContext<Row>>builder()
                    .resource(importValidation.importObjectName())
                    .action(ObjectActionNamed.Excel.READ_FILE)
                    .payload(request)
                    .build();

            actionExecutor.execute(actionRequest);

            if (!batchBuffer.isEmpty()) {
                executeBatchProcessing(importValidation.importId(), importValidation.importObjectName(), batchBuffer);
            }

            if(!errors.isEmpty()) {
                importErrorService.insertErrorsIgnoreDuplicate(errors);
            }
            if (state.rowErrors() > 0) {
                // rows refused while read (row / cell mapping, another header) fail the validation like any other row in error
                internalObjectQueryRepository.updateWithExpressions(
                        ImportJobMeta.OBJECT_NAME,
                        ImportJobMeta.ID.getField().eq(importJobService.jobIdOf(importId)),
                        Map.of(ImportJobMeta.ERROR_ROWS.getFieldName(), ImportJobMeta.ERROR_ROWS.getField().add(state.rowErrors()))
                );
            }

            return finishValidation(importValidation.importId());
        } catch (Exception e) {
            importJobService.makeJobValidateFailed(importId, messageOf(e));
            if(!errors.isEmpty()) {
                importErrorService.insertErrorsIgnoreDuplicate(errors);
            }
            log.error("Exception occurred when validating the object", e);
            throw Lombok.sneakyThrow(e);
        } finally {
            ATTRIBUTE_HEADER_CACHE.remove(importId);
        }
    }


    /**
     * The row of the file mapped to the object's fields, or null when blank or refused. A refused row (its row mapping
     * or a cell mapping threw, or it names another header) goes to the error file and counts as an error row; it is not
     * staged (since 2.8.2; before, a mapping error was neither counted nor, for a cell, kept out of the batch).
     */
    ImportRow readRow(UUID importId, ObjectMetadata objectMetadata, Map<Integer, String> attributeHeader, RawRow<Row> rowRawRow,
                      ImportContext parentContext, ObjectImportRegistry.ParentConfig parentConfig, RowReadState state) {
        Map<String, Object> rowData;
        try {
            rowData = importDataExecutor.rowMapping(importId, attributeHeader, rowRawRow);
        } catch (Exception e) {
            state.refuse(rowError(importId, rowRawRow.rowNumber(), null, messageOf(e), ErrorType.ROW_MAPPING_ERROR, null));
            return null;
        }
        if (Utils.CL.isEmpty(rowData)) {
            return null;
        }
        if (parentConfig != null) {
            if (parentConfig.getMaxRows() > 0 && state.countDataRow() > parentConfig.getMaxRows()) {
                throw new IllegalArgumentException("The file has more than " + parentConfig.getMaxRows() + " rows");
            }
            String mismatch = importParentRows.fill(rowData, parentContext, parentConfig, objectMetadata);
            if (mismatch != null) {
                state.refuse(rowError(importId, rowRawRow.rowNumber(), parentConfig.getField(), mismatch, ImportParentRows.PARENT_MISMATCH, rowData));
                return null;
            }
        }
        try {
            importDataExecutor.cellMapping(importId, rowRawRow.objectName(), attributeHeader, rowData);
        } catch (ImportCellMappingException e) {
            state.refuse(rowError(importId, rowRawRow.rowNumber(), e.getFieldName(), messageOf(e), ErrorType.CELL_MAPPING_ERROR, rowData));
            return null;
        }
        return ImportRow.of(rowRawRow.rowNumber(), rowData);
    }

    /** The message for the user: the service's own (ImportErrorMessages), else the lib's resolution. */
    private String messageOf(Exception e) {
        return importErrorMessages.of(e).orElseGet(() -> ErrorHelper.resolveErrorMessage(e));
    }

    private DataRecord rowError(UUID importId, long rowNumber, String field, String message, String errorCode, Map<String, Object> rowData) {
        return DataRecord
                .of()
                .with(ImportErrorMeta.IMPORT_ID, importId)
                .with(ImportErrorMeta.ROW_NUMBER, rowNumber)
                .with(ImportErrorMeta.ERROR_TYPE, ErrorType.VALIDATION_ERROR)
                .with(ImportErrorMeta.FIELD_NAME, field)
                .with(ImportErrorMeta.ERROR_MESSAGE, message)
                .with(ImportErrorMeta.ERROR_CODE, errorCode)
                .with(ImportErrorMeta.DATA, rowData);
    }

    /** Errors of the rows refused while the sheet is read, and the counters of one validation. */
    static final class RowReadState {
        private final List<DataRecord> errors;
        private int rowErrors;
        private int dataRows;

        RowReadState(List<DataRecord> errors) {
            this.errors = errors;
        }

        void refuse(DataRecord error) {
            errors.add(error);
            rowErrors++;
        }

        int countDataRow() {
            return ++dataRows;
        }

        int rowErrors() {
            return rowErrors;
        }
    }

    public Map<Integer, String> getAttributeHeader(UUID jobId, ObjectMetadata objectMetadata, ObjectImportRegistry.HeaderConfig headerConfig, RawRow<Row> rowRawRow) {
        if(!ATTRIBUTE_HEADER_CACHE.containsKey(jobId)) {
            if(headerConfig.isAutoDetectHeader()) {
                Map<Integer, String> detectedColumnHeaderMap = importDataExecutor.detectColumnHeaderMapping(jobId, rowRawRow);
                if(DataHelper.isColumnHeaderValid(objectMetadata, detectedColumnHeaderMap, rowRawRow.data().getLastCellNum())) {
                    ATTRIBUTE_HEADER_CACHE.put(jobId, detectedColumnHeaderMap);
                }
            } else {
                if(rowRawRow.rowNumber() == headerConfig.getRow()) {
                    Map<Integer, String> detectedColumnHeaderMap = importDataExecutor.detectColumnHeaderMapping(jobId, rowRawRow);
                    if (!DataHelper.isColumnHeaderValid(objectMetadata, detectedColumnHeaderMap, rowRawRow.data().getLastCellNum())) {
                        throw new IllegalArgumentException("Not found column header mapping to object attribute at row: " + headerConfig.getRow());
                    }
                    ATTRIBUTE_HEADER_CACHE.put(jobId, detectedColumnHeaderMap);
                }
            }

            return null;
        }

        return ATTRIBUTE_HEADER_CACHE.get(jobId);
    }


    private void executeBatchProcessing(UUID importId, String importObjectName, List<ImportRow> rows) {
        trackingRowProcessing(importId, rows.size());
        referenceProcessService.batchRefProcessing(importId, importObjectName, rows);
        importDataExecutor.batchDataValidateAction(importId, importObjectName, rows);
    }

    private Map<String, Object> finishValidation(UUID importId) {

        // query lại DB
        // nếu errorRows = 0 => VALIDATED
        // ngược lại => VALIDATION_FAILED

        //Check duplicate
        //SELECT
        //    data ->> 'code' AS code,
        //    COUNT(*)
        //FROM bhc.import_staging
        //WHERE import_id = :importId
        //GROUP BY data ->> 'code'
        //HAVING COUNT(*) > 1;

        //SELECT s.row_number
        //FROM bhc.import_staging s
        //JOIN bhc.profile p
        //    ON p.code = s.data ->> 'code'
        //WHERE s.import_id = :importId
        //  AND (
        //       p.is_deleted = false
        //       OR p.is_deleted IS NULL
        //  );

        // implementation phía dưới

        internalObjectQueryRepository.updateWithExpressions(
                ImportJobMeta.OBJECT_NAME,
                ImportJobMeta.ID.getField().eq(importJobService.jobIdOf(importId)),
                Map.of(
                        ImportJobMeta.STATUS.getFieldName(),
                        DSL.choose()
                                .when(ImportJobMeta.ERROR_ROWS.getField().gt(importJobService.errorRowsBefore(importId)), ImportStatus.VALIDATION_FAILED.name())
                                .otherwise(ImportStatus.VALIDATED.name())
                )
        );


        return internalObjectQueryRepository.findById(ImportJobMeta.OBJECT_NAME, importJobService.jobIdOf(importId));
    }

    private void trackingRowProcessing(UUID importId, long rowCount) {
        internalObjectQueryRepository.updateWithExpressions(
                ImportJobMeta.OBJECT_NAME,
                ImportJobMeta.ID.getField().eq(importJobService.jobIdOf(importId)),
                Map.of(ImportJobMeta.TOTAL_ROWS.getFieldName(), ImportJobMeta.TOTAL_ROWS.getField().add(rowCount))
        );
    }


    @Handler(action = ObjectActionNamed.Excel.DOWNLOAD_FILE_ERRORS)
    public Map<String, Object> downloadErrors(ActionContext<DownloadFileContext> actionContext) {
        DataRecord dataRecord = DataRecord.ofNullable(internalObjectQueryRepository.findById(ImportJobMeta.OBJECT_NAME, actionContext.getPayload().jobId()));

        String s3KeyErrorFile = dataRecord.get(ImportJobMeta.ERROR_FILE_PATH);
        if(s3KeyErrorFile != null) {
            return s3FileUtils.getDownloadInfo(dataRecord.asMap());
        }
        excelOriginalMultipartAsyncService.writeErrorsToOriginalSheetMultipartAsync(dataRecord);
        DataRecord fileInfo = DataRecord.ofNullable(dataRecord.get(ImportJobMeta.FILE_INFO));
        internalObjectQueryRepository.update(
                ImportJobMeta.OBJECT_NAME,
                actionContext.getPayload().jobId(),
                Map.of(ImportJobMeta.ERROR_FILE_PATH.getFieldName(), fileInfo.get(S3FileInfoMeta.S3_KEY))
        );
        return s3FileUtils.getDownloadInfo(dataRecord.asMap());
    }


    @Handler(action = ObjectActionNamed.Excel.DOWNLOAD_EXCEL_FILE)
    public Map<String, Object> downloadExcelFile(ActionContext<DownloadFileContext> actionContext) {
        DataRecord dataRecord = DataRecord.ofNullable(internalObjectQueryRepository.findById(ImportJobMeta.OBJECT_NAME, actionContext.getPayload().jobId()));

        String status = dataRecord.get(ImportJobMeta.STATUS);
        if(ImportStatus.VALIDATION_FAILED.name().equals(status) || ImportStatus.COMPLETED_WITH_ERRORS.name().equals(status)) {
            String s3KeyErrorFile = dataRecord.get(ImportJobMeta.ERROR_FILE_PATH);
            if(s3KeyErrorFile == null) {
                excelOriginalMultipartAsyncService.writeErrorsToOriginalSheetMultipartAsync(dataRecord);
                DataRecord fileInfo = DataRecord.ofNullable(dataRecord.get(ImportJobMeta.FILE_INFO));
                internalObjectQueryRepository.update(
                        ImportJobMeta.OBJECT_NAME,
                        actionContext.getPayload().jobId(),
                        Map.of(ImportJobMeta.ERROR_FILE_PATH.getFieldName(), fileInfo.get(S3FileInfoMeta.S3_KEY))
                );
            }
        }


        return s3FileUtils.getDownloadInfo(dataRecord.asMap());
    }
}

