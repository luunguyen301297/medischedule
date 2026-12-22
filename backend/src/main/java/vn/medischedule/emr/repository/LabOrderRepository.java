package vn.medischedule.emr.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.medischedule.emr.domain.LabOrder;

import java.time.Instant;
import java.util.List;

public interface LabOrderRepository extends JpaRepository<LabOrder, Long> {

    /**
     * Chỉ định chưa hủy của lượt khám kèm tên dịch vụ. Read-model chỉ ĐỌC join bảng service (module billing chưa có
     * service) — cùng ngoại lệ như AppointmentRepository. Không trả object key, chỉ cờ có file.
     */
    @Query(value = """
            SELECT lo.id AS "id", s.name AS "serviceName", lo.status AS "status", lo.result_text AS "resultText",
                   CAST(lo.result_values AS text) AS "resultValues", (lo.result_file_key IS NOT NULL) AS "hasFile",
                   lo.result_at AS "resultAt"
            FROM lab_order lo
            JOIN service s ON s.id = lo.service_id
            WHERE lo.appointment_id = :appointmentId AND lo.status <> 'CANCELLED'
            ORDER BY lo.id
            """, nativeQuery = true)
    List<LabOrderView> findForAppointment(@Param("appointmentId") Long appointmentId);

    interface LabOrderView {
        Long getId();
        String getServiceName();
        String getStatus();
        String getResultText();
        String getResultValues();
        Boolean getHasFile();
        Instant getResultAt();
    }

    /**
     * Kết quả xét nghiệm đã có (DONE) của mọi lượt khám có bệnh án đã ký của một hồ sơ, cũ trước (tổng hợp bệnh án,
     * biểu đồ theo thời gian). Read-model chỉ ĐỌC join appointment / service như findForAppointment.
     */
    @Query(value = """
            SELECT a.id AS "appointmentId", to_char(a.visit_date, 'YYYY-MM-DD') AS "visitDate",
                   s.name AS "serviceName", CAST(lo.result_values AS text) AS "resultValues"
            FROM lab_order lo
            JOIN medical_record mr ON mr.appointment_id = lo.appointment_id
            JOIN appointment a ON a.id = lo.appointment_id
            JOIN service s ON s.id = lo.service_id
            WHERE a.patient_id = :patientId AND a.status = 'DONE' AND mr.signed_at IS NOT NULL AND lo.status = 'DONE'
            ORDER BY a.visit_date, lo.id
            """, nativeQuery = true)
    List<PatientLabView> findDoneForPatient(@Param("patientId") Long patientId);

    interface PatientLabView {
        Long getAppointmentId();
        String getVisitDate();
        String getServiceName();
        String getResultValues();
    }

    interface LabTechOrderView {
        Long getId();
        Long getAppointmentId();
        String getBookingCode();
        String getVisitDate();
        String getPatientCode();
        String getPatientName();
        String getDoctorName();
        String getServiceName();
        String getStatus();
        String getResultText();
        String getResultValues();
        Boolean getHasFile();
        Instant getReceivedAt();
        Instant getResultAt();
    }

    @Query(value = """
            SELECT lo.id AS "id",
                   a.id AS "appointmentId",
                   a.booking_code AS "bookingCode",
                   to_char(a.visit_date, 'YYYY-MM-DD') AS "visitDate",
                   p.patient_code AS "patientCode",
                   COALESCE(p.full_name, a.patient_name) AS "patientName",
                   st.full_name AS "doctorName",
                   s.name AS "serviceName",
                   lo.status AS "status",
                   lo.result_text AS "resultText",
                   CAST(lo.result_values AS text) AS "resultValues",
                   (lo.result_file_key IS NOT NULL) AS "hasFile",
                   lo.received_at AS "receivedAt",
                   lo.result_at AS "resultAt"
            FROM lab_order lo
            JOIN appointment a ON a.id = lo.appointment_id
            LEFT JOIN patient p ON p.id = a.patient_id
            LEFT JOIN staff st ON st.id = a.doctor_id
            JOIN service s ON s.id = lo.service_id
            WHERE lo.status <> 'CANCELLED'
              AND (CAST(:visitDate AS date) IS NULL OR a.visit_date = CAST(:visitDate AS date))
              AND (:status = '' OR lo.status = :status)
              AND (:q = '' OR a.booking_code ILIKE :qLike OR COALESCE(p.full_name, a.patient_name) ILIKE :qLike
                   OR p.patient_code ILIKE :qLike OR s.name ILIKE :qLike)
            ORDER BY CASE lo.status WHEN 'ORDERED' THEN 0 WHEN 'IN_PROGRESS' THEN 1 ELSE 2 END,
                     lo.id DESC
            LIMIT 100
            """, nativeQuery = true)
    List<LabTechOrderView> searchForLabTech(@Param("visitDate") java.time.LocalDate visitDate,
                                            @Param("status") String status,
                                            @Param("q") String q,
                                            @Param("qLike") String qLike);

    @Query(value = """
            SELECT st.user_id
            FROM lab_order lo
            JOIN appointment a ON a.id = lo.appointment_id
            JOIN staff st ON st.id = a.doctor_id
            WHERE lo.id = :orderId
            """, nativeQuery = true)
    java.util.Optional<Long> findDoctorUserIdByOrderId(@Param("orderId") Long orderId);
}
