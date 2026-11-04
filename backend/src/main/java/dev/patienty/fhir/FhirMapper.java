package dev.patienty.fhir;

import dev.patienty.encounter.Encounter;
import dev.patienty.examination.Examination;
import dev.patienty.examination.ExaminationResult;
import dev.patienty.fhir.FhirDtos.*;
import dev.patienty.patient.Patient;
import dev.patienty.prescription.Medication;
import dev.patienty.prescription.Prescription;
import dev.patienty.prescription.PrescriptionItem;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;

@Component
public class FhirMapper {

    public FhirPatient toFhirPatient(Patient patient) {
        String gender = switch (patient.getSexCode().toUpperCase()) {
            case "MALE", "M" -> "male";
            case "FEMALE", "F" -> "female";
            case "OTHER" -> "other";
            default -> "unknown";
        };

        List<Identifier> identifiers = List.of(
                new Identifier("https://patienty.local/identifiers/mrn", patient.getPatientNumber())
        );

        List<HumanName> names = List.of(
                new HumanName(patient.getName(), null, null)
        );

        List<ContactPoint> telecoms = patient.getPhoneNormalized() != null && !patient.getPhoneNormalized().isBlank()
                ? List.of(new ContactPoint("phone", patient.getPhoneNormalized()))
                : Collections.emptyList();

        return new FhirPatient(
                "Patient",
                patient.getId().toString(),
                identifiers,
                names,
                gender,
                patient.getBirthDate().toString(),
                telecoms
        );
    }

    public Patient toPatient(FhirPatient fhirPatient, UUID fallbackId) {
        UUID id = parseUuidSafe(fhirPatient.id(), fallbackId);

        String patientNumber = null;
        if (fhirPatient.identifier() != null && !fhirPatient.identifier().isEmpty()) {
            for (Identifier identifier : fhirPatient.identifier()) {
                if (identifier.value() != null && !identifier.value().isBlank()) {
                    patientNumber = identifier.value().trim();
                    break;
                }
            }
        }
        if (patientNumber == null || patientNumber.isBlank()) {
            patientNumber = "PAT-" + id.toString().substring(0, 8).toUpperCase();
        }

        String name = "Unknown";
        if (fhirPatient.name() != null && !fhirPatient.name().isEmpty()) {
            HumanName first = fhirPatient.name().get(0);
            if (first.text() != null && !first.text().isBlank()) {
                name = first.text().trim();
            } else if (first.family() != null || (first.given() != null && !first.given().isEmpty())) {
                String family = first.family() != null ? first.family() : "";
                String given = first.given() != null ? String.join(" ", first.given()) : "";
                name = (family + " " + given).trim();
            }
        }

        LocalDate birthDate = LocalDate.of(1980, 1, 1);
        if (fhirPatient.birthDate() != null && !fhirPatient.birthDate().isBlank()) {
            try {
                birthDate = LocalDate.parse(fhirPatient.birthDate());
            } catch (DateTimeParseException ignored) {}
        }

        String sexCode = "UNKNOWN";
        if (fhirPatient.gender() != null) {
            sexCode = switch (fhirPatient.gender().toLowerCase()) {
                case "male", "m" -> "MALE";
                case "female", "f" -> "FEMALE";
                case "other" -> "OTHER";
                default -> "UNKNOWN";
            };
        }

        String phone = null;
        if (fhirPatient.telecom() != null) {
            for (ContactPoint telecom : fhirPatient.telecom()) {
                if ("phone".equalsIgnoreCase(telecom.system()) && telecom.value() != null) {
                    phone = telecom.value().replaceAll("[^0-9]", "");
                    break;
                }
            }
        }

        return new Patient(id, patientNumber, name, birthDate, sexCode, phone);
    }

    public FhirEncounter toFhirEncounter(Encounter encounter) {
        String status = "COMPLETED".equalsIgnoreCase(encounter.getStatus()) ? "finished" : "in-progress";

        Reference subject = new Reference("Patient/" + encounter.getPatientId(), null);
        CodeableConcept serviceType = new CodeableConcept(
                List.of(new Coding("https://patienty.local/departments", encounter.getDepartmentCode(), encounter.getDepartmentCode())),
                encounter.getDepartmentCode()
        );
        Period period = new Period(encounter.getOccurredAt().toString(), encounter.getOccurredAt().toString());
        List<CodeableConcept> reasonCode = encounter.getChiefComplaint() != null
                ? List.of(new CodeableConcept(null, encounter.getChiefComplaint()))
                : Collections.emptyList();

        return new FhirEncounter(
                "Encounter",
                encounter.getId().toString(),
                status,
                subject,
                serviceType,
                period,
                reasonCode
        );
    }

    public Encounter toEncounter(FhirEncounter fhirEncounter, UUID patientId, UUID fallbackId) {
        UUID id = parseUuidSafe(fhirEncounter.id(), fallbackId);
        String departmentCode = "INTERNAL_MEDICINE";
        if (fhirEncounter.serviceType() != null) {
            if (fhirEncounter.serviceType().coding() != null && !fhirEncounter.serviceType().coding().isEmpty()) {
                departmentCode = fhirEncounter.serviceType().coding().get(0).code();
            } else if (fhirEncounter.serviceType().text() != null) {
                departmentCode = fhirEncounter.serviceType().text();
            }
        }

        Instant occurredAt = Instant.now();
        if (fhirEncounter.period() != null && fhirEncounter.period().start() != null) {
            try {
                occurredAt = Instant.parse(fhirEncounter.period().start());
            } catch (DateTimeParseException ignored) {}
        }

        String chiefComplaint = null;
        if (fhirEncounter.reasonCode() != null && !fhirEncounter.reasonCode().isEmpty()) {
            chiefComplaint = fhirEncounter.reasonCode().get(0).text();
        }

        String status = "COMPLETED";

        return new Encounter(id, patientId, departmentCode, occurredAt, chiefComplaint, null, status);
    }

    public FhirObservation toFhirObservation(Examination examination, ExaminationResult result) {
        String categoryCode = "VITAL_SIGNS".equalsIgnoreCase(examination.getType()) ? "vital-signs" : "laboratory";
        List<CodeableConcept> category = List.of(new CodeableConcept(
                List.of(new Coding("http://terminology.hl7.org/CodeSystem/observation-category", categoryCode, categoryCode)),
                categoryCode
        ));

        CodeableConcept code = new CodeableConcept(
                List.of(new Coding("http://loinc.org", result.getMetricCode(), result.getDisplayName())),
                result.getDisplayName()
        );

        Reference subject = new Reference("Patient/" + examination.getPatientId(), null);
        Reference encounterRef = examination.getEncounterId() != null
                ? new Reference("Encounter/" + examination.getEncounterId(), null)
                : null;

        Quantity quantity = result.getNumericValue() != null
                ? new Quantity(result.getNumericValue(), result.getUnit(), "http://unitsofmeasure.org", result.getUnit())
                : null;

        List<ReferenceRange> referenceRange = (result.getReferenceMin() != null || result.getReferenceMax() != null)
                ? List.of(new ReferenceRange(
                        result.getReferenceMin() != null ? new SimpleQuantity(result.getReferenceMin(), result.getUnit()) : null,
                        result.getReferenceMax() != null ? new SimpleQuantity(result.getReferenceMax(), result.getUnit()) : null
                ))
                : Collections.emptyList();

        List<CodeableConcept> interpretation = switch (result.getAbnormalFlag().toUpperCase()) {
            case "HIGH", "H" -> List.of(new CodeableConcept(List.of(new Coding("http://terminology.hl7.org/CodeSystem/v3-ObservationInterpretation", "H", "High")), "High"));
            case "LOW", "L" -> List.of(new CodeableConcept(List.of(new Coding("http://terminology.hl7.org/CodeSystem/v3-ObservationInterpretation", "L", "Low")), "Low"));
            case "ABNORMAL", "A" -> List.of(new CodeableConcept(List.of(new Coding("http://terminology.hl7.org/CodeSystem/v3-ObservationInterpretation", "A", "Abnormal")), "Abnormal"));
            default -> List.of(new CodeableConcept(List.of(new Coding("http://terminology.hl7.org/CodeSystem/v3-ObservationInterpretation", "N", "Normal")), "Normal"));
        };

        return new FhirObservation(
                "Observation",
                result.getId().toString(),
                "final",
                category,
                code,
                subject,
                encounterRef,
                examination.getPerformedAt().toString(),
                quantity,
                result.getTextValue(),
                referenceRange,
                interpretation
        );
    }

    public FhirMedicationRequest toFhirMedicationRequest(Prescription prescription, PrescriptionItem item, Medication medication) {
        Reference subject = new Reference("Patient/" + prescription.getPatientId(), null);
        Reference encounterRef = prescription.getEncounterId() != null
                ? new Reference("Encounter/" + prescription.getEncounterId(), null)
                : null;

        CodeableConcept medicationCode = new CodeableConcept(
                List.of(new Coding("https://patienty.local/medications", medication.getCode(), medication.getName())),
                medication.getName()
        );

        List<DosageInstruction> dosageInstructions = List.of(
                new DosageInstruction(
                        item.getInstructions(),
                        new Timing(new Repeat(item.getFrequencyPerDay(), BigDecimal.ONE, "d")),
                        item.getRoute() != null ? new CodeableConcept(null, item.getRoute()) : null,
                        List.of(new DoseAndRate(new SimpleQuantity(item.getDoseValue(), item.getDoseUnit())))
                )
        );

        DispenseRequest dispenseRequest = new DispenseRequest(
                new Period(item.getStartDate().toString(), item.getEndDate() != null ? item.getEndDate().toString() : null)
        );

        return new FhirMedicationRequest(
                "MedicationRequest",
                item.getId().toString(),
                "active",
                "order",
                subject,
                encounterRef,
                prescription.getPrescribedAt().toString(),
                medicationCode,
                dosageInstructions,
                dispenseRequest
        );
    }

    public UUID parseUuidSafe(String rawId, UUID fallback) {
        if (rawId == null || rawId.isBlank()) {
            return fallback != null ? fallback : UUID.randomUUID();
        }
        try {
            return UUID.fromString(rawId.trim().replaceFirst("^(Patient|Encounter|Observation|MedicationRequest)/", ""));
        } catch (IllegalArgumentException e) {
            return UUID.nameUUIDFromBytes(rawId.getBytes());
        }
    }
}
