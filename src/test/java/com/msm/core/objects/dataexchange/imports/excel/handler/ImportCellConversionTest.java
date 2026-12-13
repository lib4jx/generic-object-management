package com.msm.core.objects.dataexchange.imports.excel.handler;

import com.msm.core.action.context.ActionContext;
import com.msm.core.metadata.Attribute;
import com.msm.core.objects.dataexchange.imports.ImportConfigService;
import com.msm.core.objects.dataexchange.imports.ImportDataService;
import com.msm.core.objects.dataexchange.imports.ImportRowException;
import com.msm.core.objects.dataexchange.imports.ImportValidationService;
import com.msm.core.objects.dataexchange.imports.csv.FileReaderService;
import com.msm.core.objects.dataexchange.imports.model.CellMappingContext;
import com.msm.core.objects.dataexchange.imports.reference.AttributeReferenceResolver;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/** Default cell mapping of an Excel import: a value that does not convert refuses the row with the type check message. */
class ImportCellConversionTest {

    private final ImportExcelHandler handler = new ImportExcelHandler(mock(ImportValidationService.class), mock(FileReaderService.class),
            mock(AttributeReferenceResolver.class), mock(ImportConfigService.class), mock(ImportDataService.class));

    @Test
    void aNumberThatDoesNotConvertRefusesTheRowWithTheTypeMessage() {
        assertThatThrownBy(() -> handler.cellMapping(cell(attribute("quantity", "BigDecimal"), "abc")))
                .isInstanceOf(ImportRowException.class)
                .hasMessage("quantity loại dữ liệu không hợp lệ");
    }

    @Test
    void aDateThatDoesNotParseRefusesTheRowWithTheTypeMessage() {
        assertThatThrownBy(() -> handler.cellMapping(cell(attribute("receivedDate", "LocalDate"), "31/13/2026")))
                .isInstanceOf(ImportRowException.class)
                .hasMessage("receivedDate loại dữ liệu không hợp lệ");
    }

    @Test
    void aValueThatConvertsIsReturned() {
        assertThat(handler.cellMapping(cell(attribute("quantity", "BigDecimal"), "12.5"))).isEqualTo(new BigDecimal("12.5"));
    }

    private static ActionContext<CellMappingContext> cell(Attribute attribute, Object value) {
        Map<String, Object> rowData = new HashMap<>(Map.of(attribute.getFieldName(), value));
        return ActionContext.<CellMappingContext>builder()
                .payload(CellMappingContext.of(UUID.randomUUID(), "testcomplaint", attribute, rowData))
                .build();
    }

    private static Attribute attribute(String fieldName, String fieldType) {
        return Attribute.builder().fieldName(fieldName).columnName(fieldName).fieldType(fieldType).build();
    }
}
