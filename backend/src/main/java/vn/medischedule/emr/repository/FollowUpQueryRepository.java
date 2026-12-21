package vn.medischedule.emr.repository;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import vn.medischedule.emr.domain.MedicalRecord;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

/**
 * Read-model "Nhắc tái khám" (chỉ ĐỌC). Cùng ngoại lệ có chủ đích đã ghi ở AppointmentRepository: join bảng của module
 * patient / booking / schedule / clinic / auth / notification để lọc, tìm, phân trang trong một query; mọi thao tác ghi
 * đi qua service module sở hữu (gửi nhắc → NotificationService).
 * <p>
 * Điều kiện "đang trong diện tái khám" viết MỘT lần ở {@link #ELIGIBLE} và dùng chung cho list / summary / gửi
 * (TL Action Item 1). Tham số rỗng dùng giá trị canh '' thay vì NULL để Postgres suy được kiểu (Action Item 2).
 */
public interface FollowUpQueryRepository extends Repository<MedicalRecord, Long> {

    String REMINDED = """
            EXISTS (SELECT 1 FROM notification n WHERE n.type = 'FOLLOW_UP' AND n.ref_id = mr.appointment_id)
            """;

    String ROW_SELECT = """
            SELECT mr.appointment_id AS "recordId", p.id AS "patientId", p.patient_code AS "patientCode",
                   p.full_name AS "patientName", to_char(p.date_of_birth, 'YYYY-MM-DD') AS "dateOfBirth",
                   p.gender AS "gender", p.phone AS "phone", ou.id AS "ownerUserId", ou.email AS "accountEmail",
                   to_char(mr.follow_up_date, 'YYYY-MM-DD') AS "followUpDate",
                   to_char(a.visit_date, 'YYYY-MM-DD') AS "visitDate", a.booking_code AS "bookingCode",
                   st.full_name AS "doctorName", COALESCE(sp.name, asp.name) AS "specialtyName",
                   mr.icd10_code AS "icd10Code", mr.diagnosis AS "diagnosis", mr.advice AS "advice",
                   CAST((SELECT count(*) FROM notification n
                         WHERE n.type = 'FOLLOW_UP' AND n.ref_id = mr.appointment_id) AS int) AS "remindCount",
                   (SELECT max(n.created_at) FROM notification n
                    WHERE n.type = 'FOLLOW_UP' AND n.ref_id = mr.appointment_id) AS "lastRemindedAt"
            """;

    /** Bệnh án đã ký GẦN NHẤT của hồ sơ chưa gộp, có hẹn tái khám, chưa có lịch chưa huỷ nào sau buổi khám đó. */
    String ELIGIBLE = """
            FROM medical_record mr
            JOIN appointment a ON a.id = mr.appointment_id
            JOIN patient p ON p.id = a.patient_id
            LEFT JOIN users ou ON ou.id = p.owner_user_id
            LEFT JOIN staff st ON st.id = a.doctor_id
            LEFT JOIN shift sh ON sh.id = a.shift_id
            LEFT JOIN room r ON r.id = sh.room_id
            LEFT JOIN specialty sp ON sp.id = r.specialty_id
            LEFT JOIN specialty asp ON asp.id = a.specialty_id
            WHERE mr.signed_at IS NOT NULL AND mr.follow_up_date IS NOT NULL
              AND p.merged_into_id IS NULL
              AND NOT EXISTS (SELECT 1 FROM medical_record mr2 JOIN appointment a2 ON a2.id = mr2.appointment_id
                              WHERE a2.patient_id = a.patient_id AND mr2.signed_at IS NOT NULL
                                AND (a2.visit_date > a.visit_date OR (a2.visit_date = a.visit_date AND a2.id > a.id)))
              AND NOT EXISTS (SELECT 1 FROM appointment b
                              WHERE b.patient_id = a.patient_id AND b.visit_date > a.visit_date
                                AND b.status <> 'CANCELLED')
            """;

    String FILTER = """
              AND mr.follow_up_date BETWEEN :from AND :to
              AND (:q = '' OR p.full_name ILIKE :qLike ESCAPE '\\' OR p.phone LIKE :qPrefix ESCAPE '\\'
                   OR p.patient_code = :qCode)
            """;

    String ORDER = " ORDER BY mr.follow_up_date, p.full_name, p.id";

    @Query(value = ROW_SELECT + ELIGIBLE + FILTER + ORDER + " LIMIT :limit OFFSET :offset", nativeQuery = true)
    List<FollowUpRowView> search(@Param("from") LocalDate from, @Param("to") LocalDate to, @Param("q") String q,
                                 @Param("qLike") String qLike, @Param("qPrefix") String qPrefix,
                                 @Param("qCode") String qCode, @Param("limit") int limit, @Param("offset") long offset);

    /** Keyset page for the automatic job; removals from eligibility cannot shift later rows as OFFSET would. */
    @Query(value = ROW_SELECT + ELIGIBLE + " AND mr.follow_up_date = :target AND mr.appointment_id > :afterId "
            + "ORDER BY mr.appointment_id LIMIT :limit", nativeQuery = true)
    List<FollowUpRowView> automaticPage(@Param("target") LocalDate target, @Param("afterId") long afterId,
                                        @Param("limit") int limit);

    /** Tổng dòng, số có tài khoản, số có tài khoản đã được nhắc — trên toàn bộ kết quả lọc (AC-12, AC-16). */
    @Query(value = "SELECT count(*) AS \"total\","
            + " count(*) FILTER (WHERE ou.id IS NOT NULL) AS \"withAccount\","
            + " count(*) FILTER (WHERE ou.id IS NOT NULL AND " + REMINDED + ") AS \"remindedWithAccount\" "
            + ELIGIBLE + FILTER, nativeQuery = true)
    FollowUpSummaryView summary(@Param("from") LocalDate from, @Param("to") LocalDate to, @Param("q") String q,
                                @Param("qLike") String qLike, @Param("qPrefix") String qPrefix,
                                @Param("qCode") String qCode);

    /** Dòng còn trong diện tái khám theo id bệnh án (chế độ gửi theo lựa chọn; không xét khoảng ngày). ids khác rỗng. */
    @Query(value = ROW_SELECT + ELIGIBLE + " AND mr.appointment_id IN (:ids)" + ORDER, nativeQuery = true)
    List<FollowUpRowView> findEligibleByIds(@Param("ids") Collection<Long> ids);

    /** Projection; tên getter khớp alias trong ROW_SELECT. timestamptz của native query về Instant. */
    interface FollowUpRowView {
        Long getRecordId();
        Long getPatientId();
        String getPatientCode();
        String getPatientName();
        String getDateOfBirth();
        String getGender();
        String getPhone();
        Long getOwnerUserId();
        String getAccountEmail();
        String getFollowUpDate();
        String getVisitDate();
        String getBookingCode();
        String getDoctorName();
        String getSpecialtyName();
        String getIcd10Code();
        String getDiagnosis();
        String getAdvice();
        Integer getRemindCount();
        Instant getLastRemindedAt();
    }

    interface FollowUpSummaryView {
        long getTotal();
        long getWithAccount();
        long getRemindedWithAccount();
    }
}
