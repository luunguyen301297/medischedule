package vn.medischedule.emr.dto;

import vn.medischedule.emr.dto.EmrDtos.LabValue;

import java.time.OffsetDateTime;
import java.util.List;

/** DTO hàng chờ & trả kết quả cho Nhân viên xét nghiệm (LAB_TECH). */
public final class LabTechDtos {

    private LabTechDtos() {}

    public record LabTechOrderRow(
            Long id,
            Long appointmentId,
            String bookingCode,
            String visitDate,
            String patientCode,
            String patientName,
            String doctorName,
            String serviceName,
            String status,
            String resultText,
            List<LabValue> values,
            boolean hasFile,
            OffsetDateTime receivedAt,
            OffsetDateTime resultAt) {}
}
