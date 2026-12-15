package vn.medischedule.aftercare.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.medischedule.aftercare.domain.CarePlan;

import java.util.List;

public interface CarePlanRepository extends JpaRepository<CarePlan, Long> {

    List<CarePlan> findByPatientIdOrderByCreatedAtDesc(Long patientId);

    List<CarePlan> findByDoctorIdOrderByCreatedAtDesc(Long doctorId);

    List<CarePlan> findByDoctorIdAndStatusOrderByCreatedAtDesc(Long doctorId, CarePlan.Status status);
}
