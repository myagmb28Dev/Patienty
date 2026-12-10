package dev.patienty.examination;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExaminationRepository extends JpaRepository<Examination, UUID> {
    List<Examination> findByPatientIdOrderByPerformedAtDesc(UUID patientId);
}
