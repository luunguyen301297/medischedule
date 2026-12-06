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
}
