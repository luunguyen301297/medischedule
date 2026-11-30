package vn.medischedule.aftercare.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.medischedule.aftercare.domain.Feedback;

import java.util.List;

public interface FeedbackRepository extends JpaRepository<Feedback, Long> {

    boolean existsByAppointmentId(Long appointmentId);

    List<Feedback> findByPatientIdOrderByCreatedAtDesc(Long patientId);
}
