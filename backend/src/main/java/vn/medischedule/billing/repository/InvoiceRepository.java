package vn.medischedule.billing.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.medischedule.billing.domain.Invoice;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface InvoiceRepository extends JpaRepository<Invoice, Long> {

    boolean existsByInvoiceNo(String invoiceNo);

    boolean existsByGatewayTxnId(String gatewayTxnId);

    List<Invoice> findByAppointmentIdOrderByIdDesc(Long appointmentId);

    /** Tìm staff.id từ users.id để gán cashier_id khi lập hóa đơn. */
    @Query(value = "SELECT id FROM staff WHERE user_id = :userId LIMIT 1", nativeQuery = true)
    Optional<Long> findStaffIdByUserId(@Param("userId") Long userId);

    /** Tên nhân viên thu ngân từ staff.id. */
    @Query(value = "SELECT full_name FROM staff WHERE id = :staffId", nativeQuery = true)
    Optional<String> findStaffNameById(@Param("staffId") Long staffId);

    /**
     * Danh sách lượt khám theo ngày cho màn Check-out & Thanh toán (loại trừ CANCELLED trừ khi đã có hóa đơn).
     * Các cột trả về:
     * 0: appointment_id, 1: booking_code, 2: visit_date, 3: work_shift_name, 4: queue_number,
     * 5: appointment_status, 6: patient_id, 7: patient_code, 8: patient_name, 9: phone,
     * 10: doctor_name, 11: specialty_id, 12: specialty_name, 13: room_name, 14: is_designated
     */
    @Query(value = """
            SELECT a.id,
                   a.booking_code,
                   a.visit_date,
                   ws.name AS work_shift_name,
                   a.queue_number,
                   a.status,
                   a.patient_id,
                   p.patient_code,
                   COALESCE(p.full_name, a.patient_name) AS patient_name,
                   COALESCE(p.phone, a.booker_phone) AS phone,
                   st.full_name AS doctor_name,
                   a.specialty_id,
                   sp.name AS specialty_name,
                   r.name AS room_name,
                   a.is_designated
            FROM appointment a
            LEFT JOIN patient p ON p.id = a.patient_id
            LEFT JOIN staff st ON st.id = a.doctor_id
            LEFT JOIN specialty sp ON sp.id = a.specialty_id
            LEFT JOIN shift sh ON sh.id = a.shift_id
            LEFT JOIN room r ON r.id = sh.room_id
            LEFT JOIN work_shift ws ON ws.id = a.work_shift_id
            WHERE a.visit_date = :visitDate
              AND (a.status IN ('CHECKED_IN', 'IN_PROGRESS', 'DONE')
                   OR EXISTS (SELECT 1 FROM invoice inv WHERE inv.appointment_id = a.id))
            ORDER BY
              CASE a.status
                WHEN 'DONE' THEN 1
                WHEN 'IN_PROGRESS' THEN 2
                WHEN 'CHECKED_IN' THEN 3
                ELSE 4
              END,
              COALESCE(a.queue_number, 9999),
              a.id DESC
            """, nativeQuery = true)
    List<Object[]> findCheckoutAppointmentsByDate(@Param("visitDate") LocalDate visitDate);

    /**
     * Chi tiết 1 lượt khám phục vụ tạm tính & xuất hóa đơn.
     * 0: appointment_id, 1: booking_code, 2: visit_date, 3: work_shift_name, 4: queue_number,
     * 5: appointment_status, 6: patient_id, 7: patient_code, 8: patient_name, 9: phone,
     * 10: address, 11: bhyt_number, 12: bhyt_valid_to, 13: bhyt_rate,
     * 14: doctor_name, 15: specialty_id, 16: specialty_name, 17: room_name, 18: is_designated
     */
    @Query(value = """
            SELECT a.id,
                   a.booking_code,
                   a.visit_date,
                   ws.name AS work_shift_name,
                   a.queue_number,
                   a.status,
                   a.patient_id,
                   p.patient_code,
                   COALESCE(p.full_name, a.patient_name) AS patient_name,
                   COALESCE(p.phone, a.booker_phone) AS phone,
                   p.address,
                   p.bhyt_number,
                   p.bhyt_valid_to,
                   p.bhyt_rate,
                   st.full_name AS doctor_name,
                   a.specialty_id,
                   sp.name AS specialty_name,
                   r.name AS room_name,
                   a.is_designated
            FROM appointment a
            LEFT JOIN patient p ON p.id = a.patient_id
            LEFT JOIN staff st ON st.id = a.doctor_id
            LEFT JOIN specialty sp ON sp.id = a.specialty_id
            LEFT JOIN shift sh ON sh.id = a.shift_id
            LEFT JOIN room r ON r.id = sh.room_id
            LEFT JOIN work_shift ws ON ws.id = a.work_shift_id
            WHERE a.id = :appointmentId
            """, nativeQuery = true)
    List<Object[]> findAppointmentBillingContext(@Param("appointmentId") Long appointmentId);

    /**
     * Danh sách chỉ định cận lâm sàng chưa bị hủy của một lượt khám.
     * 0: service_id, 1: service_name, 2: price
     */
    @Query(value = """
            SELECT s.id, s.name, s.price
            FROM lab_order lo
            JOIN service s ON s.id = lo.service_id
            WHERE lo.appointment_id = :appointmentId
              AND lo.status <> 'CANCELLED'
            ORDER BY lo.id ASC
            """, nativeQuery = true)
    List<Object[]> findBillableLabOrders(@Param("appointmentId") Long appointmentId);

    /**
     * Danh sách chỉ định CLS chưa bị hủy cho nhiều lượt khám cùng lúc (phục vụ tính tạm tính trên bảng queue).
     * 0: appointment_id, 1: service_id, 2: price
     */
    @Query(value = """
            SELECT lo.appointment_id, s.id, s.price
            FROM lab_order lo
            JOIN service s ON s.id = lo.service_id
            WHERE lo.appointment_id IN (:appointmentIds)
              AND lo.status <> 'CANCELLED'
            """, nativeQuery = true)
    List<Object[]> findBillableLabOrdersByAppointmentIds(@Param("appointmentIds") List<Long> appointmentIds);

    List<Invoice> findByAppointmentIdInOrderByIdDesc(List<Long> appointmentIds);
}
