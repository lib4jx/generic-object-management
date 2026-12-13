package com.msm.core.objects.dataexchange.imports.validation;

import com.msm.core.metadata.Attribute;
import com.msm.core.metadata.AttributeRef;
import com.msm.core.metadata.ObjectMetadata;
import com.msm.core.objects.dataexchange.imports.model.ImportErrorData;
import com.msm.core.objects.dataexchange.imports.model.ImportRow;
import com.msm.core.validate.validation.AttributeTypeValidator;
import com.msm.core.validate.validation.AttributeValidator;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** Row validation of an import: a reference whose code was not found is reported with its column and code. */
class ImportRowValidationTest {

    private final ImportValidationService service =
            new ImportValidationService(new AttributeTypeValidator(), mock(AttributeValidator.class));
    private final ObjectMetadata metadata = ObjectMetadata.builder()
            .name("testcase")
            .tableName("test_case")
            .attributes(List.of(reference("customerId", "customer"), reference("complaintTypeId", "complainttype"),
                    attribute("ownerId", "UUID"), attribute("quantity", "BigDecimal")))
            .build();

    @Test
    void aCodeOfAReferenceNotFoundNamesTheColumnAndTheCode() {
        // Arrange: the lookups found the type but not the customer, which keeps the code of the file
        ImportRow row = row(Map.of("customerId", "KH999", "complaintTypeId", UUID.randomUUID()));

        // Act
        ImportErrorData error = service.validateCreate(metadata, row);

        // Assert
        assertThat(error.errorCode()).isEqualTo("REFERENCE_NOT_FOUND");
        assertThat(error.fieldName()).isEqualTo("customerId");
        assertThat(error.message()).isEqualTo("Không tìm thấy customer_id mã [KH999].");
    }

    @Test
    void everyReferenceNotFoundOfTheRowIsReported() {
        // Arrange
        ImportRow row = row(Map.of("customerId", "KH999", "complaintTypeId", "TYPE-X"));

        // Act
        ImportErrorData error = service.validateCreate(metadata, row);

        // Assert
        assertThat(error.errorCode()).isEqualTo("REFERENCE_NOT_FOUND, REFERENCE_NOT_FOUND");
        assertThat(error.message()).contains("Không tìm thấy customer_id mã [KH999].", "Không tìm thấy complaint_type_id mã [TYPE-X].");
    }

    @Test
    void aTypeErrorOfAFieldWithoutReferenceIsUnchanged() {
        // Arrange
        ImportRow row = row(Map.of("ownerId", "not-an-id", "quantity", "abc"));

        // Act
        ImportErrorData error = service.validateCreate(metadata, row);

        // Assert
        assertThat(error.errorCode()).isEqualTo("INVALID_DATA_TYPE, INVALID_DATA_TYPE");
        assertThat(error.message()).doesNotContain("Không tìm thấy");
    }

    @Test
    void aRowWhoseReferencesWereFoundHasNoError() {
        // Arrange
        ImportRow row = row(Map.of("customerId", UUID.randomUUID(), "complaintTypeId", UUID.randomUUID()));

        // Act
        ImportErrorData error = service.validateCreate(metadata, row);

        // Assert
        assertThat(error).isNull();
    }

    private static ImportRow row(Map<String, Object> data) {
        return ImportRow.of(2, new HashMap<>(data));
    }

    private static Attribute reference(String fieldName, String objectRef) {
        Attribute attribute = attribute(fieldName, "UUID");
        attribute.setAttributeRef(new AttributeRef(fieldName + "Reference", objectRef));
        return attribute;
    }

    private static Attribute attribute(String fieldName, String fieldType) {
        return Attribute.builder().fieldName(fieldName).columnName(fieldName).fieldType(fieldType).build();
    }
}
