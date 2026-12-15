package vn.medischedule.commission.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Cung cấp danh sách lượt khám DONE của bác sĩ trong tháng để module commission tính thu nhập mà không import booking. */
public interface DoctorVisitIncomeProvider {

    record CompletedVisitIncomeSource(
            Long appointmentId,
            String bookingCode,
            LocalDate visitDate,
            String patientName,
            String specialtyName,
            boolean designated,
            BigDecimal designationFee,
            BigDecimal consultFee) {}

    List<CompletedVisitIncomeSource> findCompletedVisits(Long doctorStaffId, LocalDate monthStart, LocalDate monthEnd);
}
