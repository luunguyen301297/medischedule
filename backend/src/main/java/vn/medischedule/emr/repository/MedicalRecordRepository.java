package vn.medischedule.emr.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.medischedule.emr.domain.MedicalRecord;

import java.util.List;

public interface MedicalRecordRepository extends JpaRepository<MedicalRecord, Long> {

    // Read-model chỉ ĐỌC, join bảng của module booking / schedule / clinic / pharmacy (cùng ngoại lệ đã ghi ở
    // AppointmentRepository): một query cho cả trang Lịch sử khám, đếm chỉ định và dòng thuốc bằng subquery.

    /** Lượt khám Đã khám có bệnh án đã ký của một hồ sơ, mới nhất trước (AC-21, AC-24). */
    @Query(value = """
            SELECT a.id AS "appointmentId", to_char(a.visit_date, 'YYYY-MM-DD') AS "visitDate",
                   ws.name AS "workShiftName", st.full_name AS "doctorName",
                   COALESCE(sp.id, asp.id) AS "specialtyId", COALESCE(sp.name, asp.name) AS "specialtyName",
                   mr.icd10_code AS "icd10Code", mr.diagnosis AS "diagnosis",
                   to_char(mr.follow_up_date, 'YYYY-MM-DD') AS "followUpDate",
                   CAST((SELECT count(*) FROM lab_order lo
                         WHERE lo.appointment_id = a.id AND lo.status <> 'CANCELLED') AS int) AS "labCount",
                   CAST((SELECT count(*) FROM prescription_item pi JOIN prescription rx ON rx.id = pi.prescription_id
                         WHERE rx.appointment_id = a.id AND rx.status <> 'DRAFT') AS int) AS "rxItemCount",
                   (SELECT rx.status FROM prescription rx
                    WHERE rx.appointment_id = a.id AND rx.status <> 'DRAFT') AS "rxStatus"
            FROM medical_record mr
            JOIN appointment a ON a.id = mr.appointment_id
            LEFT JOIN shift sh ON sh.id = a.shift_id
            LEFT JOIN staff st ON st.id = a.doctor_id
            LEFT JOIN room r ON r.id = sh.room_id
            LEFT JOIN specialty sp ON sp.id = r.specialty_id
            LEFT JOIN specialty asp ON asp.id = a.specialty_id
            LEFT JOIN work_shift ws ON ws.id = a.work_shift_id
            WHERE a.patient_id = :patientId AND a.status = 'DONE' AND mr.signed_at IS NOT NULL
            ORDER BY a.visit_date DESC, ws.start_time DESC NULLS LAST, a.id DESC
            """, nativeQuery = true)
    List<HistoryRowView> findHistoryRows(@Param("patientId") Long patientId);

    interface HistoryRowView {
        Long getAppointmentId();
        String getVisitDate();
        String getWorkShiftName();
        String getDoctorName();
        Long getSpecialtyId();
        String getSpecialtyName();
        String getIcd10Code();
        String getDiagnosis();
        String getFollowUpDate();
        Integer getLabCount();
        Integer getRxItemCount();
        String getRxStatus();
    }

    /** Sinh hiệu (JSON thô) của các lượt khám có bệnh án đã ký của một hồ sơ, cũ trước (biểu đồ sinh hiệu). */
    @Query(value = """
            SELECT a.id AS "appointmentId", to_char(a.visit_date, 'YYYY-MM-DD') AS "visitDate",
                   CAST(mr.vital_signs AS text) AS "vitalSigns"
            FROM medical_record mr
            JOIN appointment a ON a.id = mr.appointment_id
            WHERE a.patient_id = :patientId AND a.status = 'DONE' AND mr.signed_at IS NOT NULL AND mr.vital_signs IS NOT NULL
            ORDER BY a.visit_date, a.id
            """, nativeQuery = true)
    List<VitalsRowView> findVitalsForPatient(@Param("patientId") Long patientId);

    interface VitalsRowView {
        Long getAppointmentId();
        String getVisitDate();
        String getVitalSigns();
    }
}
