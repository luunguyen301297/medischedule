package vn.medischedule.commission.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.medischedule.commission.domain.CommissionPolicy;

import java.time.LocalDate;
import java.util.Optional;

public interface CommissionPolicyRepository extends JpaRepository<CommissionPolicy, Long> {

    Optional<CommissionPolicy> findFirstByEffectiveFromLessThanEqualOrderByEffectiveFromDesc(LocalDate date);

    Optional<CommissionPolicy> findFirstByOrderByEffectiveFromAsc();
}
