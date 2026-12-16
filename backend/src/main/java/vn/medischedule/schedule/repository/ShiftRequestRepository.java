package vn.medischedule.schedule.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.medischedule.schedule.domain.ShiftRequest;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ShiftRequestRepository extends JpaRepository<ShiftRequest, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ShiftRequest r where r.id = :id")
    Optional<ShiftRequest> lockById(@Param("id") Long id);

    boolean existsByDoctorIdAndWorkDateAndWorkShiftIdAndStatus(
            Long doctorId, LocalDate workDate, Long workShiftId, ShiftRequest.Status status);

    List<ShiftRequest> findByDoctorIdOrderByCreatedAtDesc(Long doctorId);

    List<ShiftRequest> findByDoctorIdAndWorkDateBetweenOrderByCreatedAtDesc(
            Long doctorId, LocalDate from, LocalDate to);

    List<ShiftRequest> findByTypeAndStatusOrderByWorkDateAscCreatedAtAsc(
            ShiftRequest.Type type, ShiftRequest.Status status);

    List<ShiftRequest> findByTypeOrderByCreatedAtDesc(ShiftRequest.Type type);

    List<ShiftRequest> findByStatusOrderByCreatedAtDesc(ShiftRequest.Status status);

    List<ShiftRequest> findAllByOrderByCreatedAtDesc();

    boolean existsByDoctorIdAndWorkDateAndWorkShiftIdAndTypeAndStatusIn(
            Long doctorId, LocalDate workDate, Long workShiftId, ShiftRequest.Type type,
            Collection<ShiftRequest.Status> statuses);

    List<ShiftRequest> findTop100ByOrderByCreatedAtDesc();

    List<ShiftRequest> findTop30ByDoctorIdOrderByCreatedAtDesc(Long doctorId);

    long countByTypeAndStatus(ShiftRequest.Type type, ShiftRequest.Status status);

    @Query("""
            select r.doctorId from ShiftRequest r
            where r.workDate = :date
              and r.workShiftId = :workShiftId
              and r.type = vn.medischedule.schedule.domain.ShiftRequest.Type.UNAVAILABLE
              and r.status in :statuses
            """)
    List<Long> findUnavailableDoctorStaffIds(@Param("date") LocalDate date,
                                             @Param("workShiftId") Long workShiftId,
                                             @Param("statuses") Collection<ShiftRequest.Status> statuses);
}
