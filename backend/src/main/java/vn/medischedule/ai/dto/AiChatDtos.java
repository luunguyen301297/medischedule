package vn.medischedule.ai.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public final class AiChatDtos {

    private AiChatDtos() {}

    /** Một tin trong lịch sử do trình duyệt giữ (server không lưu hội thoại). */
    public record ChatMessage(
            @NotNull(message = "Thiếu vai trò tin") @Pattern(regexp = "user|assistant", message = "Vai trò tin không hợp lệ") String role,
            @NotBlank(message = "Nội dung tin không được để trống")
            @Size(max = 1000, message = "Mỗi tin tối đa 1000 ký tự") String content) {}

    /** {@code image}: ảnh base64 (không tiền tố {@code data:}) gắn vào câu hỏi cuối, tuỳ chọn; không được lưu. */
    public record ChatRequest(
            @NotEmpty(message = "Chưa có câu hỏi")
            @Size(max = 10, message = "Lịch sử tối đa 10 tin") List<@NotNull(message = "Tin không hợp lệ") @Valid ChatMessage> messages,
            @Size(max = 2_100_000, message = "Ảnh quá lớn, vui lòng chọn ảnh khác") String image,
            Boolean usePatientContext) {
        public ChatRequest(List<@NotNull(message = "Tin không hợp lệ") @Valid ChatMessage> messages, String image) {
            this(messages, image, false);
        }
    }

    /** Bác sĩ đề xuất kèm ca gần nhất; {@code lastVisit} có = đã từng khám cho người đang chat. */
    public record SuggestedDoctor(Long userId, String fullName, String specialtyName, LocalDate date, Long workShiftId,
                                  String shiftName, LocalTime start, LocalTime end, LocalDate lastVisit) {}

    /** Lịch chờ khách xác nhận; mọi id do server ánh xạ. {@code fullName}/{@code phone} chỉ có với khách vãng lai; {@code note}: lời nhắn trên thẻ.
     * {@code time}: có bác sĩ = giờ chọn sẵn trong {@code freeTimes} (các giờ còn trống); không bác sĩ = giờ khách mong muốn. */
    public record BookingDraft(LocalDate date, Long workShiftId, String shiftName, LocalTime start, LocalTime end,
                               Long specialtyId, String specialtyName, Long doctorUserId, String doctorName,
                               BigDecimal designationFee, String fullName, String phone, String note,
                               LocalTime time, List<LocalTime> freeTimes) {
        public BookingDraft(LocalDate date, Long workShiftId, String shiftName, LocalTime start, LocalTime end,
                            Long specialtyId, String specialtyName, Long doctorUserId, String doctorName,
                            BigDecimal designationFee, String fullName, String phone, String note) {
            this(date, workShiftId, shiftName, start, end, specialtyId, specialtyName, doctorUserId, doctorName,
                    designationFee, fullName, phone, note, null, List.of());
        }

        public BookingDraft withTime(LocalTime time, List<LocalTime> freeTimes, String note) {
            return new BookingDraft(date, workShiftId, shiftName, start, end, specialtyId, specialtyName, doctorUserId,
                    doctorName, designationFee, fullName, phone, note, time, freeTimes);
        }
    }

    /** {@code specialty}: tên chuyên khoa đang hoạt động AI gợi ý, null nếu không gợi ý. */
    public record ChatReply(String reply, String specialty, boolean emergency, List<SuggestedDoctor> doctors,
                            BookingDraft booking) {
        public ChatReply(String reply, String specialty, boolean emergency) {
            this(reply, specialty, emergency, List.of(), null);
        }
    }
}
