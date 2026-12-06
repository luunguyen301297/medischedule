package vn.medischedule.emr.dto;

import org.springframework.data.web.PagedModel;

import java.time.OffsetDateTime;
import java.time.LocalDate;
import java.util.List;

/** DTO trang "Nhắc tái khám" (/api/reception/follow-ups). */
public final class FollowUpDtos {

    private FollowUpDtos() {
    }

    /**
     * Một bệnh nhân đến hạn tái khám. recordId = appointment_id của bệnh án đã ký gần nhất. Ngày dạng YYYY-MM-DD;
     * nhãn quá hạn / hôm nay và tuổi tính ở web theo giờ phòng khám.
     */
    public record FollowUpRow(Long recordId, Long patientId, String patientCode, String patientName,
                              String dateOfBirth, String gender, String phone, boolean hasAccount,
                              String accountEmail, String followUpDate, String visitDate, String bookingCode,
                              String doctorName, String specialtyName, String icd10Code, String diagnosis,
                              String advice, int remindCount, OffsetDateTime lastRemindedAt) {
    }

    /** Trang dữ liệu + số đếm trên toàn bộ kết quả lọc (AC-12, AC-16). */
    public record FollowUpList(PagedModel<FollowUpRow> page, long withAccount, long remindedWithAccount) {
    }

    /** Bộ lọc của chế độ "Gửi tất cả"; q rỗng = không lọc. */
    public record FollowUpFilter(LocalDate from, LocalDate to, String q) {
    }

    /**
     * Gửi nhắc: đúng một trong recordIds (chế độ chọn, 1..200) hoặc filter (chế độ tất cả). includeReminded = false thì
     * bỏ qua người đã được nhắc cho lần hẹn này.
     */
    public record RemindRequest(List<Long> recordIds, FollowUpFilter filter, boolean includeReminded) {
    }

    public record RemindResult(int sent, int skipped) {
    }
}
