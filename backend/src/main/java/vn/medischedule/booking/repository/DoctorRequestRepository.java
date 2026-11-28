package vn.medischedule.booking.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.medischedule.booking.domain.DoctorRequest;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface DoctorRequestRepository extends JpaRepository<DoctorRequest, Long> {

    long countByPhoneAndStatus(String phone, DoctorRequest.Status status);

    boolean existsByPhoneAndDoctorUserIdAndRequestedDateAndWorkShiftIdAndStatus(
            String phone, Long doctorUserId, LocalDate requestedDate, Long workShiftId, DoctorRequest.Status status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from DoctorRequest r where r.id = :id")
    Optional<DoctorRequest> lockById(@Param("id") Long id);

    /** Tổng số yêu cầu Chờ xếp ca từ hôm nay trở đi cho huy hiệu Tab 3 (AC-01). */
    @Query("select count(r) from DoctorRequest r where r.status = vn.medischedule.booking.domain.DoctorRequest.Status.PENDING and r.requestedDate >= :today")
    long countPendingFrom(@Param("today") LocalDate today);

    /** Khóa theo SĐT tới hết transaction: đếm + ghi không đua giữa hai request cùng SĐT. */
    @Query(value = "SELECT CAST(pg_advisory_xact_lock(hashtext(:phone)) AS text)", nativeQuery = true)
    String lockPhone(String phone);

    String STAFF_SELECT = """
            SELECT r.id AS "id", r.doctor_user_id AS "doctorUserId", COALESCE(st.full_name, u.full_name) AS "doctorName",
                   sp.id AS "specialtyId", sp.name AS "specialtyName",
                   to_char(r.requested_date, 'YYYY-MM-DD') AS "requestedDate",
                   r.work_shift_id AS "workShiftId", ws.name AS "workShiftName",
                   to_char(ws.start_time, 'HH24:MI') AS "workShiftStart",
                   to_char(ws.end_time, 'HH24:MI') AS "workShiftEnd",
                   r.full_name AS "fullName", r.phone AS "phone", r.symptoms AS "symptoms",
                   r.status AS "status", r.reject_reason AS "rejectReason",
                   r.appointment_id AS "appointmentId", a.booking_code AS "bookingCode",
                   r.handled_at AS "handledAt", r.created_at AS "createdAt"
            """;

    String STAFF_FROM = """
            FROM doctor_request r
            JOIN users u ON u.id = r.doctor_user_id
            LEFT JOIN staff st ON st.user_id = r.doctor_user_id
            LEFT JOIN specialty sp ON sp.id = st.specialty_id
            JOIN work_shift ws ON ws.id = r.work_shift_id
            LEFT JOIN appointment a ON a.id = r.appointment_id
            """;

    String STAFF_FILTER = """
            WHERE (:status = '' OR r.status = :status)
              AND (:q = '' OR r.full_name ILIKE :qLike ESCAPE '\\' OR r.phone LIKE :qPrefix
                   OR COALESCE(st.full_name, u.full_name) ILIKE :qLike ESCAPE '\\')
            """;

    @Query(value = STAFF_SELECT + STAFF_FROM + STAFF_FILTER
            + " ORDER BY CASE WHEN r.status = 'PENDING' THEN 0 ELSE 1 END, r.requested_date ASC, r.created_at DESC"
            + " LIMIT :limit OFFSET :offset", nativeQuery = true)
    List<StaffDoctorRequestView> searchForStaff(@Param("status") String status, @Param("q") String q,
                                                @Param("qLike") String qLike, @Param("qPrefix") String qPrefix,
                                                @Param("limit") int limit, @Param("offset") long offset);

    @Query(value = "SELECT count(*) " + STAFF_FROM + STAFF_FILTER, nativeQuery = true)
    long countForStaff(@Param("status") String status, @Param("q") String q,
                       @Param("qLike") String qLike, @Param("qPrefix") String qPrefix);

    @Query(value = STAFF_SELECT + STAFF_FROM + " WHERE r.id = :id", nativeQuery = true)
    Optional<StaffDoctorRequestView> findStaffRow(@Param("id") Long id);

    interface StaffDoctorRequestView {
        Long getId();
        Long getDoctorUserId();
        String getDoctorName();
        Long getSpecialtyId();
        String getSpecialtyName();
        String getRequestedDate();
        Long getWorkShiftId();
        String getWorkShiftName();
        String getWorkShiftStart();
        String getWorkShiftEnd();
        String getFullName();
        String getPhone();
        String getSymptoms();
        String getStatus();
        String getRejectReason();
        Long getAppointmentId();
        String getBookingCode();
        Instant getHandledAt();
        Instant getCreatedAt();
    }
}
