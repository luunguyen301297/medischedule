package vn.medischedule.ai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import vn.medischedule.ai.dto.AiChatDtos.ChatMessage;
import vn.medischedule.ai.dto.AiChatDtos.ChatReply;
import vn.medischedule.billing.dto.BillingDtos.SpecialtyFeeRow;
import vn.medischedule.clinic.dto.ClinicDtos.PublicDoctor;
import vn.medischedule.schedule.dto.ScheduleDtos.WorkShiftResponse;
import vn.medischedule.clinic.dto.ClinicDtos.SpecialtyOption;
import vn.medischedule.common.exception.ApiException;

import java.math.BigDecimal;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AiChatServiceTest {

    private static final List<SpecialtyOption> SPECIALTIES =
            List.of(new SpecialtyOption(1L, "Tim mạch"), new SpecialtyOption(2L, "Da liễu"));

    // catalog null: các case dưới không gọi tới danh sách chuyên khoa / Ollama
    private final AiChatService service = new AiChatService(null, null, null, null, new ObjectMapper(), "http://localhost:1", "m");

    @Test
    void parse_readsTrailingTag_keepsSpecialtyOnlyWhenInActiveList() {
        ChatReply ok = AiChatService.parse("Bạn nên khám Tim mạch.\n[[KHOA: tim mạch; CAP_CUU: KHONG]]", SPECIALTIES);
        assertThat(ok).isEqualTo(new ChatReply("Bạn nên khám Tim mạch.", "Tim mạch", false));

        ChatReply invented = AiChatService.parse("Gọi 115 ngay.\n[[ KHOA : Thần kinh ; CAP_CUU : CO ]]", SPECIALTIES);
        assertThat(invented).isEqualTo(new ChatReply("Gọi 115 ngay.", null, true));

        ChatReply none = AiChatService.parse("Bạn đau ở đâu ạ?\n[[KHOA: KHONG; CAP_CUU: KHONG]]", SPECIALTIES);
        assertThat(none).isEqualTo(new ChatReply("Bạn đau ở đâu ạ?", null, false));
    }

    @Test
    void parse_withoutOrBrokenTag_guessesOnlyWhenExactlyOneSpecialtyNamed() {
        assertThat(AiChatService.parse("  Xin chào, tôi giúp gì được?  ", SPECIALTIES))
                .isEqualTo(new ChatReply("Xin chào, tôi giúp gì được?", null, false));
        assertThat(AiChatService.parse("Khám Da liễu nhé. [[KHOA: Da liễu", SPECIALTIES))
                .isEqualTo(new ChatReply("Khám Da liễu nhé.", "Da liễu", false));
        assertThat(AiChatService.parse("Bạn nên đưa bé khám tại khoa tim mạch hôm nay.", SPECIALTIES).specialty())
                .isEqualTo("Tim mạch");
        assertThat(AiChatService.parse("Có thể khám Tim mạch hoặc Da liễu.", SPECIALTIES).specialty()).isNull();
    }

    @Test
    void visiblePart_hidesTagAndPossibleTagStartWhileStreaming() {
        assertThat(AiChatService.visiblePart("Bạn nên khám")).isEqualTo("Bạn nên khám");
        assertThat(AiChatService.visiblePart("Bạn nên khám.\n[")).isEqualTo("Bạn nên khám.\n");
        assertThat(AiChatService.visiblePart("Bạn nên khám.\n[[KHO")).isEqualTo("Bạn nên khám.\n");
        assertThat(AiChatService.visiblePart("A [[KHOA: Nhi; CAP_CUU: KHONG]]")).isEqualTo("A ");
    }

    @Test
    void redFlags_matchWithOrWithoutDiacritics_butNotLookalikes() {
        assertThat(AiChatService.hasRedFlag("Tôi bị ĐAU NGỰC và khó thở")).isTrue();
        assertThat(AiChatService.hasRedFlag("con toi bi co giat")).isTrue();
        assertThat(AiChatService.hasRedFlag("Mắt phải tự nhiên nhìn mờ hẳn từ sáng nay")).isTrue();
        assertThat(AiChatService.hasRedFlag("Nhìn mờ, nhìn xa không rõ")).isFalse();
        assertThat(AiChatService.hasRedFlag("Da phồng rộp, bong tróc từng mảng lớn sau khi uống thuốc")).isTrue();
        assertThat(AiChatService.hasRedFlag("Da đầu bong vảy trắng")).isFalse();
        assertThat(AiChatService.hasRedFlag("Liệt kê giúp tôi các khoa")).isFalse();
        assertThat(AiChatService.hasRedFlag("Uống thuốc từ từ được không")).isFalse();
        assertThat(AiChatService.hasRedFlag("Tôi bị nổi mẩn ngứa")).isFalse();
    }

    @Test
    void chat_rejectsHistoryNotEndingWithUser() {
        assertThatThrownBy(() -> service.chat(List.of(new ChatMessage("assistant", "Chào bạn")), null, "1.1.1.1"))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void imageDataUrl_acceptsJpegPngWebpBySignature() {
        String jpeg = Base64.getEncoder().encodeToString(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2});
        assertThat(AiChatService.imageDataUrl(jpeg)).isEqualTo("data:image/jpeg;base64," + jpeg);
        String png = Base64.getEncoder().encodeToString(new byte[]{(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0});
        assertThat(AiChatService.imageDataUrl(png)).startsWith("data:image/png;base64,");
        String webp = Base64.getEncoder().encodeToString("RIFF\0\0\0\0WEBPVP8 ".getBytes(StandardCharsets.ISO_8859_1));
        assertThat(AiChatService.imageDataUrl(webp)).startsWith("data:image/webp;base64,");
    }

    @Test
    void imageDataUrl_rejectsGarbageWrongTypeAndOversize() {
        assertThatThrownBy(() -> AiChatService.imageDataUrl("không phải base64!"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("INVALID_IMAGE"));
        String pdf = Base64.getEncoder().encodeToString("%PDF-1.7 xxxxxxxx".getBytes(StandardCharsets.ISO_8859_1));
        assertThatThrownBy(() -> AiChatService.imageDataUrl(pdf))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("INVALID_IMAGE"));
        byte[] big = new byte[AiChatService.MAX_IMAGE_BYTES + 1];
        big[0] = (byte) 0xFF; big[1] = (byte) 0xD8; big[2] = (byte) 0xFF;
        assertThatThrownBy(() -> AiChatService.imageDataUrl(Base64.getEncoder().encodeToString(big)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("IMAGE_TOO_LARGE"));
    }

    @Test
    void imageGuide_realFileDropsCommentsKeepsSections() throws Exception {
        String raw = new org.springframework.core.io.ClassPathResource("ai/image-guide.md")
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        String g = AiChatService.withoutComments(raw);
        assertThat(g).startsWith("## Nhiệm vụ 3").contains("Hình ảnh → khả năng thường gặp", "[[KHOA: Da liễu")
                .doesNotContain("Sửa xong khởi động lại backend");
    }

    @Test
    void checkRate_allows20PerIpPer10Minutes() {
        Instant t0 = Instant.parse("2026-12-02T00:00:00Z");
        service.clock = Clock.fixed(t0, ZoneOffset.UTC);
        for (int i = 0; i < AiChatService.MAX_PER_IP; i++) service.checkRate("1.1.1.1");
        assertThatThrownBy(() -> service.checkRate("1.1.1.1"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("RATE_LIMITED"));
        service.checkRate("2.2.2.2"); // IP khác không bị ảnh hưởng

        service.clock = Clock.fixed(t0.plus(AiChatService.WINDOW).plusSeconds(1), ZoneOffset.UTC);
        service.checkRate("1.1.1.1");
    }

    @Test
    void systemPrompt_listsActiveSpecialtiesAndClinicInfo() {
        String p = AiChatService.systemPrompt(SPECIALTIES, "- Da liễu: ngứa", "Hotline: 1900 6868");
        assertThat(p).contains("Tim mạch, Da liễu").contains("Hướng dẫn triệu chứng:\n- Da liễu: ngứa")
                .contains("Thông tin phòng khám:\nHotline: 1900 6868");
        assertThat(AiChatService.systemPrompt(SPECIALTIES, "", "")).contains("(chưa có)");
    }

    @Test
    void symptomGuide_dropsCommentsAndInactiveSpecialtiesOnly() {
        String raw = """
                # ghi chú cho người sửa
                ## Chọn khoa theo triệu chứng
                - Tim mạch: hồi hộp
                - Khoa đã ngừng: gì đó
                - da liễu: ngứa
                ## Mức độ khẩn
                - Nên khám hôm nay: sốt cao
                """;
        String g = AiChatService.symptomGuide(raw, SPECIALTIES);
        assertThat(g).doesNotContain("ghi chú").doesNotContain("Khoa đã ngừng")
                .contains("- Tim mạch: hồi hộp", "- da liễu: ngứa", "## Mức độ khẩn", "- Nên khám hôm nay: sốt cao");
    }

    @Test
    void symptomGuide_realFileCoversEveryActiveSpecialtyLine() throws Exception {
        String raw = new org.springframework.core.io.ClassPathResource("ai/symptom-guide.md")
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        String g = AiChatService.symptomGuide(raw, SPECIALTIES);
        assertThat(g).contains("- Tim mạch:", "- Da liễu:").doesNotContain("- Nhi:").doesNotContain("Cách sửa");
    }

    @Test
    void formatClinicInfo_listsContactShiftsFeesAndDoctorsOfActiveSpecialties() throws Exception {
        var intro = new ObjectMapper().readTree(
                "{\"address\":\"125 Nguyễn Văn Linh\",\"hotline\":\"1900 6868\",\"workingHours\":\"T2 – T7: 7:00 – 20:00\"}");
        var shifts = List.of(new WorkShiftResponse(1L, "Sáng", LocalTime.of(7, 0), LocalTime.of(11, 30), "#000", true));
        var fees = List.of(
                new SpecialtyFeeRow(1L, "Tim mạch", true, new BigDecimal("150000"), new BigDecimal("50000")),
                new SpecialtyFeeRow(2L, "Da liễu", true, null, null),
                new SpecialtyFeeRow(3L, "Khoa đã ngừng", false, new BigDecimal("1"), null));
        var doctors = List.of(
                new PublicDoctor(10L, "BS. An", null, "Tim mạch", null, null, true),
                new PublicDoctor(11L, "BS. Bình", null, "Tim mạch", null, null, false));

        String info = AiChatService.formatClinicInfo(intro, shifts, fees, doctors);

        assertThat(info)
                .contains("Địa chỉ: 125 Nguyễn Văn Linh", "Hotline: 1900 6868", "Giờ làm việc: T2 – T7: 7:00 – 20:00")
                .contains("Ca khám: Sáng 07:00–11:30")
                .contains("- Tim mạch: phí khám 150.000đ; phí chỉ định 50.000đ; bác sĩ: BS. An (nhận chỉ định), BS. Bình")
                .contains("- Da liễu: phí khám chưa có giá; phí chỉ định chưa có giá; bác sĩ: chưa có")
                .doesNotContain("Khoa đã ngừng");
    }

    @Test
    void formatClinicInfo_skipsMissingHomepageFields() {
        String info = AiChatService.formatClinicInfo(new ObjectMapper().createObjectNode(), List.of(), List.of(), List.of());
        assertThat(info).doesNotContain("Địa chỉ").doesNotContain("Ca khám").startsWith("Đặt lịch:");
    }

    @Test
    void unavailable_mapsOllamaFailureToCause() {
        assertThat(cause(new ResourceAccessException("I/O error", new ConnectException("Connection refused"))))
                .isEqualTo(AiChatService.Cause.NOT_RUNNING);
        assertThat(cause(new ResourceAccessException("I/O error", new SocketTimeoutException("Connect timed out"))))
                .isEqualTo(AiChatService.Cause.NOT_RUNNING);
        assertThat(cause(new ResourceAccessException("I/O error", new SocketTimeoutException("Read timed out"))))
                .isEqualTo(AiChatService.Cause.TIMEOUT);
        assertThat(cause(HttpClientErrorException.create(HttpStatus.NOT_FOUND, "Not Found", null,
                "{\"error\":{\"message\":\"model \\\"gemma4:e4b\\\" not found, try pulling it first\"}}".getBytes(StandardCharsets.UTF_8),
                StandardCharsets.UTF_8))).isEqualTo(AiChatService.Cause.MODEL_MISSING);
        // stream(): lỗi HTTP được gói thành RestClientException kèm body
        assertThat(cause(new RestClientException(
                "Ollama 500 INTERNAL_SERVER_ERROR {\"error\":\"model requires more system memory (7.1 GiB) than is available\"}")))
                .isEqualTo(AiChatService.Cause.OUT_OF_MEMORY);
        assertThat(cause(HttpServerErrorException.create(HttpStatus.BAD_GATEWAY, "Bad Gateway", null, new byte[0], null)))
                .isEqualTo(AiChatService.Cause.OTHER);
        assertThat(AiChatService.unavailable(new RestClientException("x")).getMessage())
                .isEqualTo("Trợ lý AI đang bận, vui lòng thử lại sau ít phút");
    }

    private static AiChatService.Cause cause(RuntimeException e) {
        ApiException api = AiChatService.unavailable(e);
        AiChatService.Cause c = java.util.Arrays.stream(AiChatService.Cause.values())
                .filter(x -> x.message.equals(api.getMessage())).findFirst().orElseThrow();
        assertThat(api.getCode()).isEqualTo("AI_UNAVAILABLE");
        return c;
    }
}
