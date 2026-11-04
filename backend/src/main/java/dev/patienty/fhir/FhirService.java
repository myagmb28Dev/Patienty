package dev.patienty.fhir;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.patienty.auth.Clinician;
import dev.patienty.encounter.Encounter;
import dev.patienty.encounter.EncounterRepository;
import dev.patienty.examination.Examination;
import dev.patienty.examination.ExaminationRepository;
import dev.patienty.examination.ExaminationResult;
import dev.patienty.examination.ExaminationResultRepository;
import dev.patienty.fhir.FhirDtos.*;
import dev.patienty.patient.Patient;
import dev.patienty.patient.PatientRepository;
import dev.patienty.prescription.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;

@Service
public class FhirService {

    private final ObjectMapper objectMapper;
    private final FhirMapper fhirMapper;
    private final PatientRepository patientRepository;
    private final EncounterRepository encounterRepository;
    private final ExaminationRepository examinationRepository;
    private final ExaminationResultRepository examinationResultRepository;
    private final PrescriptionRepository prescriptionRepository;
    private final PrescriptionItemRepository prescriptionItemRepository;
    private final MedicationRepository medicationRepository;
    private final JdbcClient jdbcClient;

    public FhirService(
            ObjectMapper objectMapper,
            FhirMapper fhirMapper,
            PatientRepository patientRepository,
            EncounterRepository encounterRepository,
            ExaminationRepository examinationRepository,
            ExaminationResultRepository examinationResultRepository,
            PrescriptionRepository prescriptionRepository,
            PrescriptionItemRepository prescriptionItemRepository,
            MedicationRepository medicationRepository,
            JdbcClient jdbcClient) {
        this.objectMapper = objectMapper;
        this.fhirMapper = fhirMapper;
        this.patientRepository = patientRepository;
        this.encounterRepository = encounterRepository;
        this.examinationRepository = examinationRepository;
        this.examinationResultRepository = examinationResultRepository;
        this.prescriptionRepository = prescriptionRepository;
        this.prescriptionItemRepository = prescriptionItemRepository;
        this.medicationRepository = medicationRepository;
        this.jdbcClient = jdbcClient;
    }

    @Transactional
    public FhirImportResult importBundle(String rawJson, Clinician clinician) {
        FhirBundle bundle;
        try {
            bundle = objectMapper.readValue(rawJson, FhirBundle.class);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid FHIR Bundle JSON: " + e.getMessage());
        }

        if (bundle.entry() == null || bundle.entry().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "FHIR Bundle does not contain any entries");
        }

        FhirPatient fhirPatient = null;
        List<FhirEncounter> fhirEncounters = new ArrayList<>();
        List<FhirObservation> fhirObservations = new ArrayList<>();
        List<FhirMedicationRequest> fhirMedicationRequests = new ArrayList<>();

        for (BundleEntry entry : bundle.entry()) {
            JsonNode resNode = entry.resource();
            if (resNode == null || !resNode.has("resourceType")) {
                continue;
            }
            String resourceType = resNode.get("resourceType").asText();
            try {
                switch (resourceType) {
                    case "Patient" -> {
                        if (fhirPatient == null) {
                            fhirPatient = objectMapper.treeToValue(resNode, FhirPatient.class);
                        }
                    }
                    case "Encounter" -> fhirEncounters.add(objectMapper.treeToValue(resNode, FhirEncounter.class));
                    case "Observation" -> fhirObservations.add(objectMapper.treeToValue(resNode, FhirObservation.class));
                    case "MedicationRequest" -> fhirMedicationRequests.add(objectMapper.treeToValue(resNode, FhirMedicationRequest.class));
                }
            } catch (Exception e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Failed to parse resource " + resourceType + ": " + e.getMessage());
            }
        }

        if (fhirPatient == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "FHIR Bundle must contain at least one Patient resource");
        }

        Patient patient = fhirMapper.toPatient(fhirPatient, UUID.randomUUID());
        patientRepository.save(patient);

        assignPatientToClinician(clinician.getId(), patient.getId());

        Map<String, UUID> encounterIdMap = new HashMap<>();
        int encountersCount = 0;
        for (FhirEncounter fhirEncounter : fhirEncounters) {
            UUID encounterId = fhirMapper.parseUuidSafe(fhirEncounter.id(), UUID.randomUUID());
            if (fhirEncounter.id() != null) {
                encounterIdMap.put(fhirEncounter.id(), encounterId);
                encounterIdMap.put("Encounter/" + fhirEncounter.id(), encounterId);
            }
            Encounter encounter = fhirMapper.toEncounter(fhirEncounter, patient.getId(), encounterId);
            encounterRepository.save(encounter);
            encountersCount++;
        }

        int observationsCount = 0;
        for (FhirObservation fhirObs : fhirObservations) {
            UUID examinationId = UUID.randomUUID();
            UUID encounterId = null;
            if (fhirObs.encounter() != null && fhirObs.encounter().reference() != null) {
                encounterId = encounterIdMap.get(fhirObs.encounter().reference());
            }

            Instant performedAt = Instant.now();
            if (fhirObs.effectiveDateTime() != null && !fhirObs.effectiveDateTime().isBlank()) {
                try {
                    performedAt = Instant.parse(fhirObs.effectiveDateTime());
                } catch (DateTimeParseException ignored) {}
            }

            String type = "LABORATORY";
            if (fhirObs.category() != null && !fhirObs.category().isEmpty()) {
                for (CodeableConcept cat : fhirObs.category()) {
                    if (cat.coding() != null) {
                        for (Coding coding : cat.coding()) {
                            if ("vital-signs".equalsIgnoreCase(coding.code())) {
                                type = "VITAL_SIGNS";
                                break;
                            }
                        }
                    }
                }
            }

            Examination examination = new Examination(examinationId, patient.getId(), encounterId, performedAt, type, "FINAL");
            examinationRepository.save(examination);

            String metricCode = "UNKNOWN";
            String displayName = "Observation";
            if (fhirObs.code() != null) {
                if (fhirObs.code().coding() != null && !fhirObs.code().coding().isEmpty()) {
                    Coding c = fhirObs.code().coding().get(0);
                    metricCode = c.code() != null ? c.code() : "UNKNOWN";
                    displayName = c.display() != null ? c.display() : metricCode;
                } else if (fhirObs.code().text() != null) {
                    displayName = fhirObs.code().text();
                    metricCode = displayName.toUpperCase().replaceAll("\\s+", "_");
                }
            }

            BigDecimal numericValue = fhirObs.valueQuantity() != null ? fhirObs.valueQuantity().value() : null;
            String textValue = fhirObs.valueString();
            if (numericValue == null && textValue == null) {
                textValue = "-";
            }

            String unit = fhirObs.valueQuantity() != null ? fhirObs.valueQuantity().unit() : null;
            BigDecimal refMin = null;
            BigDecimal refMax = null;
            if (fhirObs.referenceRange() != null && !fhirObs.referenceRange().isEmpty()) {
                ReferenceRange range = fhirObs.referenceRange().get(0);
                if (range.low() != null) refMin = range.low().value();
                if (range.high() != null) refMax = range.high().value();
            }

            String abnormalFlag = "NORMAL";
            if (fhirObs.interpretation() != null && !fhirObs.interpretation().isEmpty()) {
                CodeableConcept interp = fhirObs.interpretation().get(0);
                if (interp.coding() != null && !interp.coding().isEmpty()) {
                    String code = interp.coding().get(0).code();
                    if ("H".equalsIgnoreCase(code)) abnormalFlag = "HIGH";
                    else if ("L".equalsIgnoreCase(code)) abnormalFlag = "LOW";
                    else if ("A".equalsIgnoreCase(code)) abnormalFlag = "ABNORMAL";
                }
            }

            UUID resultId = fhirMapper.parseUuidSafe(fhirObs.id(), UUID.randomUUID());
            ExaminationResult result = new ExaminationResult(
                    resultId,
                    examinationId,
                    metricCode,
                    displayName,
                    numericValue,
                    textValue,
                    unit,
                    refMin,
                    refMax,
                    abnormalFlag
            );
            examinationResultRepository.save(result);
            observationsCount++;
        }

        int medicationsCount = 0;
        for (FhirMedicationRequest fhirMed : fhirMedicationRequests) {
            UUID encounterId = null;
            if (fhirMed.encounter() != null && fhirMed.encounter().reference() != null) {
                encounterId = encounterIdMap.get(fhirMed.encounter().reference());
            }

            Instant prescribedAt = Instant.now();
            if (fhirMed.authoredOn() != null && !fhirMed.authoredOn().isBlank()) {
                try {
                    prescribedAt = Instant.parse(fhirMed.authoredOn());
                } catch (DateTimeParseException ignored) {}
            }

            UUID prescriptionId = UUID.randomUUID();
            Prescription prescription = new Prescription(prescriptionId, patient.getId(), encounterId, prescribedAt, "ACTIVE");
            prescriptionRepository.save(prescription);

            String medCode = "MED-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
            String medName = "Medication";
            String defaultUnit = "mg";

            if (fhirMed.medicationCodeableConcept() != null) {
                CodeableConcept cc = fhirMed.medicationCodeableConcept();
                if (cc.coding() != null && !cc.coding().isEmpty()) {
                    Coding c = cc.coding().get(0);
                    if (c.code() != null) medCode = c.code();
                    if (c.display() != null) medName = c.display();
                } else if (cc.text() != null) {
                    medName = cc.text();
                    medCode = medName.toUpperCase().replaceAll("\\s+", "_");
                }
            }

            final String finalMedCode = medCode;
            final String finalMedName = medName;
            final String finalDefaultUnit = defaultUnit;
            Medication medication = medicationRepository.findByCode(finalMedCode)
                    .orElseGet(() -> medicationRepository.save(new Medication(UUID.randomUUID(), finalMedCode, finalMedName, finalDefaultUnit)));

            BigDecimal doseValue = BigDecimal.valueOf(1.0);
            String doseUnit = "tab";
            BigDecimal frequency = BigDecimal.valueOf(1.0);
            String route = "ORAL";
            String instructions = null;

            if (fhirMed.dosageInstruction() != null && !fhirMed.dosageInstruction().isEmpty()) {
                DosageInstruction di = fhirMed.dosageInstruction().get(0);
                instructions = di.text();
                if (di.timing() != null && di.timing().repeat() != null && di.timing().repeat().frequency() != null) {
                    frequency = di.timing().repeat().frequency();
                }
                if (di.route() != null && di.route().text() != null) {
                    route = di.route().text();
                }
                if (di.doseAndRate() != null && !di.doseAndRate().isEmpty()) {
                    DoseAndRate dar = di.doseAndRate().get(0);
                    if (dar.doseQuantity() != null) {
                        if (dar.doseQuantity().value() != null) doseValue = dar.doseQuantity().value();
                        if (dar.doseQuantity().unit() != null) doseUnit = dar.doseQuantity().unit();
                    }
                }
            }

            LocalDate startDate = LocalDate.now();
            LocalDate endDate = null;
            if (fhirMed.dispenseRequest() != null && fhirMed.dispenseRequest().validityPeriod() != null) {
                Period p = fhirMed.dispenseRequest().validityPeriod();
                if (p.start() != null) {
                    try { startDate = LocalDate.parse(p.start().substring(0, 10)); } catch (Exception ignored) {}
                }
                if (p.end() != null) {
                    try { endDate = LocalDate.parse(p.end().substring(0, 10)); } catch (Exception ignored) {}
                }
            }

            UUID itemId = fhirMapper.parseUuidSafe(fhirMed.id(), UUID.randomUUID());
            PrescriptionItem item = new PrescriptionItem(
                    itemId,
                    prescriptionId,
                    medication.getId(),
                    doseValue,
                    doseUnit,
                    frequency,
                    route,
                    startDate,
                    endDate,
                    instructions
            );
            prescriptionItemRepository.save(item);
            medicationsCount++;
        }

        return new FhirImportResult(
                patient.getId(),
                patient.getPatientNumber(),
                patient.getName(),
                encountersCount,
                observationsCount,
                medicationsCount
        );
    }

    @Transactional(readOnly = true)
    public FhirBundle exportPatientBundle(UUID patientId, Clinician clinician) {
        Patient patient = patientRepository.findAssignedById(clinician.getId(), patientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Patient not found or not assigned"));

        List<BundleEntry> entries = new ArrayList<>();

        FhirPatient fhirPatient = fhirMapper.toFhirPatient(patient);
        entries.add(new BundleEntry("Patient/" + patient.getId(), objectMapper.valueToTree(fhirPatient)));

        List<Encounter> encounters = encounterRepository.findByPatientIdOrderByOccurredAtDesc(patientId);
        for (Encounter enc : encounters) {
            FhirEncounter fhirEnc = fhirMapper.toFhirEncounter(enc);
            entries.add(new BundleEntry("Encounter/" + enc.getId(), objectMapper.valueToTree(fhirEnc)));
        }

        List<Examination> examinations = examinationRepository.findByPatientIdOrderByPerformedAtDesc(patientId);
        if (!examinations.isEmpty()) {
            List<UUID> examIds = examinations.stream().map(Examination::getId).toList();
            List<ExaminationResult> results = examinationResultRepository.findByExaminationIdIn(examIds);
            Map<UUID, Examination> examMap = new HashMap<>();
            for (Examination e : examinations) {
                examMap.put(e.getId(), e);
            }

            for (ExaminationResult res : results) {
                Examination exam = examMap.get(res.getExaminationId());
                if (exam != null) {
                    FhirObservation fhirObs = fhirMapper.toFhirObservation(exam, res);
                    entries.add(new BundleEntry("Observation/" + res.getId(), objectMapper.valueToTree(fhirObs)));
                }
            }
        }

        List<Prescription> prescriptions = prescriptionRepository.findByPatientIdOrderByPrescribedAtDesc(patientId);
        if (!prescriptions.isEmpty()) {
            List<UUID> presIds = prescriptions.stream().map(Prescription::getId).toList();
            List<PrescriptionItem> items = prescriptionItemRepository.findByPrescriptionIdIn(presIds);
            Map<UUID, Prescription> presMap = new HashMap<>();
            for (Prescription p : prescriptions) {
                presMap.put(p.getId(), p);
            }

            Map<UUID, Medication> medMap = new HashMap<>();
            for (PrescriptionItem it : items) {
                medicationRepository.findById(it.getMedicationId()).ifPresent(m -> medMap.put(m.getId(), m));
            }

            for (PrescriptionItem it : items) {
                Prescription pres = presMap.get(it.getPrescriptionId());
                Medication med = medMap.get(it.getMedicationId());
                if (pres != null && med != null) {
                    FhirMedicationRequest fhirMed = fhirMapper.toFhirMedicationRequest(pres, it, med);
                    entries.add(new BundleEntry("MedicationRequest/" + it.getId(), objectMapper.valueToTree(fhirMed)));
                }
            }
        }

        return new FhirBundle(
                "Bundle",
                UUID.randomUUID().toString(),
                "collection",
                entries.size(),
                entries
        );
    }

    private void assignPatientToClinician(UUID clinicianId, UUID patientId) {
        jdbcClient.sql("""
                INSERT INTO clinician_patient_assignment (clinician_id, patient_id, assigned_at)
                VALUES (:clinicianId, :patientId, now())
                ON CONFLICT (clinician_id, patient_id) DO NOTHING
                """)
                .param("clinicianId", clinicianId)
                .param("patientId", patientId)
                .update();
    }
}
