package vn.medischedule.pharmacy.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.medischedule.pharmacy.domain.DrugBatch;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface DrugBatchRepository extends JpaRepository<DrugBatch, Long> {
    List<DrugBatch> findByDrugIdOrderByExpiryDateAscIdAsc(Long drugId);
    Optional<DrugBatch> findByDrugIdAndBatchNo(Long drugId, String batchNo);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from DrugBatch b where b.id = :id")
    Optional<DrugBatch> lockById(@Param("id") Long id);

    @Query("select b from DrugBatch b where b.drug.id = :drugId and b.quantity > 0 and b.expiryDate >= :today order by b.expiryDate asc, b.id asc")
    List<DrugBatch> fefoAvailable(@Param("drugId") Long drugId, @Param("today") LocalDate today);

    @Query("select b from DrugBatch b where b.expiryDate < :today")
    List<DrugBatch> findExpired(@Param("today") LocalDate today);
}
