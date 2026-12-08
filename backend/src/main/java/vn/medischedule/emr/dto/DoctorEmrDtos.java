package vn.medischedule.emr.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import vn.medischedule.aftercare.dto.CarePlanDtos.CarePlanRow;
import vn.medischedule.booking.dto.DoctorQueueDtos.DoctorVisitContext;
import vn.medischedule.emr.dto.EmrDtos.HistoryVisit;
import vn.medischedule.emr.dto.EmrDtos.LabResult;
import vn.medischedule.emr.dto.EmrDtos.VitalSigns;
import vn.medischedule.patient.dto.PatientDtos.PatientProfile;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.DoctorPrescriptionView;
import vn.medischedule.pharmacy.dto.PharmacyDtos.PrescriptionView;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/** DTO khám bệnh (D1) và tra cứu EMR (D5) dành cho Bác sĩ. */
public final class DoctorEmrDtos {

    private DoctorEmrDtos() {}

    public record VitalSignsInput(
            @Size(max = 20, message = "Huyết áp tối đa 20 ký tự") String bp,
            @Size(max = 10, message = "Mạch tối đa 10 ký tự") String pulse,
            @Size(max = 10, message = "Nhiệt độ tối đa 10 ký tự") String temp,
            @Size(max = 10, message = "SpO2 tối đa 10 ký tự") String spo2,
            @Size(max = 10, message = "Cân nặng tối đa 10 ký tự") String weight) {}

    public record SaveRecordRequest(
            @Size(max = 2000, message = "Triệu chứng tối đa 2000 ký tự") String symptoms,
            @Size(max = 2000, message = "Tiền sử tối đa 2000 ký tự") String medicalHistory,
            @Valid VitalSignsInput vitals,
            @Size(max = 10, message = "Mã ICD-10 tối đa 10 ký tự") String icd10Code,
            @Size(max = 1000, message = "Chẩn đoán tối đa 1000 ký tự") String diagnosis,
            @Size(max = 2000, message = "Lời dặn tối đa 2000 ký tự") String advice,
            LocalDate followUpDate) {}

    public record MedicalRecordView(
            Long appointmentId, String symptoms, String medicalHistory, VitalSigns vitals,
            String icd10Code, String diagnosis, String advice, LocalDate followUpDate,
            Long signedBy, OffsetDateTime signedAt) {}

    public record CreateLabOrderRequest(@NotNull(message = "Chọn dịch vụ cận lâm sàng") Long serviceId) {}

    public record LabValueInput(
            @NotBlank(message = "Nhập tên/mã chỉ số") @Size(max = 40) String code,
            @NotBlank(message = "Nhập giá trị") @Size(max = 40) String value,
            @Size(max = 20) String unit,
            @Size(max = 20) String refLow,
            @Size(max = 20) String refHigh) {}

    public record LabResultRequest(
            @Size(max = 2000, message = "Kết luận tối đa 2000 ký tự") String resultText,
            @Valid List<LabValueInput> values) {}

    public record VisitWorkspace(
            DoctorVisitContext visit,
            PatientProfile patient,
            MedicalRecordView record,
            List<LabResult> labOrders,
            DoctorPrescriptionView prescription,
            List<CarePlanRow> carePlans,
            List<HistoryVisit> previousVisits) {}

    public record PatientEmrOverview(
            PatientProfile patient,
            List<HistoryVisit> visits,
            List<CarePlanRow> carePlans) {}

    public record DoctorSignedRecord(
            OffsetDateTime signedAt,
            DoctorVisitContext visit,
            PatientProfile patient,
            VitalSigns vitals,
            String symptoms,
            String medicalHistory,
            String icd10Code,
            String diagnosis,
            List<LabResult> labOrders,
            PrescriptionView prescription,
            String advice,
            LocalDate followUpDate) {}
}
