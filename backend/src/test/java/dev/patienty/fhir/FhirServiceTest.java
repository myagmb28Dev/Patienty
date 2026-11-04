package dev.patienty.fhir;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.patienty.auth.Clinician;
import dev.patienty.encounter.Encounter;
import dev.patienty.encounter.EncounterRepository;
import dev.patienty.examination.Examination;
import dev.patienty.examination.ExaminationRepository;
import dev.patienty.examination.ExaminationResult;
import dev.patienty.examination.ExaminationResultRepository;
import dev.patienty.fhir.FhirDtos.FhirBundle;
import dev.patienty.fhir.FhirDtos.FhirImportResult;
import dev.patienty.patient.Patient;
import dev.patienty.patient.PatientRepository;
import dev.patienty.prescription.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FhirServiceTest {

    @Mock private PatientRepository patientRepository;
    @Mock private EncounterRepository encounterRepository;
    @Mock private ExaminationRepository examinationRepository;
    @Mock private ExaminationResultRepository examinationResultRepository;
    @Mock private PrescriptionRepository prescriptionRepository;
    @Mock private PrescriptionItemRepository prescriptionItemRepository;
    @Mock private MedicationRepository medicationRepository;
    @Mock private JdbcClient jdbcClient;
    @Mock private JdbcClient.StatementSpec statementSpec;

    private ObjectMapper objectMapper;
    private FhirMapper fhirMapper;
    private FhirService fhirService;
    private Clinician doctor;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        fhirMapper = new FhirMapper();
        fhirService = new FhirService(
                objectMapper,
                fhirMapper,
                patientRepository,
                encounterRepository,
                examinationRepository,
                examinationResultRepository,
                prescriptionRepository,
                prescriptionItemRepository,
                medicationRepository,
                jdbcClient
        );

        doctor = new Clinician(UUID.randomUUID(), "doctor.kim@patienty.local", "김의사", "hashed", "DOCTOR", true);
    }

    @Test
    void importsFhirBundleSuccessfully() {
        when(jdbcClient.sql(anyString())).thenReturn(statementSpec);
        when(statementSpec.param(anyString(), any())).thenReturn(statementSpec);
        when(statementSpec.update()).thenReturn(1);

        when(medicationRepository.findByCode(anyString())).thenReturn(Optional.empty());
        when(medicationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        String bundleJson = """
                {
                  "resourceType": "Bundle",
                  "type": "transaction",
                  "entry": [
                    {
                      "resource": {
                        "resourceType": "Patient",
                        "id": "e0b8d227-d64e-4b77-83d3-138be788229b",
                        "identifier": [{"system": "mrn", "value": "PAT-9999"}],
                        "name": [{"text": "테스트환자"}],
                        "gender": "female",
                        "birthDate": "1985-03-15"
                      }
                    },
                    {
                      "resource": {
                        "resourceType": "Encounter",
                        "id": "f1b8d227-d64e-4b77-83d3-138be788229c",
                        "status": "finished",
                        "period": {"start": "2026-08-20T09:30:00Z"},
                        "reasonCode": [{"text": "정기 검진"}]
                      }
                    },
                    {
                      "resource": {
                        "resourceType": "Observation",
                        "id": "d2b8d227-d64e-4b77-83d3-138be788229d",
                        "status": "final",
                        "code": {
                          "coding": [{"code": "GLUCOSE", "display": "공복혈당"}]
                        },
                        "valueQuantity": {"value": 115, "unit": "mg/dL"},
                        "effectiveDateTime": "2026-08-20T09:40:00Z"
                      }
                    },
                    {
                      "resource": {
                        "resourceType": "MedicationRequest",
                        "id": "c3b8d227-d64e-4b77-83d3-138be788229e",
                        "status": "active",
                        "authoredOn": "2026-08-20T10:00:00Z",
                        "medicationCodeableConcept": {
                          "coding": [{"code": "METFORMIN_500MG", "display": "메트포르민 500mg"}]
                        },
                        "dosageInstruction": [
                          {"text": "1일 2회 복용"}
                        ]
                      }
                    }
                  ]
                }
                """;

        FhirImportResult result = fhirService.importBundle(bundleJson, doctor);

        assertThat(result).isNotNull();
        assertThat(result.patientNumber()).isEqualTo("PAT-9999");
        assertThat(result.patientName()).isEqualTo("테스트환자");
        assertThat(result.encountersImported()).isEqualTo(1);
        assertThat(result.observationsImported()).isEqualTo(1);
        assertThat(result.medicationsImported()).isEqualTo(1);

        verify(patientRepository).save(any(Patient.class));
        verify(encounterRepository).save(any(Encounter.class));
        verify(examinationRepository).save(any(Examination.class));
        verify(examinationResultRepository).save(any(ExaminationResult.class));
        verify(prescriptionRepository).save(any(Prescription.class));
        verify(prescriptionItemRepository).save(any(PrescriptionItem.class));
    }

    @Test
    void throwsExceptionWhenBundleHasNoPatient() {
        String emptyBundleJson = """
                {
                  "resourceType": "Bundle",
                  "type": "transaction",
                  "entry": [
                    {
                      "resource": {
                        "resourceType": "Encounter",
                        "status": "finished"
                      }
                    }
                  ]
                }
                """;

        assertThatThrownBy(() -> fhirService.importBundle(emptyBundleJson, doctor))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("must contain at least one Patient resource");
    }

    @Test
    void exportsPatientBundleSuccessfully() {
        UUID patientId = UUID.randomUUID();
        Patient patient = new Patient(patientId, "PAT-001", "홍길동", LocalDate.of(1980, 1, 1), "MALE");

        when(patientRepository.findAssignedById(doctor.getId(), patientId)).thenReturn(Optional.of(patient));

        UUID encounterId = UUID.randomUUID();
        Encounter encounter = new Encounter(encounterId, patientId, "INTERNAL_MEDICINE", Instant.now(), "두통", null, "COMPLETED");
        when(encounterRepository.findByPatientIdOrderByOccurredAtDesc(patientId)).thenReturn(List.of(encounter));

        UUID examId = UUID.randomUUID();
        Examination exam = new Examination(examId, patientId, encounterId, Instant.now(), "VITAL_SIGNS", "FINAL");
        when(examinationRepository.findByPatientIdOrderByPerformedAtDesc(patientId)).thenReturn(List.of(exam));

        ExaminationResult res = new ExaminationResult(UUID.randomUUID(), examId, "BP_SYS", "수축기 혈압", new BigDecimal("120"), null, "mmHg", new BigDecimal("90"), new BigDecimal("120"), "NORMAL");
        when(examinationResultRepository.findByExaminationIdIn(List.of(examId))).thenReturn(List.of(res));

        UUID presId = UUID.randomUUID();
        Prescription pres = new Prescription(presId, patientId, encounterId, Instant.now(), "ACTIVE");
        when(prescriptionRepository.findByPatientIdOrderByPrescribedAtDesc(patientId)).thenReturn(List.of(pres));

        UUID medId = UUID.randomUUID();
        Medication med = new Medication(medId, "MED-001", "약물A", "mg");
        when(medicationRepository.findById(medId)).thenReturn(Optional.of(med));

        PrescriptionItem item = new PrescriptionItem(UUID.randomUUID(), presId, medId, BigDecimal.ONE, "tab", BigDecimal.ONE, "ORAL", LocalDate.now(), null, "복용법");
        when(prescriptionItemRepository.findByPrescriptionIdIn(List.of(presId))).thenReturn(List.of(item));

        FhirBundle bundle = fhirService.exportPatientBundle(patientId, doctor);

        assertThat(bundle).isNotNull();
        assertThat(bundle.resourceType()).isEqualTo("Bundle");
        assertThat(bundle.total()).isEqualTo(4);
        assertThat(bundle.entry()).hasSize(4);
    }

    @Test
    void throws404WhenPatientNotAssignedToDoctor() {
        UUID unassignedPatientId = UUID.randomUUID();
        when(patientRepository.findAssignedById(doctor.getId(), unassignedPatientId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> fhirService.exportPatientBundle(unassignedPatientId, doctor))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("not assigned");
    }
}
