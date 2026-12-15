package vn.medischedule.commission.repository;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.medischedule.commission.domain.DoctorCommission;

import java.time.LocalDate;
import java.util.Optional;

public interface DoctorCommissionRepository extends JpaRepository<DoctorCommission, Long> {

    @EntityGraph(attributePaths = "policy")
    Optional<DoctorCommission> findByDoctorIdAndMonth(Long doctorId, LocalDate month);
}
