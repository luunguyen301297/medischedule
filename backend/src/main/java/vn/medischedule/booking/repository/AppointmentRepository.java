package vn.medischedule.booking.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.medischedule.booking.domain.Appointment;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

    boolean existsByBookingCode(String bookingCode);

    /** Số lịch Đã đặt của SĐT người đặt trong đúng một ngày khám (giới hạn theo ngày). */
    @Query("""
            select count(a) from Appointment a
            where a.bookerPhone = :phone
              and a.status = vn.medischedule.booking.domain.Appointment.Status.BOOKED
              and a.visitDate = :date
            """)
    long countPendingOn(@Param("phone") String phone, @Param("date") LocalDate date);

    /** Như {@link #countPendingOn} nhưng không tính lịch excludeId (lịch đang được đổi). */
    @Query("""
            select count(a) from Appointment a
            where a.bookerPhone = :phone
              and a.status = vn.medischedule.booking.domain.Appointment.Status.BOOKED
              and a.visitDate = :date
              and a.id <> :excludeId
            """)
    long countPendingOnExcluding(@Param("phone") String phone, @Param("date") LocalDate date,
                                 @Param("excludeId") Long excludeId);

    long countByShiftIdAndStatusNot(Long shiftId, Appointment.Status status);

    /** Đếm các lịch hẹn chiếm ô giờ trong ca (loại trừ đã hủy, không đến và khách vãng lai — TL Action Item #5). */
    @Query("""
            select count(a) from Appointment a
            where a.shiftId = :shiftId
              and a.status not in (vn.medischedule.booking.domain.Appointment.Status.CANCELLED,
                                   vn.medischedule.booking.domain.Appointment.Status.NO_SHOW)
              and a.channel <> vn.medischedule.booking.domain.Appointment.Channel.WALK_IN
            """)
    long countScheduledInShift(@Param("shiftId") Long shiftId);

    /** Số thứ tự lớn nhất đã cấp trong một ca khám (0 nếu chưa có ai check-in). Gọi sau khi đã khóa dòng shift. */
    @Query("select coalesce(max(a.queueNumber), 0) from Appointment a where a.shiftId = :shiftId")
    int maxQueueNumber(@Param("shiftId") Long shiftId);

    /** Đếm số bệnh nhân đang chờ hoặc đang khám trong ca để đẩy khung giờ dự kiến cho khách tiếp theo. */
    @Query("""
            select count(a) from Appointment a
            where a.shiftId = :shiftId
              and a.status in (vn.medischedule.booking.domain.Appointment.Status.CHECKED_IN,
                               vn.medischedule.booking.domain.Appointment.Status.IN_PROGRESS)
            """)
    long countInQueueInShift(@Param("shiftId") Long shiftId);

    /** Các mốc start_at đang có trong ca (trừ lịch đã hủy) để tránh trùng slot khi cấp giờ dự kiến. */
    @Query("""
            select a.startAt from Appointment a
            where a.shiftId = :shiftId
              and a.startAt is not null
              and a.status <> vn.medischedule.booking.domain.Appointment.Status.CANCELLED
            """)
    List<OffsetDateTime> findActiveStartAtInShift(@Param("shiftId") Long shiftId);

    /** Giờ đã có lịch (chưa hủy, không tính walk-in) của bác sĩ trong khoảng. */
    @Query("""
            select a.startAt from Appointment a
            where a.doctorId = :doctorId and a.startAt >= :from and a.startAt < :to
              and a.status <> vn.medischedule.booking.domain.Appointment.Status.CANCELLED
              and a.channel <> vn.medischedule.booking.domain.Appointment.Channel.WALK_IN
            """)
    List<OffsetDateTime> findTakenStartAt(@Param("doctorId") Long doctorId, @Param("from") OffsetDateTime from,
                                          @Param("to") OffsetDateTime to);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Appointment a where a.id = :id")
    Optional<Appointment> lockById(@Param("id") Long id);

    boolean existsByDoctorIdAndStatus(Long doctorId, Appointment.Status status);

    boolean existsByDoctorIdAndPatientIdAndStatus(Long doctorId, Long patientId, Appointment.Status status);

    @Query(value = """
            SELECT EXISTS (SELECT 1 FROM medical_record mr WHERE mr.appointment_id = :id AND mr.signed_at IS NOT NULL)
                OR EXISTS (SELECT 1 FROM prescription rx WHERE rx.appointment_id = :id AND rx.status <> 'DRAFT')
            """, nativeQuery = true)
    boolean hasLockedClinicalDocuments(@Param("id") Long id);

    @Query("""
            select a.doctorId as doctorId, a.startAt as startAt from Appointment a
            where a.doctorId in :doctorIds and a.startAt >= :from and a.startAt < :to
              and a.status <> vn.medischedule.booking.domain.Appointment.Status.CANCELLED
              and a.channel <> vn.medischedule.booking.domain.Appointment.Channel.WALK_IN
            """)
    List<DoctorTakenSlotView> findTakenStartAtForDoctors(@Param("doctorIds") java.util.Collection<Long> doctorIds,
                                                         @Param("from") OffsetDateTime from,
                                                         @Param("to") OffsetDateTime to);

    interface DoctorTakenSlotView {
        Long getDoctorId();
        OffsetDateTime getStartAt();
    }

    Optional<Appointment> findFirstByDoctorIdAndVisitDateAndStatusOrderByQueueNumberAscIdAsc(
            Long doctorId, LocalDate visitDate, Appointment.Status status);

    Optional<Appointment> findFirstByDoctorIdAndVisitDateAndWorkShiftIdAndStatusOrderByQueueNumberAscIdAsc(
            Long doctorId, LocalDate visitDate, Long workShiftId, Appointment.Status status);

    @Query("""
            select a.id from Appointment a
            where a.patientId = :patientId
              and a.status = vn.medischedule.booking.domain.Appointment.Status.DONE
            order by a.visitDate desc, a.id desc
            """)
    List<Long> findDoneIdsByPatientIdOrderByVisitDateDescIdDesc(@Param("patientId") Long patientId);

    /** Khóa theo SĐT người đặt tới hết transaction: đếm lịch chờ + ghi không đua. Khóa riêng với doctor_request. */
    @Query(value = "SELECT CAST(pg_advisory_xact_lock(hashtext('appointment:' || :phone)) AS text)", nativeQuery = true)
    String lockPhone(@Param("phone") String phone);

    // ---------- Read-model danh sách ----------
    // Lịch chưa xếp bác sĩ không có ca khám / bác sĩ / phòng nên các bảng đó LEFT JOIN.
    // Ngoại lệ có chủ đích với quy tắc "không gọi chéo repository": chỉ ĐỌC, join bảng của module patient / clinic /
    // schedule / auth để lọc, tìm và phân trang trong một query. Mọi thao tác ghi vẫn đi qua service module sở hữu.
    // Tham số rỗng dùng giá trị canh (0, '') thay vì NULL để Postgres suy được kiểu tham số.

    String ROW_SELECT = """
            SELECT a.id AS "id", a.booking_code AS "bookingCode", a.start_at AS "startAt",
                   a.start_at + make_interval(mins => sh.slot_minutes) AS "endAt", a.status AS "status",
                   a.channel AS "channel", p.id AS "patientId", p.patient_code AS "patientCode",
                   COALESCE(p.full_name, a.patient_name) AS "patientName", a.booker_phone AS "phone",
                   p.allergy_note AS "allergyNote", st.user_id AS "doctorUserId", st.full_name AS "doctorName",
                   COALESCE(sp.id, asp.id) AS "specialtyId", COALESCE(sp.name, asp.name) AS "specialtyName",
                   r.name AS "roomName", a.queue_number AS "queueNumber", a.checked_in_at AS "checkedInAt",
                   cu.full_name AS "createdByName", a.cancel_reason AS "cancelReason", a.created_at AS "createdAt",
                   to_char(a.visit_date, 'YYYY-MM-DD') AS "visitDate", a.work_shift_id AS "workShiftId",
                   ws.name AS "workShiftName", to_char(ws.start_time, 'HH24:MI') AS "workShiftStart",
                   to_char(ws.end_time, 'HH24:MI') AS "workShiftEnd", a.is_designated AS "designated",
                   a.symptoms AS "symptoms", a.reschedule_count AS "rescheduleCount",
                   a.confirmed_at AS "confirmedAt", cbu.full_name AS "confirmedByName",
                   a.confirm_note AS "confirmNote"
            """;

    String ROW_FROM = """
            FROM appointment a
            LEFT JOIN patient p ON p.id = a.patient_id
            LEFT JOIN shift sh ON sh.id = a.shift_id
            LEFT JOIN staff st ON st.id = a.doctor_id
            LEFT JOIN room r ON r.id = sh.room_id
            LEFT JOIN specialty sp ON sp.id = r.specialty_id
            LEFT JOIN specialty asp ON asp.id = a.specialty_id
            LEFT JOIN work_shift ws ON ws.id = a.work_shift_id
            LEFT JOIN users cu ON cu.id = a.created_by_user_id
            LEFT JOIN users cbu ON cbu.id = a.confirmed_by_user_id
            """;

    String ROW_FILTER = """
            WHERE a.visit_date BETWEEN :from AND :to
              AND (:doctorUserId = 0 OR st.user_id = :doctorUserId)
              AND (:status = '' OR a.status = :status)
              AND (:confirmFilter = 'ALL'
                   OR (:confirmFilter = 'UNCONFIRMED' AND a.status = 'BOOKED' AND a.confirmed_at IS NULL)
                   OR (:confirmFilter = 'CONFIRMED' AND a.confirmed_at IS NOT NULL))
              AND (:q = '' OR COALESCE(p.full_name, a.patient_name) ILIKE :qLike ESCAPE '\\' OR a.booker_phone LIKE :qPrefix
                   OR p.phone LIKE :qPrefix OR a.booking_code = :qCode)
            """;

    String ROW_FILTER_BY_SHIFT = ROW_FILTER + "  AND (:workShiftId = 0 OR a.work_shift_id = :workShiftId)\n";

    @Query(value = ROW_SELECT + ROW_FROM + ROW_FILTER + " ORDER BY a.visit_date, ws.start_time NULLS LAST, a.start_at NULLS LAST, a.id"
            + " LIMIT :limit OFFSET :offset",
            nativeQuery = true)
    List<AppointmentRowView> searchRows(@Param("from") LocalDate from, @Param("to") LocalDate to,
                                        @Param("doctorUserId") long doctorUserId, @Param("status") String status,
                                        @Param("confirmFilter") String confirmFilter,
                                        @Param("q") String q, @Param("qLike") String qLike,
                                        @Param("qPrefix") String qPrefix, @Param("qCode") String qCode,
                                        @Param("limit") int limit, @Param("offset") long offset);

    default List<AppointmentRowView> searchRows(LocalDate from, LocalDate to, long doctorUserId, String status,
                                                String q, String qLike, String qPrefix, String qCode,
                                                int limit, long offset) {
        return searchRows(from, to, doctorUserId, status, "ALL", q, qLike, qPrefix, qCode, limit, offset);
    }

    @Query(value = "SELECT count(*) " + ROW_FROM + ROW_FILTER, nativeQuery = true)
    long countRows(@Param("from") LocalDate from, @Param("to") LocalDate to,
                   @Param("doctorUserId") long doctorUserId, @Param("status") String status,
                   @Param("confirmFilter") String confirmFilter,
                   @Param("q") String q, @Param("qLike") String qLike, @Param("qPrefix") String qPrefix,
                   @Param("qCode") String qCode);

    default long countRows(LocalDate from, LocalDate to, long doctorUserId, String status, String q,
                           String qLike, String qPrefix, String qCode) {
        return countRows(from, to, doctorUserId, status, "ALL", q, qLike, qPrefix, qCode);
    }

    @Query(value = ROW_SELECT + ROW_FROM + ROW_FILTER_BY_SHIFT
            + " ORDER BY a.visit_date, ws.start_time NULLS LAST, a.start_at NULLS LAST, a.id"
            + " LIMIT :limit OFFSET :offset",
            nativeQuery = true)
    List<AppointmentRowView> searchRowsByShift(@Param("from") LocalDate from, @Param("to") LocalDate to,
                                               @Param("workShiftId") long workShiftId,
                                               @Param("doctorUserId") long doctorUserId, @Param("status") String status,
                                               @Param("confirmFilter") String confirmFilter,
                                               @Param("q") String q, @Param("qLike") String qLike,
                                               @Param("qPrefix") String qPrefix, @Param("qCode") String qCode,
                                               @Param("limit") int limit, @Param("offset") long offset);

    default List<AppointmentRowView> searchRowsByShift(LocalDate from, LocalDate to, long workShiftId,
                                                       long doctorUserId, String status, String q, String qLike,
                                                       String qPrefix, String qCode, int limit, long offset) {
        return searchRowsByShift(from, to, workShiftId, doctorUserId, status, "ALL", q, qLike, qPrefix, qCode, limit, offset);
    }

    @Query(value = "SELECT count(*) " + ROW_FROM + ROW_FILTER_BY_SHIFT, nativeQuery = true)
    long countRowsByShift(@Param("from") LocalDate from, @Param("to") LocalDate to,
                          @Param("workShiftId") long workShiftId,
                          @Param("doctorUserId") long doctorUserId, @Param("status") String status,
                          @Param("confirmFilter") String confirmFilter,
                          @Param("q") String q, @Param("qLike") String qLike, @Param("qPrefix") String qPrefix,
                          @Param("qCode") String qCode);

    default long countRowsByShift(LocalDate from, LocalDate to, long workShiftId, long doctorUserId, String status,
                                  String q, String qLike, String qPrefix, String qCode) {
        return countRowsByShift(from, to, workShiftId, doctorUserId, status, "ALL", q, qLike, qPrefix, qCode);
    }

    @Query(value = ROW_SELECT + ROW_FROM + " WHERE a.id = :id", nativeQuery = true)
    Optional<AppointmentRowView> findRow(@Param("id") Long id);

    @Query(value = ROW_SELECT + ROW_FROM + """
             WHERE a.patient_id = :patientId
             ORDER BY a.visit_date DESC, a.id DESC
             LIMIT :limit OFFSET :offset
            """, nativeQuery = true)
    List<AppointmentRowView> searchRowsByPatient(@Param("patientId") Long patientId,
                                                 @Param("limit") int limit,
                                                 @Param("offset") long offset);

    @Query(value = "SELECT count(*) " + ROW_FROM + " WHERE a.patient_id = :patientId", nativeQuery = true)
    long countRowsByPatient(@Param("patientId") Long patientId);

    /** Các lượt đang chờ (CHECKED_IN) đã có STT trong một ca, sắp theo STT tăng dần để điều phối thủ công. */
    @Query("SELECT a FROM Appointment a WHERE a.shiftId = :shiftId AND a.status = 'CHECKED_IN' AND a.queueNumber IS NOT NULL ORDER BY a.queueNumber ASC, a.id ASC")
    List<Appointment> findCheckedInByShiftOrderByQueue(@Param("shiftId") Long shiftId);

    /** Tạm xóa queue_number của nhóm cần dịch chuyển trước khi ghi STT mới để tránh đụng unique index uq_appointment_shift_queue. */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("UPDATE Appointment a SET a.queueNumber = NULL WHERE a.id IN :ids")
    void clearQueueNumbers(@Param("ids") List<Long> ids);

    @Query(value = """
            SELECT a.id AS "appointmentId", a.booking_code AS "bookingCode", a.queue_number AS "queueNumber",
                   p.id AS "patientId", p.patient_code AS "patientCode", p.full_name AS "patientName",
                   a.booker_phone AS "phone", p.allergy_note AS "allergyNote", a.channel AS "channel",
                   a.is_designated AS "designated", a.start_at AS "startAt", a.checked_in_at AS "checkedInAt",
                   a.status AS "status", st.user_id AS "doctorUserId", st.full_name AS "doctorName",
                   sp.id AS "specialtyId", sp.name AS "specialtyName", r.name AS "roomName",
                   ws.id AS "workShiftId", ws.name AS "workShiftName",
                   to_char(ws.start_time, 'HH24:MI') AS "workShiftStart",
                   to_char(ws.end_time, 'HH24:MI') AS "workShiftEnd",
                   a.symptoms AS "symptoms",
                   a.call_count AS "callCount", a.last_called_at AS "lastCalledAt"
            FROM appointment a
            JOIN patient p ON p.id = a.patient_id
            JOIN shift sh ON sh.id = a.shift_id
            JOIN staff st ON st.id = a.doctor_id
            JOIN room r ON r.id = sh.room_id
            LEFT JOIN specialty sp ON sp.id = r.specialty_id
            LEFT JOIN work_shift ws ON ws.id = a.work_shift_id
            WHERE a.visit_date = :date
              AND (a.status IN ('CHECKED_IN', 'IN_PROGRESS', 'DONE')
                   OR (a.status = 'NO_SHOW' AND a.queue_number IS NOT NULL))
              AND (:workShiftId = 0 OR a.work_shift_id = :workShiftId)
              AND (:specialtyId = 0 OR sp.id = :specialtyId)
            ORDER BY ws.start_time NULLS LAST,
                     st.full_name,
                     CASE a.status
                         WHEN 'IN_PROGRESS' THEN 0
                         WHEN 'CHECKED_IN' THEN 1
                         WHEN 'DONE' THEN 2
                         ELSE 3
                     END,
                     a.queue_number NULLS LAST,
                     a.id
            """, nativeQuery = true)
    List<QueueRowView> findQueueRows(@Param("date") LocalDate date, @Param("workShiftId") long workShiftId,
                                     @Param("specialtyId") long specialtyId);

    @Query(value = """
            SELECT st.user_id AS "doctorUserId",
                   COUNT(*) FILTER (WHERE a.status = 'CHECKED_IN') AS "waitingCount",
                   COUNT(*) FILTER (WHERE a.status = 'IN_PROGRESS') AS "inProgressCount",
                   COUNT(*) FILTER (WHERE a.status = 'DONE') AS "doneCount",
                   COUNT(*) FILTER (WHERE a.status NOT IN ('CANCELLED', 'NO_SHOW')) AS "activeTotal"
            FROM appointment a
            JOIN staff st ON st.id = a.doctor_id
            WHERE a.visit_date = :date AND a.work_shift_id = :workShiftId
            GROUP BY st.user_id
            """, nativeQuery = true)
    List<DoctorShiftCountView> findDoctorShiftCounts(@Param("date") LocalDate date, @Param("workShiftId") Long workShiftId);

    // ---------- Read-model "Lịch hẹn của tôi" (khu bệnh nhân) ----------
    // Cùng ngoại lệ chỉ-ĐỌC như trên; has_record đọc bảng medical_record (module emr) để booking không phải gọi emr.
    // Phạm vi viết bằng IN (subquery) OR booked_by để Postgres dùng idx_appointment_patient + idx_appointment_booked_by
    // (BitmapOr) thay vì quét cả bảng (TL Action Item 1).

    String MY_SELECT = """
            SELECT a.id AS "id", a.booking_code AS "bookingCode", to_char(a.visit_date, 'YYYY-MM-DD') AS "visitDate",
                   ws.name AS "workShiftName", to_char(ws.start_time, 'HH24:MI') AS "workShiftStart",
                   to_char(ws.end_time, 'HH24:MI') AS "workShiftEnd", a.start_at AS "startAt", a.status AS "status",
                   a.channel AS "channel", a.is_designated AS "designated", a.designation_fee AS "designationFee",
                   st.full_name AS "doctorName", COALESCE(sp.name, asp.name) AS "specialtyName", r.name AS "roomName",
                   a.queue_number AS "queueNumber", a.checked_in_at AS "checkedInAt", a.symptoms AS "symptoms",
                   a.cancel_reason AS "cancelReason", a.cancelled_at AS "cancelledAt", a.created_at AS "createdAt",
                   a.reschedule_count AS "rescheduleCount", a.work_shift_id AS "workShiftId",
                   a.confirmed_at AS "confirmedAt", a.confirm_note AS "confirmNote",
                   COALESCE(sp.id, asp.id) AS "specialtyId", st.user_id AS "doctorUserId",
                   p.id AS "patientId", COALESCE(p.full_name, a.patient_name) AS "patientName",
                   COALESCE(p.owner_user_id = :userId, FALSE) AS "owned",
                   EXISTS (SELECT 1 FROM medical_record mr
                           WHERE mr.appointment_id = a.id AND mr.signed_at IS NOT NULL) AS "hasRecord"
            FROM appointment a
            LEFT JOIN patient p ON p.id = a.patient_id
            LEFT JOIN shift sh ON sh.id = a.shift_id
            LEFT JOIN staff st ON st.id = a.doctor_id
            LEFT JOIN room r ON r.id = sh.room_id
            LEFT JOIN specialty sp ON sp.id = r.specialty_id
            LEFT JOIN specialty asp ON asp.id = a.specialty_id
            LEFT JOIN work_shift ws ON ws.id = a.work_shift_id
            """;

    String MY_SCOPE = """
            (a.patient_id IN (SELECT id FROM patient WHERE owner_user_id = :userId) OR a.booked_by_user_id = :userId)
            """;

    /** Lịch của hồ sơ thuộc tài khoản + lịch tài khoản đặt trên web; lịch đã qua / đã hủy chỉ lấy từ ngày since. */
    @Query(value = MY_SELECT + " WHERE " + MY_SCOPE + """
              AND (a.status IN ('BOOKED', 'CHECKED_IN', 'IN_PROGRESS') OR a.visit_date >= :since)
            ORDER BY a.visit_date DESC, ws.start_time NULLS LAST, a.start_at NULLS LAST, a.id
            """, nativeQuery = true)
    List<MyAppointmentView> findMyRows(@Param("userId") Long userId, @Param("since") LocalDate since);

    @Query(value = MY_SELECT + " WHERE a.id = :id AND " + MY_SCOPE, nativeQuery = true)
    Optional<MyAppointmentView> findMyRow(@Param("userId") Long userId, @Param("id") Long id);

    /** Lịch Đã đặt của hồ sơ vào đúng ngày (mã lịch tái khám — AC-34). */
    Optional<Appointment> findFirstByPatientIdAndVisitDateAndStatusOrderByIdAsc(Long patientId, LocalDate visitDate,
                                                                                 Appointment.Status status);

    interface MyAppointmentView {
        Long getId();
        String getBookingCode();
        String getVisitDate();
        String getWorkShiftName();
        String getWorkShiftStart();
        String getWorkShiftEnd();
        Instant getStartAt();
        String getStatus();
        String getChannel();
        Boolean getDesignated();
        BigDecimal getDesignationFee();
        String getDoctorName();
        String getSpecialtyName();
        String getRoomName();
        Short getQueueNumber();
        Instant getCheckedInAt();
        String getSymptoms();
        String getCancelReason();
        Instant getCancelledAt();
        Instant getCreatedAt();
        Long getPatientId();
        String getPatientName();
        Boolean getOwned();
        Boolean getHasRecord();
        Short getRescheduleCount();
        Long getWorkShiftId();
        Long getSpecialtyId();
        Long getDoctorUserId();
        Instant getConfirmedAt();
        String getConfirmNote();
    }

    /** Projection của read-model; tên getter khớp alias trong ROW_SELECT. timestamptz của native query về Instant. */
    interface AppointmentRowView {
        Long getId();
        String getBookingCode();
        Instant getStartAt();
        Instant getEndAt();
        String getStatus();
        String getChannel();
        Long getPatientId();
        String getPatientCode();
        String getPatientName();
        String getPhone();
        String getAllergyNote();
        Long getDoctorUserId();
        String getDoctorName();
        Long getSpecialtyId();
        String getSpecialtyName();
        String getRoomName();
        Short getQueueNumber();
        Instant getCheckedInAt();
        String getCreatedByName();
        String getCancelReason();
        Instant getCreatedAt();
        String getVisitDate();
        Long getWorkShiftId();
        String getWorkShiftName();
        String getWorkShiftStart();
        String getWorkShiftEnd();
        Boolean getDesignated();
        String getSymptoms();
        Short getRescheduleCount();
        Instant getConfirmedAt();
        String getConfirmedByName();
        String getConfirmNote();
    }

    interface QueueRowView {
        Long getAppointmentId();
        String getBookingCode();
        Short getQueueNumber();
        Long getPatientId();
        String getPatientCode();
        String getPatientName();
        String getPhone();
        String getAllergyNote();
        String getChannel();
        Boolean getDesignated();
        Instant getStartAt();
        Instant getCheckedInAt();
        String getStatus();
        Long getDoctorUserId();
        String getDoctorName();
        Long getSpecialtyId();
        String getSpecialtyName();
        String getRoomName();
        Long getWorkShiftId();
        String getWorkShiftName();
        String getWorkShiftStart();
        String getWorkShiftEnd();
        String getSymptoms();
        Short getCallCount();
        Instant getLastCalledAt();
    }

    @Query(value = """
            SELECT a.id AS "appointmentId", a.booking_code AS "bookingCode",
                   to_char(a.visit_date, 'YYYY-MM-DD') AS "visitDate",
                   a.queue_number AS "queueNumber",
                   p.id AS "patientId", p.patient_code AS "patientCode", p.full_name AS "patientName",
                   a.booker_phone AS "phone", p.allergy_note AS "allergyNote", a.channel AS "channel",
                   a.is_designated AS "designated", a.start_at AS "startAt", a.checked_in_at AS "checkedInAt",
                   a.started_at AS "startedAt", a.finished_at AS "finishedAt",
                   a.call_count AS "callCount", a.last_called_at AS "lastCalledAt",
                   a.status AS "status", a.symptoms AS "symptoms",
                   ws.id AS "workShiftId", ws.name AS "workShiftName",
                   to_char(ws.start_time, 'HH24:MI') AS "workShiftStart",
                   to_char(ws.end_time, 'HH24:MI') AS "workShiftEnd",
                   r.name AS "roomName", sp.id AS "specialtyId", sp.name AS "specialtyName",
                   (EXISTS (SELECT 1 FROM medical_record mr
                            WHERE mr.appointment_id = a.id AND mr.signed_at IS NOT NULL)
                    OR EXISTS (SELECT 1 FROM prescription rx
                               WHERE rx.appointment_id = a.id AND rx.status <> 'DRAFT')) AS "hasSignedRecord"
            FROM appointment a
            JOIN patient p ON p.id = a.patient_id
            JOIN shift sh ON sh.id = a.shift_id
            JOIN room r ON r.id = sh.room_id
            LEFT JOIN specialty sp ON sp.id = r.specialty_id
            LEFT JOIN work_shift ws ON ws.id = a.work_shift_id
            WHERE a.doctor_id = :doctorStaffId
              AND (
                  (a.visit_date = :date
                   AND a.status IN ('CHECKED_IN', 'IN_PROGRESS', 'DONE', 'NO_SHOW')
                   AND (:workShiftId = 0 OR a.work_shift_id = :workShiftId))
                  OR (a.visit_date < :date AND a.status = 'IN_PROGRESS')
              )
            ORDER BY CASE a.status
                         WHEN 'IN_PROGRESS' THEN 0
                         WHEN 'CHECKED_IN' THEN 1
                         WHEN 'DONE' THEN 2
                         ELSE 3
                     END,
                     a.visit_date,
                     a.queue_number NULLS LAST,
                     a.id
            """, nativeQuery = true)
    List<DoctorQueueRowView> findDoctorQueueRows(@Param("date") LocalDate date,
                                                 @Param("doctorStaffId") Long doctorStaffId,
                                                 @Param("workShiftId") long workShiftId);

    @Query(value = """
            SELECT a.id AS "appointmentId", a.booking_code AS "bookingCode", a.patient_id AS "patientId",
                   a.doctor_id AS "doctorStaffId", st.user_id AS "doctorUserId", st.full_name AS "doctorName",
                   to_char(a.visit_date, 'YYYY-MM-DD') AS "visitDate",
                   a.work_shift_id AS "workShiftId", ws.name AS "workShiftName",
                   COALESCE(sp.id, asp.id) AS "specialtyId", COALESCE(sp.name, asp.name) AS "specialtyName",
                   r.name AS "roomName", a.queue_number AS "queueNumber",
                   a.status AS "status", a.symptoms AS "symptoms",
                   a.started_at AS "startedAt", a.finished_at AS "finishedAt"
            FROM appointment a
            LEFT JOIN shift sh ON sh.id = a.shift_id
            LEFT JOIN staff st ON st.id = a.doctor_id
            LEFT JOIN room r ON r.id = sh.room_id
            LEFT JOIN specialty sp ON sp.id = r.specialty_id
            LEFT JOIN specialty asp ON asp.id = a.specialty_id
            LEFT JOIN work_shift ws ON ws.id = a.work_shift_id
            WHERE a.id IN (:ids)
            """, nativeQuery = true)
    List<VisitContextView> findVisitContexts(@Param("ids") java.util.Collection<Long> ids);

    interface VisitContextView {
        Long getAppointmentId();
        String getBookingCode();
        Long getPatientId();
        Long getDoctorStaffId();
        Long getDoctorUserId();
        String getDoctorName();
        String getVisitDate();
        Long getWorkShiftId();
        String getWorkShiftName();
        Long getSpecialtyId();
        String getSpecialtyName();
        String getRoomName();
        Short getQueueNumber();
        String getStatus();
        String getSymptoms();
        Instant getStartedAt();
        Instant getFinishedAt();
    }

    @Query(value = """
            SELECT a.id AS "appointmentId", a.queue_number AS "queueNumber", p.full_name AS "patientName",
                   p.patient_code AS "patientCode", a.status AS "status",
                   a.call_count AS "callCount", a.last_called_at AS "lastCalledAt",
                   r.id AS "roomId", r.name AS "roomName",
                   sp.id AS "specialtyId", sp.name AS "specialtyName",
                   st.full_name AS "doctorName"
            FROM appointment a
            JOIN patient p ON p.id = a.patient_id
            JOIN shift sh ON sh.id = a.shift_id
            JOIN staff st ON st.id = a.doctor_id
            JOIN room r ON r.id = sh.room_id
            LEFT JOIN specialty sp ON sp.id = r.specialty_id
            WHERE a.visit_date = :date
              AND a.status IN ('IN_PROGRESS', 'CHECKED_IN')
              AND (:specialtyId = 0 OR sp.id = :specialtyId)
              AND (:roomId = 0 OR r.id = :roomId)
            ORDER BY a.last_called_at DESC NULLS LAST, r.name, a.queue_number NULLS LAST, a.id
            """, nativeQuery = true)
    List<QueueDisplayRowView> findQueueDisplayRows(@Param("date") LocalDate date,
                                                   @Param("specialtyId") long specialtyId,
                                                   @Param("roomId") long roomId);

    interface DoctorQueueRowView {
        Long getAppointmentId();
        String getBookingCode();
        String getVisitDate();
        Short getQueueNumber();
        Long getPatientId();
        String getPatientCode();
        String getPatientName();
        String getPhone();
        String getAllergyNote();
        String getChannel();
        Boolean getDesignated();
        Instant getStartAt();
        Instant getCheckedInAt();
        Instant getStartedAt();
        Instant getFinishedAt();
        Short getCallCount();
        Instant getLastCalledAt();
        String getStatus();
        String getSymptoms();
        Long getWorkShiftId();
        String getWorkShiftName();
        String getWorkShiftStart();
        String getWorkShiftEnd();
        String getRoomName();
        Long getSpecialtyId();
        String getSpecialtyName();
        Boolean getHasSignedRecord();
    }

    interface QueueDisplayRowView {
        Long getAppointmentId();
        Short getQueueNumber();
        String getPatientName();
        String getPatientCode();
        String getStatus();
        Short getCallCount();
        Instant getLastCalledAt();
        Long getRoomId();
        String getRoomName();
        Long getSpecialtyId();
        String getSpecialtyName();
        String getDoctorName();
    }

    interface DoctorShiftCountView {
        Long getDoctorUserId();
        int getWaitingCount();
        int getInProgressCount();
        int getDoneCount();
        int getActiveTotal();
    }

    interface ShiftAppointmentBucketView {
        String getVisitDate();
        Long getWorkShiftId();
        int getActiveCount();
    }

    @Query(value = """
            SELECT to_char(a.visit_date, 'YYYY-MM-DD') AS "visitDate",
                   a.work_shift_id AS "workShiftId",
                   COUNT(*) AS "activeCount"
            FROM appointment a
            WHERE a.doctor_id = :doctorStaffId
              AND a.visit_date BETWEEN :from AND :to
              AND a.work_shift_id IS NOT NULL
              AND a.status IN ('BOOKED', 'CHECKED_IN', 'IN_PROGRESS')
            GROUP BY a.visit_date, a.work_shift_id
            """, nativeQuery = true)
    List<ShiftAppointmentBucketView> countActiveByDoctorAndRange(@Param("doctorStaffId") Long doctorStaffId,
                                                                 @Param("from") LocalDate from,
                                                                 @Param("to") LocalDate to);

    @Query(value = """
            SELECT COUNT(*)
            FROM appointment a
            WHERE a.doctor_id = :doctorStaffId
              AND a.visit_date = :date
              AND a.work_shift_id = :workShiftId
              AND a.status IN ('BOOKED', 'CHECKED_IN', 'IN_PROGRESS')
            """, nativeQuery = true)
    int countActiveByDoctorAndShift(@Param("doctorStaffId") Long doctorStaffId,
                                    @Param("date") LocalDate date,
                                    @Param("workShiftId") Long workShiftId);

    @Query(value = ROW_SELECT + ROW_FROM + """
            WHERE a.doctor_id = :doctorStaffId
              AND a.visit_date = :date
              AND a.work_shift_id = :workShiftId
              AND a.status IN ('BOOKED', 'CHECKED_IN', 'IN_PROGRESS')
            ORDER BY CASE a.status WHEN 'IN_PROGRESS' THEN 0 WHEN 'CHECKED_IN' THEN 1 ELSE 2 END,
                     a.start_at NULLS LAST, a.queue_number NULLS LAST, a.id
            """, nativeQuery = true)
    List<AppointmentRowView> findAffectedByDoctorAndShift(@Param("doctorStaffId") Long doctorStaffId,
                                                          @Param("date") LocalDate date,
                                                          @Param("workShiftId") Long workShiftId);

    interface CompletedVisitIncomeView {
        Long getAppointmentId();
        String getBookingCode();
        String getVisitDate();
        String getPatientName();
        String getSpecialtyName();
        Boolean getDesignated();
        BigDecimal getDesignationFee();
        BigDecimal getConsultFee();
    }

    @Query(value = """
            SELECT a.id AS "appointmentId",
                   a.booking_code AS "bookingCode",
                   to_char(a.visit_date, 'YYYY-MM-DD') AS "visitDate",
                   COALESCE(p.full_name, a.patient_name) AS "patientName",
                   COALESCE(sp.name, asp.name) AS "specialtyName",
                   a.is_designated AS "designated",
                   a.designation_fee AS "designationFee",
                   COALESCE((SELECT s.price FROM service s
                             WHERE s.type = 'CONSULT' AND s.active = TRUE
                               AND s.specialty_id = COALESCE(sp.id, asp.id)
                             ORDER BY s.id LIMIT 1), 0) AS "consultFee"
            FROM appointment a
            LEFT JOIN patient p ON p.id = a.patient_id
            LEFT JOIN shift sh ON sh.id = a.shift_id
            LEFT JOIN room r ON r.id = sh.room_id
            LEFT JOIN specialty sp ON sp.id = r.specialty_id
            LEFT JOIN specialty asp ON asp.id = a.specialty_id
            WHERE a.doctor_id = :doctorStaffId
              AND a.status = 'DONE'
              AND a.visit_date BETWEEN :monthStart AND :monthEnd
            ORDER BY a.visit_date DESC, a.id DESC
            """, nativeQuery = true)
    List<CompletedVisitIncomeView> findCompletedVisitsForIncome(@Param("doctorStaffId") Long doctorStaffId,
                                                                @Param("monthStart") LocalDate monthStart,
                                                                @Param("monthEnd") LocalDate monthEnd);
}
