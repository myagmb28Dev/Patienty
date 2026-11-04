package dev.patienty.fhir;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public final class FhirDtos {
    private FhirDtos() {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FhirBundle(
            String resourceType,
            String id,
            String type,
            Integer total,
            List<BundleEntry> entry
    ) {
        public FhirBundle {
            if (resourceType == null) {
                resourceType = "Bundle";
            }
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BundleEntry(
            String fullUrl,
            JsonNode resource
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FhirPatient(
            String resourceType,
            String id,
            List<Identifier> identifier,
            List<HumanName> name,
            String gender,
            String birthDate,
            List<ContactPoint> telecom
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FhirEncounter(
            String resourceType,
            String id,
            String status,
            Reference subject,
            CodeableConcept serviceType,
            Period period,
            List<CodeableConcept> reasonCode
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FhirObservation(
            String resourceType,
            String id,
            String status,
            List<CodeableConcept> category,
            CodeableConcept code,
            Reference subject,
            Reference encounter,
            String effectiveDateTime,
            Quantity valueQuantity,
            String valueString,
            List<ReferenceRange> referenceRange,
            List<CodeableConcept> interpretation
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FhirMedicationRequest(
            String resourceType,
            String id,
            String status,
            String intent,
            Reference subject,
            Reference encounter,
            String authoredOn,
            CodeableConcept medicationCodeableConcept,
            List<DosageInstruction> dosageInstruction,
            DispenseRequest dispenseRequest
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Identifier(
            String system,
            String value
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record HumanName(
            String text,
            String family,
            List<String> given
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ContactPoint(
            String system,
            String value
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Reference(
            String reference,
            String display
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CodeableConcept(
            List<Coding> coding,
            String text
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Coding(
            String system,
            String code,
            String display
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Period(
            String start,
            String end
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Quantity(
            BigDecimal value,
            String unit,
            String system,
            String code
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ReferenceRange(
            SimpleQuantity low,
            SimpleQuantity high
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SimpleQuantity(
            BigDecimal value,
            String unit
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DosageInstruction(
            String text,
            Timing timing,
            CodeableConcept route,
            List<DoseAndRate> doseAndRate
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Timing(
            Repeat repeat
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Repeat(
            BigDecimal frequency,
            BigDecimal period,
            String periodUnit
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DoseAndRate(
            SimpleQuantity doseQuantity
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DispenseRequest(
            Period validityPeriod
    ) {}

    public record FhirImportResult(
            UUID patientId,
            String patientNumber,
            String patientName,
            int encountersImported,
            int observationsImported,
            int medicationsImported
    ) {}
}
