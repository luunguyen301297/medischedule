package vn.medischedule.ai.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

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
            @Size(max = 2_100_000, message = "Ảnh quá lớn, vui lòng chọn ảnh khác") String image) {}

    /** {@code specialty}: tên chuyên khoa đang hoạt động AI gợi ý, null nếu không gợi ý. */
    public record ChatReply(String reply, String specialty, boolean emergency) {}
}
