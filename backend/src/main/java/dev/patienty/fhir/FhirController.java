package dev.patienty.fhir;

import dev.patienty.auth.Clinician;
import dev.patienty.auth.CurrentClinicianService;
import dev.patienty.fhir.FhirDtos.FhirBundle;
import dev.patienty.fhir.FhirDtos.FhirImportResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@Tag(name = "FHIR Adapter", description = "HL7 FHIR R4 standard data import and export")
public class FhirController {

    private final FhirService fhirService;
    private final CurrentClinicianService currentClinicianService;

    public FhirController(FhirService fhirService, CurrentClinicianService currentClinicianService) {
        this.fhirService = fhirService;
        this.currentClinicianService = currentClinicianService;
    }

    @PostMapping(value = "/api/v1/fhir/bundle", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Import HL7 FHIR R4 Bundle", description = "Import patient, encounter, observation, and medication resources from a FHIR Bundle")
    public ResponseEntity<FhirImportResult> importBundle(@RequestBody String rawJson) {
        Clinician clinician = currentClinicianService.requireCurrent();
        FhirImportResult result = fhirService.importBundle(rawJson, clinician);
        return ResponseEntity.status(HttpStatus.CREATED).body(result);
    }

    @GetMapping(value = "/api/v1/patients/{patientId}/fhir", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Export patient records as HL7 FHIR R4 Bundle", description = "Export all clinical history of the patient as a standard FHIR R4 Bundle")
    public ResponseEntity<FhirBundle> exportPatientFhir(@PathVariable("patientId") UUID patientId) {
        Clinician clinician = currentClinicianService.requireCurrent();
        FhirBundle bundle = fhirService.exportPatientBundle(patientId, clinician);
        return ResponseEntity.ok(bundle);
    }
}
