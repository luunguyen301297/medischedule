package vn.medischedule.pharmacy.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.medischedule.pharmacy.domain.Prescription;

import java.util.Optional;

public interface PrescriptionRepository extends JpaRepository<Prescription, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Prescription p where p.id = :id")
    Optional<Prescription> lockById(@Param("id") Long id);
}
