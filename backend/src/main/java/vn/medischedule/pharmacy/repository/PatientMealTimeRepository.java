package vn.medischedule.pharmacy.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.medischedule.pharmacy.domain.PatientMealTime;

public interface PatientMealTimeRepository extends JpaRepository<PatientMealTime, Long> {}
