package dev.patienty.fhir;

import dev.patienty.encounter.Encounter;
import dev.patienty.examination.Examination;
import dev.patienty.examination.ExaminationResult;
import dev.patienty.fhir.FhirDtos.*;
import dev.patienty.patient.Patient;
import dev.patienty.prescription.Medication;
import dev.patienty.prescription.Prescription;
import dev.patienty.prescription.PrescriptionItem;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class FhirMapperTest {

    private FhirMapper mapper;

    @BeforeEach
    void setUp() {
        mapper = new FhirMapper();
    }

    @Test
    void mapsPatientToFhirAndBack() {
        UUID id = UUID.randomUUID();
        Patient patient = new Patient(id, "PAT-001", "홍길동", LocalDate.of(1990, 5, 20), "MALE", "01012345678");

        FhirPatient fhirPatient = mapper.toFhirPatient(patient);

        assertThat(fhirPatient.resourceType()).isEqualTo("Patient");
        assertThat(fhirPatient.id()).isEqualTo(id.toString());
        assertThat(fhirPatient.name().get(0).text()).isEqualTo("홍길동");
        assertThat(fhirPatient.gender()).isEqualTo("male");
        assertThat(fhirPatient.birthDate()).isEqualTo("1990-05-20");
        assertThat(fhirPatient.identifier().get(0).value()).isEqualTo("PAT-001");
        assertThat(fhirPatient.telecom().get(0).value()).isEqualTo("01012345678");

        Patient roundTrip = mapper.toPatient(fhirPatient, id);
        assertThat(roundTrip.getId()).isEqualTo(id);
        assertThat(roundTrip.getPatientNumber()).isEqualTo("PAT-001");
        assertThat(roundTrip.getName()).isEqualTo("홍길동");
        assertThat(roundTrip.getSexCode()).isEqualTo("MALE");
        assertThat(roundTrip.getBirthDate()).isEqualTo(LocalDate.of(1990, 5, 20));
        assertThat(roundTrip.getPhoneNormalized()).isEqualTo("01012345678");
    }

    @Test
    void mapsEncounterToFhir() {
        UUID id = UUID.randomUUID();
        UUID patientId = UUID.randomUUID();
        Instant now = Instant.parse("2026-08-20T09:30:00Z");

        Encounter encounter = new Encounter(id, patientId, "INTERNAL_MEDICINE", now, "두통 및 어지럼증", null, "COMPLETED");

        FhirEncounter fhir = mapper.toFhirEncounter(encounter);

        assertThat(fhir.resourceType()).isEqualTo("Encounter");
        assertThat(fhir.id()).isEqualTo(id.toString());
        assertThat(fhir.status()).isEqualTo("finished");
        assertThat(fhir.subject().reference()).isEqualTo("Patient/" + patientId);
        assertThat(fhir.serviceType().text()).isEqualTo("INTERNAL_MEDICINE");
        assertThat(fhir.reasonCode().get(0).text()).isEqualTo("두통 및 어지럼증");
    }

    @Test
    void mapsExaminationToFhirObservation() {
        UUID examId = UUID.randomUUID();
        UUID resultId = UUID.randomUUID();
        UUID patientId = UUID.randomUUID();
        Instant now = Instant.parse("2026-08-20T10:00:00Z");

        Examination exam = new Examination(examId, patientId, null, now, "VITAL_SIGNS", "FINAL");
        ExaminationResult result = new ExaminationResult(
                resultId,
                examId,
                "BP_SYS",
                "수축기 혈압",
                new BigDecimal("135"),
                null,
                "mmHg",
                new BigDecimal("90"),
                new BigDecimal("120"),
                "HIGH"
        );

        FhirObservation obs = mapper.toFhirObservation(exam, result);

        assertThat(obs.resourceType()).isEqualTo("Observation");
        assertThat(obs.id()).isEqualTo(resultId.toString());
        assertThat(obs.status()).isEqualTo("final");
        assertThat(obs.code().coding().get(0).code()).isEqualTo("BP_SYS");
        assertThat(obs.valueQuantity().value()).isEqualByComparingTo("135");
        assertThat(obs.valueQuantity().unit()).isEqualTo("mmHg");
        assertThat(obs.referenceRange().get(0).high().value()).isEqualByComparingTo("120");
        assertThat(obs.interpretation().get(0).coding().get(0).code()).isEqualTo("H");
    }

    @Test
    void mapsPrescriptionToFhirMedicationRequest() {
        UUID presId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        UUID patientId = UUID.randomUUID();
        UUID medId = UUID.randomUUID();
        Instant now = Instant.parse("2026-08-20T11:00:00Z");

        Prescription pres = new Prescription(presId, patientId, null, now, "ACTIVE");
        Medication med = new Medication(medId, "AMLODIPINE_5MG", "암로디핀 5mg", "mg");
        PrescriptionItem item = new PrescriptionItem(
                itemId,
                presId,
                medId,
                new BigDecimal("5.0"),
                "mg",
                new BigDecimal("1.0"),
                "ORAL",
                LocalDate.of(2026, 8, 20),
                LocalDate.of(2026, 9, 20),
                "1일 1회 아침 식후 30분 복용"
        );

        FhirMedicationRequest req = mapper.toFhirMedicationRequest(pres, item, med);

        assertThat(req.resourceType()).isEqualTo("MedicationRequest");
        assertThat(req.id()).isEqualTo(itemId.toString());
        assertThat(req.status()).isEqualTo("active");
        assertThat(req.medicationCodeableConcept().coding().get(0).code()).isEqualTo("AMLODIPINE_5MG");
        assertThat(req.dosageInstruction().get(0).text()).isEqualTo("1일 1회 아침 식후 30분 복용");
        assertThat(req.dosageInstruction().get(0).doseAndRate().get(0).doseQuantity().value()).isEqualByComparingTo("5.0");
        assertThat(req.dispenseRequest().validityPeriod().start()).isEqualTo("2026-08-20");
    }
}
