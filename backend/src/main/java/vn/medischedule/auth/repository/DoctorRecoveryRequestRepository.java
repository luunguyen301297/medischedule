package vn.medischedule.auth.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.medischedule.auth.domain.DoctorRecoveryRequest;

import java.util.List;

public interface DoctorRecoveryRequestRepository extends JpaRepository<DoctorRecoveryRequest, Long> {

    boolean existsByUserIdAndStatus(Long userId, DoctorRecoveryRequest.Status status);

    long countByStatus(DoctorRecoveryRequest.Status status);

    List<DoctorRecoveryRequest> findAllByOrderByCreatedAtDesc();

    List<DoctorRecoveryRequest> findByStatusOrderByCreatedAtDesc(DoctorRecoveryRequest.Status status);
}
