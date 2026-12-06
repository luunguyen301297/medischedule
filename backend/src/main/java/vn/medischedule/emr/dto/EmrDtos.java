package vn.medischedule.emr.dto;

import vn.medischedule.pharmacy.dto.PharmacyDtos.PrescriptionLine;
import vn.medischedule.pharmacy.dto.PharmacyDtos.PrescriptionView;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/** Response khu bệnh nhân: Lịch sử khám và Hồ sơ một lượt khám (chỉ đọc). */
public final class EmrDtos {

    private EmrDtos() {}

    /** Tóm tắt hồ sơ (AC-26); bhytExpired = hạn thẻ trước hôm nay. */
    public record PatientCard(Long id, String patientCode, String fullName, LocalDate dateOfBirth,
                              String gender, String bhytNumber, Short bhytRate, LocalDate bhytValidTo,
                              boolean bhytExpired, String allergyNote) {}

    /** Một lượt khám trong Lịch sử khám (AC-21). rxStatus null = không kê đơn (hoặc đơn còn nháp). */
    public record HistoryVisit(Long appointmentId, LocalDate visitDate, String workShiftName, String doctorName,
                               Long specialtyId, String specialtyName, String icd10Code, String diagnosis,
                               int labCount, int rxItemCount, String rxStatus, LocalDate followUpDate) {}

    /** profile null = tài khoản chưa có hồ sơ nào. */
    public record PatientHistory(PatientCard profile, int visitCount, LocalDate lastVisitDate, List<HistoryVisit> visits) {}

    /** Thông tin lượt khám trong hồ sơ khám. */
    public record VisitInfo(Long appointmentId, String bookingCode, LocalDate visitDate, String workShiftName,
                            Short queueNumber, String doctorName, String specialtyName, String roomName) {}

    /** Sinh hiệu; trường không đo = null (web chỉ hiện chỉ số có giá trị — AC-28). */
    public record VitalSigns(String bp, String pulse, String temp, String spo2, String weight) {}

    /** flag: HIGH / LOW / NORMAL khi giá trị là số và có khoảng tham chiếu, ngược lại null (AC-29). */
    public record LabValue(String code, String value, String unit, String refLow, String refHigh, String flag) {}

    /** status ORDERED = chờ kết quả (AC-30): khi đó resultText / values rỗng. hasFile thay cho object key. */
    public record LabResult(Long id, String serviceName, String status, OffsetDateTime resultAt, String resultText,
                            List<LabValue> values, boolean hasFile) {}

    /** bookingCode: lịch Đã đặt đúng ngày tái khám; canBook = chưa có lịch và ngày chưa qua (AC-34). */
    public record FollowUp(LocalDate date, String bookingCode, boolean canBook) {}

    /** Hồ sơ một lượt khám theo thứ tự AC-27; prescription / followUp null = không có. */
    public record RecordDetail(OffsetDateTime signedAt, VisitInfo visit, PatientCard patient, VitalSigns vitals,
                               String symptoms, String icd10Code, String diagnosis, List<LabResult> labOrders,
                               PrescriptionView prescription, String advice, FollowUp followUp) {}

    /** Lượt khám được đánh giá (DONE + bệnh án đã ký + thuộc tài khoản); doctorStaffId = staff.id, có thể null. */
    public record ReviewableVisit(Long appointmentId, Long patientId, Long doctorStaffId, LocalDate visitDate) {}

    // ---------- Tổng hợp bệnh án (tab Hồ sơ bệnh án) ----------

    /** Một lượt khám đã ký: chẩn đoán (AC-15). Mới nhất trước. */
    public record SummaryDiagnosis(Long appointmentId, LocalDate visitDate, String specialtyName, String doctorName,
                                   String icd10Code, String diagnosis, LocalDate followUpDate) {}

    /** Một dòng thuốc đã kê (AC-16). Mới nhất trước. */
    public record SummaryMedication(Long appointmentId, LocalDate visitDate, PrescriptionLine line) {}

    /** Một giá trị xét nghiệm (AC-17, AC-18). Cũ trước để vẽ theo thời gian. */
    public record SummaryLab(Long appointmentId, LocalDate visitDate, String serviceName, LabValue value) {}

    /** Sinh hiệu một lượt khám (AC-19). Cũ trước. */
    public record SummaryVitals(Long appointmentId, LocalDate visitDate, VitalSigns vitals) {}

    /** Tổng hợp mọi lượt khám có bệnh án đã ký của hồ sơ thuộc tài khoản; chưa có hồ sơ → các danh sách rỗng. */
    public record RecordSummary(List<SummaryDiagnosis> diagnoses, List<SummaryMedication> medications,
                                List<SummaryLab> labs, List<SummaryVitals> vitals) {}
}
