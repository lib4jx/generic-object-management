package com.msm.core.objects.dataexchange.imports.excel;

import com.msm.core.action.executor.ActionExecutor;
import com.msm.core.metadata.Attribute;
import com.msm.core.metadata.ObjectMetadata;
import com.msm.core.dynamicquery.ObjectMetadataFactory;
import com.msm.core.objects.dataexchange.imports.ErrorType;
import com.msm.core.objects.dataexchange.imports.ImportCellMappingException;
import com.msm.core.objects.dataexchange.imports.ImportConfigService;
import com.msm.core.objects.dataexchange.imports.ImportErrorMessages;
import com.msm.core.objects.dataexchange.imports.ImportErrorService;
import com.msm.core.objects.dataexchange.imports.ImportJobService;
import com.msm.core.objects.dataexchange.imports.ImportRowException;
import com.msm.core.objects.dataexchange.imports.ReferenceProcessService;
import com.msm.core.objects.dataexchange.imports.model.ImportRow;
import com.msm.core.objects.dataexchange.imports.model.RawRow;
import com.msm.core.objects.dataexchange.imports.s3.ExcelOriginalMultipartAsyncService;
import com.msm.core.objects.entity.metadata.ImportErrorMeta;
import com.msm.core.objects.repository.ObjectQueryRepository;
import com.msm.core.objects.dataexchange.imports.s3.S3FileUtils;
import com.msm.core.metadata.typesafe.DataRecord;
import org.apache.poi.ss.usermodel.Row;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Reading one row of an Excel sheet: a row refused by its row or cell mapping is reported, counted and not staged. */
class ImportRowReadTest {

    private static final String OBJECT = "testcomplaint";
    private static final Map<Integer, String> HEADER = Map.of(0, "code", 1, "status");

    private final UUID importId = UUID.randomUUID();
    private final ImportDataExecutor executor = mock(ImportDataExecutor.class);
    private final ImportExcelService service = new ImportExcelService(mock(ObjectQueryRepository.class), mock(ActionExecutor.class),
            mock(ReferenceProcessService.class), mock(ExcelOriginalMultipartAsyncService.class), mock(S3FileUtils.class),
            mock(ImportConfigService.class), executor, mock(ImportJobService.class), mock(ImportErrorService.class),
            new ImportErrorMessages(List.of(exception -> exception instanceof ServiceRefusal refusal
                    ? Optional.of(refusal.userMessage) : Optional.empty())));
    private final List<DataRecord> errors = new ArrayList<>();
    private final ImportExcelService.RowReadState state = new ImportExcelService.RowReadState(errors);
    private final RawRow<Row> raw = RawRow.of(5, OBJECT, mock(Row.class));

    @BeforeAll
    static void metadata() {
        ObjectMetadataFactory.registerObjectMetadata(ObjectMetadata.builder()
                .name(OBJECT)
                .tableName("test_complaint")
                .attributes(List.of(attribute("code", "String"), attribute("status", "String"), attribute("quantity", "BigDecimal")))
                .build());
    }

    @Test
    void aRowWhoseRowMappingThrowsIsReportedAndCounted() {
        // Arrange
        when(executor.rowMapping(any(), any(), any())).thenThrow(new ImportRowException("Dòng không đọc được."));

        // Act
        ImportRow row = read();

        // Assert
        assertThat(row).isNull();
        assertThat(state.rowErrors()).isEqualTo(1);
        assertThat(errors).singleElement().satisfies(error -> {
            assertThat(error.get(ImportErrorMeta.ROW_NUMBER)).isEqualTo(5L);
            assertThat(error.get(ImportErrorMeta.ERROR_CODE)).isEqualTo(ErrorType.ROW_MAPPING_ERROR);
            assertThat(error.get(ImportErrorMeta.ERROR_MESSAGE)).isEqualTo("Dòng không đọc được.");
        });
    }

    @Test
    void aRowWhoseCellMappingThrowsIsReportedCountedAndNotStaged() {
        // Arrange
        when(executor.rowMapping(any(), any(), any())).thenReturn(new HashMap<>(Map.of("code", "KN-01", "status", "CLOSED")));
        doThrow(new ImportCellMappingException("status", new ImportRowException("Trạng thái [CLOSED] không hợp lệ: chỉ nhận NEW.")))
                .when(executor).cellMapping(any(), any(), any(), any());

        // Act
        ImportRow row = read();

        // Assert
        assertThat(row).isNull();
        assertThat(state.rowErrors()).isEqualTo(1);
        assertThat(errors).singleElement().satisfies(error -> {
            assertThat(error.get(ImportErrorMeta.FIELD_NAME)).isEqualTo("status");
            assertThat(error.get(ImportErrorMeta.ERROR_CODE)).isEqualTo(ErrorType.CELL_MAPPING_ERROR);
            assertThat(error.get(ImportErrorMeta.ERROR_MESSAGE)).isEqualTo("Trạng thái [CLOSED] không hợp lệ: chỉ nhận NEW.");
        });
    }

    @Test
    void theMessageOfAServiceExceptionIsTheOneItsResolverReads() {
        // Arrange: the service's own exception, whose message is not for the user
        when(executor.rowMapping(any(), any(), any())).thenThrow(new ServiceRefusal("Mã khách hàng đã ngừng hoạt động."));

        // Act
        read();

        // Assert
        assertThat(errors).singleElement()
                .satisfies(error -> assertThat(error.get(ImportErrorMeta.ERROR_MESSAGE)).isEqualTo("Mã khách hàng đã ngừng hoạt động."));
    }

    @Test
    void aBlankRowIsSkippedWithoutError() {
        // Arrange
        when(executor.rowMapping(any(), any(), any())).thenReturn(Map.of());

        // Act
        ImportRow row = read();

        // Assert
        assertThat(row).isNull();
        assertThat(state.rowErrors()).isZero();
        assertThat(errors).isEmpty();
    }

    @Test
    void aGoodRowIsStaged() {
        // Arrange
        when(executor.rowMapping(any(), any(), any())).thenReturn(new HashMap<>(Map.of("code", "KN-01", "status", "NEW")));

        // Act
        ImportRow row = read();

        // Assert
        assertThat(row.rowNumber()).isEqualTo(5L);
        assertThat(row.rowData()).containsEntry("code", "KN-01");
        assertThat(state.rowErrors()).isZero();
        assertThat(errors).isEmpty();
    }

    @Test
    void aCellMappingErrorNamesItsField() {
        // Arrange: the handler of quantity throws
        ActionExecutor actionExecutor = mock(ActionExecutor.class);
        when(actionExecutor.execute(any())).thenThrow(new ImportRowException("quantity loại dữ liệu không hợp lệ"));
        ImportDataExecutor cellExecutor = new ImportDataExecutor(actionExecutor);
        Map<String, Object> rowData = new HashMap<>(Map.of("quantity", "abc"));

        // Act + Assert
        assertThatThrownBy(() -> cellExecutor.cellMapping(importId, OBJECT, HEADER, rowData))
                .isInstanceOf(ImportCellMappingException.class)
                .satisfies(e -> assertThat(((ImportCellMappingException) e).getFieldName()).isEqualTo("quantity"));
    }

    /** An exception of a service, as its own error class: the message holds the whole error detail. */
    private static final class ServiceRefusal extends RuntimeException {
        private final String userMessage;

        ServiceRefusal(String userMessage) {
            super("[ErrorDetail(code=0203400001, message=" + userMessage + ")]");
            this.userMessage = userMessage;
        }
    }

    private ImportRow read() {
        return service.readRow(importId, ObjectMetadataFactory.getObjectMetadataByName(OBJECT), HEADER, raw, null, null, state);
    }

    private static Attribute attribute(String fieldName, String fieldType) {
        return Attribute.builder().fieldName(fieldName).columnName(fieldName).fieldType(fieldType).build();
    }
}
