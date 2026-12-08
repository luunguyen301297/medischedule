package vn.medischedule.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import vn.medischedule.ai.dto.AiChatDtos.ChatMessage;
import vn.medischedule.ai.dto.AiChatDtos.ChatReply;
import vn.medischedule.billing.dto.BillingDtos.SpecialtyFeeRow;
import vn.medischedule.billing.service.PriceListService;
import vn.medischedule.clinic.dto.ClinicDtos.PublicDoctor;
import vn.medischedule.clinic.dto.ClinicDtos.SpecialtyOption;
import vn.medischedule.clinic.service.ClinicCatalogService;
import vn.medischedule.cms.service.SiteContentService;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.schedule.dto.ScheduleDtos.WorkShiftResponse;
import vn.medischedule.schedule.service.WorkScheduleService;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;

import java.text.Normalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Trợ lý AI trang chủ: gọi LLM local (Ollama, API tương thích OpenAI) để trả lời và gợi ý chuyên khoa. Không lưu hội
 * thoại; trình duyệt gửi kèm lịch sử.
 */
@Slf4j
@Service
public class AiChatService {

    static final int MAX_PER_IP = 20;
    static final Duration WINDOW = Duration.ofMinutes(10);
    private static final int PURGE_AT = 10_000;

    /**
     * Dấu hiệu cấp cứu, viết không dấu để khớp cả khi khách gõ không dấu. Model nhỏ từng gợi ý sai khoa cho "đau ngực,
     * khó thở" nên cảnh báo cấp cứu không phụ thuộc model.
     * ponytail: danh sách từ khoá thô, cần độ phủ cao hơn thì thay bằng bộ phân loại riêng.
     */
    private static final List<String> RED_FLAGS = List.of(
            "dau nguc", "tuc nguc", "kho tho", "ngat tho", "co giat", "bat tinh", "ngat xiu", "ngat di",
            "yeu liet", "liet nua nguoi", "liet tay", "liet chan", "meo mieng", "noi ngong", "non ra mau", "ho ra mau",
            "chay mau nhieu", "tu sat", "muon chet", "soc phan ve", "dot quy", "dau tim", "nhoi mau",
            "mat thi luc", "nhin mo dot ngot", "dot ngot nhin mo", "tu nhien nhin mo", "dot nhien nhin mo",
            "mu dot ngot", "khong nhin thay gi",
            "bong troc tung mang", "bong troc dien rong", "bong da dien rong", "phong rop toan than", "phong rop khap nguoi");

    /** Ảnh sau khi trình duyệt thu nhỏ (~768 px JPEG) thường 100-300 KB; chặn ảnh gốc gửi thẳng. */
    static final int MAX_IMAGE_BYTES = 1_500_000;
    private static final String TAG_START = "[[";
    private static final Pattern TAG = Pattern.compile(
            "\\[\\[\\s*KHOA\\s*:\\s*([^;\\]]*?)\\s*;\\s*CAP_CUU\\s*:\\s*(CO|KHONG)\\s*]]", Pattern.CASE_INSENSITIVE);

    private final ClinicCatalogService catalog;
    private final PriceListService prices;
    private final WorkScheduleService schedule;
    private final SiteContentService siteContent;
    private final ObjectMapper json;
    private final RestClient http;
    private final String model;
    /** Nội dung resources/ai/symptom-guide.md (đọc một lần lúc khởi động). */
    private final String symptomGuide;
    /** Nội dung resources/ai/image-guide.md, chỉ ghép vào prompt khi khách gửi kèm ảnh. */
    private final String imageGuide;
    private final Map<String, ArrayDeque<Instant>> hits = new ConcurrentHashMap<>();

    /** Đổi được trong test. */
    Clock clock = Clock.systemUTC();

    public AiChatService(ClinicCatalogService catalog, PriceListService prices, WorkScheduleService schedule,
                         SiteContentService siteContent, ObjectMapper json,
                         @Value("${app.ai.base-url:http://localhost:11440/v1}") String baseUrl,
                         @Value("${app.ai.model:gemma4:e4b}") String model) {
        // ponytail: RestClient dựng tại chỗ vì chỉ module này gọi ra ngoài; thêm client khác thì tách bean cấu hình chung
        this.catalog = catalog;
        this.prices = prices;
        this.schedule = schedule;
        this.siteContent = siteContent;
        this.json = json;
        this.model = model;
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(Duration.ofSeconds(3));
        rf.setReadTimeout(Duration.ofSeconds(180)); // CPU, lần đầu: nạp model + đọc prompt + xử lý ảnh (~11 s) có thể quá 90 s
        this.http = RestClient.builder().baseUrl(baseUrl).requestFactory(rf).build();
        this.symptomGuide = resource("ai/symptom-guide.md");
        this.imageGuide = withoutComments(resource("ai/image-guide.md"));
    }

    private static String resource(String path) {
        try {
            return new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Thiếu resources/" + path, e);
        }
    }

    /** Bỏ dòng ghi chú "# ..." (giữ tiêu đề "## ..."). */
    static String withoutComments(String raw) {
        return raw.lines().filter(l -> !(l.strip().startsWith("#") && !l.strip().startsWith("##")))
                .collect(Collectors.joining("\n")).strip();
    }

    /** Một lượt hỏi đã qua kiểm tra: request gửi Ollama + dữ liệu để đọc thẻ cuối câu trả lời. */
    public record Turn(List<Map<String, Object>> messages, List<SpecialtyOption> specialties, String lastQuestion) {}

    /**
     * Kiểm tin cuối + ảnh + rate limit + dựng prompt. Ném ApiException TRƯỚC khi mở stream, để lỗi vẫn là JSON 400 / 429.
     * {@code image}: base64 (không tiền tố) gắn vào câu hỏi cuối; chỉ nằm trong request gửi Ollama, không lưu, không log.
     */
    public Turn prepare(List<ChatMessage> messages, String image, String ip) {
        String last = messages.get(messages.size() - 1).content();
        if (!"user".equals(messages.get(messages.size() - 1).role())) {
            throw ApiException.badRequest("VALIDATION", "Tin cuối phải là câu hỏi của bạn");
        }
        checkRate(ip); // trước khi giải mã ảnh: request ảnh hỏng cũng bị tính vào giới hạn
        String imageUrl = image == null || image.isBlank() ? null : imageDataUrl(image);
        List<SpecialtyOption> specialties = catalog.activeSpecialtyOptions();
        List<Map<String, Object>> msgs = new ArrayList<>();
        String system = systemPrompt(specialties, symptomGuide(symptomGuide, specialties), clinicInfo());
        // Hướng dẫn xem ảnh chỉ gửi khi có ảnh: gửi cả cho câu chữ thì prompt gần chạm giới hạn 4096 token và câu đầu
        // sau khởi động quá read timeout trên CPU
        if (imageUrl != null) system += "\n\n" + imageGuide;
        msgs.add(Map.of("role", "system", "content", system));
        for (int i = 0; i < messages.size(); i++) {
            ChatMessage m = messages.get(i);
            Object content = imageUrl != null && i == messages.size() - 1
                    // Dạng nhiều phần của OpenAI: Ollama chuyển ảnh cho model có khả năng vision
                    ? List.of(Map.of("type", "text", "text", m.content()),
                              Map.of("type", "image_url", "image_url", Map.of("url", imageUrl)))
                    : m.content();
            msgs.add(Map.of("role", m.role(), "content", content));
        }
        return new Turn(msgs, specialties, last);
    }

    /**
     * Kiểm ảnh khách gửi: base64 hợp lệ, ≤ {@link #MAX_IMAGE_BYTES}, đúng chữ ký JPEG / PNG / WebP (không tin tên file hay
     * MIME trình duyệt gửi). Trả data URL để gửi Ollama.
     */
    static String imageDataUrl(String base64) {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(base64.strip());
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("INVALID_IMAGE", "Ảnh không hợp lệ, vui lòng chọn lại");
        }
        if (bytes.length > MAX_IMAGE_BYTES) {
            throw ApiException.badRequest("IMAGE_TOO_LARGE", "Ảnh quá lớn, vui lòng chọn ảnh khác");
        }
        String mime = imageMime(bytes);
        if (mime == null) {
            throw ApiException.badRequest("INVALID_IMAGE", "Chỉ nhận ảnh JPG, PNG hoặc WebP");
        }
        return "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(bytes);
    }

    private static String imageMime(byte[] b) {
        if (b.length > 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return "image/jpeg";
        if (b.length > 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "image/png";
        if (b.length > 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "image/webp";
        return null;
    }

    /**
     * Làm nóng khi backend khởi động: gửi sẵn system prompt để Ollama nạp model và cache prompt. Không có bước này, câu
     * hỏi đầu tiên trên CPU phải chờ nạp model + đọc ~2.500 token prompt, có thể quá read timeout. Lỗi (Ollama chưa
     * bật...) chỉ ghi log; chạy trên virtual thread nên không làm chậm khởi động.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void warmUp() {
        Thread.ofVirtual().name("ai-warmup").start(() -> {
            try {
                List<SpecialtyOption> specialties = catalog.activeSpecialtyOptions();
                String system = systemPrompt(specialties, symptomGuide(symptomGuide, specialties), clinicInfo());
                Map<String, Object> req = Map.of("model", model, "max_tokens", 1, "stream", false,
                        "reasoning_effort", "none",
                        "messages", List.of(Map.of("role", "system", "content", system),
                                Map.of("role", "user", "content", "Xin chào")));
                long t0 = System.nanoTime();
                http.post().uri("/chat/completions").contentType(MediaType.APPLICATION_JSON).body(req).retrieve()
                        .toBodilessEntity();
                log.info("Đã làm nóng trợ lý AI ({} s)", (System.nanoTime() - t0) / 1_000_000_000);
            } catch (RuntimeException e) {
                log.info("Bỏ qua làm nóng trợ lý AI: {}", e.getMessage());
            }
        });
    }

    public ChatReply chat(List<ChatMessage> messages, String image, String ip) {
        Turn turn = prepare(messages, image, ip);
        try {
            JsonNode res = http.post().uri("/chat/completions").contentType(MediaType.APPLICATION_JSON)
                    .body(request(turn, false)).retrieve().body(JsonNode.class);
            String text = res == null ? null : res.path("choices").path(0).path("message").path("content").asText(null);
            if (text == null || text.isBlank()) throw new RestClientException("empty completion");
            return finish(text, turn);
        } catch (RestClientException e) {
            throw unavailable(e);
        }
    }

    /**
     * Như {@link #chat} nhưng đẩy từng đoạn chữ qua {@code onDelta} ngay khi model sinh ra (phần thẻ {@code [[...]]}
     * cuối câu bị giữ lại), rồi trả kết quả đầy đủ. Chạy blocking: gọi trên thread riêng.
     */
    public ChatReply stream(Turn turn, Consumer<String> onDelta) {
        try {
            String full = http.post().uri("/chat/completions").contentType(MediaType.APPLICATION_JSON)
                    .body(request(turn, true))
                    .exchange((req, res) -> {
                        if (res.getStatusCode().isError()) {
                            // Giữ body lỗi của Ollama ("model ... not found", "requires more system memory") để báo đúng nguyên nhân
                            throw new RestClientException("Ollama " + res.getStatusCode() + " "
                                    + new String(res.getBody().readAllBytes(), StandardCharsets.UTF_8));
                        }
                        StringBuilder sb = new StringBuilder();
                        int sent = 0;
                        try (BufferedReader in = new BufferedReader(
                                new InputStreamReader(res.getBody(), StandardCharsets.UTF_8))) {
                            for (String line; (line = in.readLine()) != null; ) {
                                if (!line.startsWith("data:")) continue;
                                String data = line.substring(5).trim();
                                if (data.equals("[DONE]")) break;
                                sb.append(json.readTree(data).path("choices").path(0).path("delta").path("content").asText(""));
                                String visible = visiblePart(sb);
                                if (visible.length() > sent) {
                                    onDelta.accept(visible.substring(sent));
                                    sent = visible.length();
                                }
                            }
                        }
                        return sb.toString();
                    });
            if (full == null || full.isBlank()) throw new RestClientException("empty completion");
            return finish(full, turn);
        } catch (RestClientException e) {
            throw unavailable(e);
        }
    }

    private Map<String, Object> request(Turn turn, boolean stream) {
        return Map.of(
                "model", model,
                "messages", turn.messages(),
                "temperature", 0.2,
                "reasoning_effort", "none", // tắt chế độ suy luận: ~5 giây thay vì vài phút trên CPU
                "stream", stream);
    }

    private ChatReply finish(String text, Turn turn) {
        ChatReply parsed = parse(text, turn.specialties());
        // Chỉ quét tin cuối: quét cả lịch sử thì mọi câu sau một lần "đau ngực" đều bị gắn cảnh báo. Hỏi tiếp có ngữ cảnh
        // ("vậy khám khoa nào") thì model thấy lịch sử và tự báo cấp cứu.
        boolean emergency = parsed.emergency() || hasRedFlag(turn.lastQuestion());
        return new ChatReply(parsed.reply(), parsed.specialty(), emergency);
    }

    static ApiException unavailable(RuntimeException e) {
        String detail = e instanceof RestClientResponseException r
                ? r.getStatusCode() + " " + r.getResponseBodyAsString() : String.valueOf(e.getMessage());
        Cause cause = cause(e, detail);
        log.warn("AI chat lỗi ({}): {} — {}", cause, detail, cause.fix);
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_UNAVAILABLE", cause.message);
    }

    /** Nguyên nhân lỗi gọi Ollama: câu cho khách + cách sửa ghi vào log cho người chạy máy chủ. */
    enum Cause {
        NOT_RUNNING("Trợ lý AI chưa được bật, vui lòng thử lại sau",
                "Ollama không chạy: docker compose up -d ollama (kiểm AI_BASE_URL / OLLAMA_PORT)"),
        MODEL_MISSING("Trợ lý AI đang được cài đặt, vui lòng thử lại sau ít phút",
                "Chưa có model: xem docker compose logs -f ollama-init, chờ dòng success"),
        OUT_OF_MEMORY("Máy chủ không đủ bộ nhớ để chạy trợ lý AI",
                "Thiếu RAM cho model: tăng RAM cấp cho Docker Desktop (WSL2 mặc định ~50% RAM máy), cần ~8 GB trống"),
        TIMEOUT("Trợ lý AI phản hồi quá lâu, vui lòng thử lại",
                "Quá read timeout: CPU chậm hoặc đang nạp model, thử lại sau khi log có dòng 'Đã làm nóng trợ lý AI'"),
        OTHER("Trợ lý AI đang bận, vui lòng thử lại sau ít phút", "xem chi tiết lỗi ở trên và docker compose logs ollama");

        final String message;
        final String fix;

        Cause(String message, String fix) {
            this.message = message;
            this.fix = fix;
        }
    }

    // ponytail: khớp chữ trong thông báo lỗi của Ollama; Ollama đổi câu chữ thì rơi về OTHER (vẫn có log chi tiết)
    static Cause cause(Throwable e, String detail) {
        String d = detail.toLowerCase(Locale.ROOT);
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof ConnectException) return Cause.NOT_RUNNING;
            if (t instanceof SocketTimeoutException) {
                String m = String.valueOf(t.getMessage()).toLowerCase(Locale.ROOT);
                return m.contains("connect") ? Cause.NOT_RUNNING : Cause.TIMEOUT;
            }
        }
        if (d.contains("model") && d.contains("not found")) return Cause.MODEL_MISSING;
        if (d.contains("memory") || d.contains("runner process has terminated")) return Cause.OUT_OF_MEMORY;
        return Cause.OTHER;
    }

    /** Phần chữ được gửi cho khách: cắt từ thẻ {@code [[} trở đi; dấu {@code [} cuối có thể là nửa đầu thẻ nên giữ lại. */
    static String visiblePart(CharSequence full) {
        String s = full.toString();
        int tag = s.indexOf(TAG_START);
        if (tag >= 0) return s.substring(0, tag);
        return s.endsWith("[") ? s.substring(0, s.length() - 1) : s;
    }

    static String systemPrompt(List<SpecialtyOption> specialties, String symptomGuide, String clinicInfo) {
        String names = specialties.stream().map(SpecialtyOption::name).collect(Collectors.joining(", "));
        return """
                Bạn là trợ lý của phòng khám MediSchedule, trả lời bằng tiếng Việt, thân thiện, ngắn gọn (tối đa 5 câu).

                Nhiệm vụ 1 — khách mô tả triệu chứng:
                - Chọn MỘT chuyên khoa CHỈ trong danh sách: %s. Dựa vào "Hướng dẫn triệu chứng" bên dưới.
                - Người bệnh là trẻ em (dưới 16 tuổi, "con tôi", "bé") thì chọn Nhi nếu có trong danh sách.
                - Câu trả lời gồm: vì sao hợp khoa đó (một câu, không chẩn đoán tên bệnh chắc chắn), nên khám sớm cỡ nào theo
                  "Mức độ khẩn", và dấu hiệu nặng hơn thì cần đi cấp cứu. Kết bằng lời mời đặt lịch.
                - Chỉ khi triệu chứng quá mơ hồ (theo mục "Khi nào hỏi lại") thì hỏi lại đúng một câu, KHOA: KHONG.
                Nhiệm vụ 2 — câu hỏi về phòng khám (địa chỉ, giờ, ca khám, giá, bác sĩ): CHỈ dựa vào "Thông tin phòng khám";
                không có thì nói không rõ và mời gọi hotline. Không bịa giá hay tên bác sĩ.

                Không khẳng định chắc chắn khách mắc bệnh gì, không kê thuốc hay liều thuốc.
                Khách ĐANG có dấu hiệu nguy hiểm (đau ngực dữ dội, khó thở, co giật, ngất, méo miệng / yếu nửa người, chảy máu
                nhiều, hoặc các ca "Cấp cứu ngay" trong "Mức độ khẩn") thì CAP_CUU: CO, KHOA: KHONG và khuyên gọi 115 hoặc tới cơ sở cấp cứu gần nhất ngay.
                Ca chỉ cần "khám trong hôm nay hoặc ngày mai", hay câu trả lời chỉ dặn "nếu nặng hơn thì đi cấp cứu", vẫn là
                CAP_CUU: KHONG và vẫn chọn khoa.
                Câu hỏi không liên quan sức khoẻ hay phòng khám thì từ chối lịch sự.

                Định dạng: viết như một tin nhắn bình thường, đúng chính tả, viết hoa đầu câu (văn xuôi; không JSON, không
                markdown, không gạch đầu dòng). Dòng CUỐI CÙNG bắt buộc đúng mẫu, không thêm gì sau nó:
                [[KHOA: <tên khoa đúng như danh sách, hoặc KHONG>; CAP_CUU: <CO hoặc KHONG>]]

                Hướng dẫn triệu chứng:
                %s

                Thông tin phòng khám:
                %s
                """.formatted(names, symptomGuide, clinicInfo.isBlank() ? "(chưa có)" : clinicInfo);
    }

    /**
     * Lọc symptom-guide.md: bỏ dòng ghi chú "# ..."; trong mục "Chọn khoa" chỉ giữ dòng "- Tên khoa: ..." của khoa đang
     * hoạt động, để model không gợi ý khoa đã ngừng.
     */
    static String symptomGuide(String raw, List<SpecialtyOption> active) {
        Set<String> names = active.stream().map(o -> o.name().toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
        StringBuilder sb = new StringBuilder();
        boolean pickSection = false;
        for (String line : raw.split("\\R")) {
            String t = line.strip();
            if (t.startsWith("#") && !t.startsWith("##")) continue;
            if (t.startsWith("##")) pickSection = t.toLowerCase(Locale.ROOT).contains("chọn khoa");
            if (pickSection && t.startsWith("- ") && t.indexOf(':') > 2
                    && !names.contains(t.substring(2, t.indexOf(':')).strip().toLowerCase(Locale.ROOT))) continue;
            sb.append(line).append('\n');
        }
        return sb.toString().strip();
    }

    /**
     * Thông tin phòng khám đọc thẳng từ DB mỗi lần hỏi: admin sửa giá / bác sĩ / trang chủ là AI dùng ngay. Lỗi đọc thì
     * vẫn trả lời được (chỉ thiếu phần này).
     * ponytail: ~4 truy vấn nhỏ mỗi câu hỏi, không cache; chậm (so với vài giây của model thì không đáng kể) mới thêm cache.
     */
    private String clinicInfo() {
        try {
            return formatClinicInfo(siteContent.get("homepage").path("intro"), schedule.activeShifts(),
                    prices.bySpecialty(), catalog.publicDoctors());
        } catch (RuntimeException e) {
            log.warn("Không đọc được thông tin phòng khám cho AI: {}", e.getMessage());
            return "";
        }
    }

    static String formatClinicInfo(JsonNode intro, List<WorkShiftResponse> shifts, List<SpecialtyFeeRow> fees,
                                   List<PublicDoctor> doctors) {
        StringBuilder sb = new StringBuilder();
        line(sb, "Địa chỉ", intro.path("address").asText(""));
        line(sb, "Hotline", intro.path("hotline").asText(""));
        line(sb, "Giờ làm việc", intro.path("workingHours").asText(""));
        line(sb, "Ca khám", shifts.stream()
                .map(s -> "%s %s–%s".formatted(s.name(), hhmm(s.startTime()), hhmm(s.endTime())))
                .collect(Collectors.joining(", ")));
        line(sb, "Đặt lịch", "trên trang chủ (form \"Đặt lịch khám\") hoặc gọi hotline; không thu phí đặt lịch");

        Map<String, List<String>> bySpecialty = new LinkedHashMap<>();
        doctors.stream().filter(d -> d.specialtyName() != null).forEach(d -> bySpecialty
                .computeIfAbsent(d.specialtyName(), k -> new ArrayList<>())
                .add(d.fullName() + (d.acceptsDesignation() ? " (nhận chỉ định)" : "")));
        List<SpecialtyFeeRow> active = fees.stream().filter(SpecialtyFeeRow::specialtyActive).toList();
        if (!active.isEmpty()) {
            sb.append("Theo chuyên khoa (phí khám; phí chỉ định bác sĩ khi khách chọn đích danh bác sĩ; bác sĩ):\n");
            for (SpecialtyFeeRow f : active) {
                List<String> docs = bySpecialty.getOrDefault(f.specialtyName(), List.of());
                sb.append("- ").append(f.specialtyName())
                        .append(": phí khám ").append(money(f.consultFee()))
                        .append("; phí chỉ định ").append(money(f.designationFee()))
                        .append("; bác sĩ: ").append(docs.isEmpty() ? "chưa có" : String.join(", ", docs))
                        .append('\n');
            }
        }
        return sb.toString().trim();
    }

    private static void line(StringBuilder sb, String label, String value) {
        if (value != null && !value.isBlank()) sb.append(label).append(": ").append(value.trim()).append('\n');
    }

    private static String hhmm(java.time.LocalTime t) {
        return t == null ? "?" : "%02d:%02d".formatted(t.getHour(), t.getMinute());
    }

    /** 100000 → "100.000đ"; null → chưa có giá. */
    static String money(BigDecimal v) {
        if (v == null) return "chưa có giá";
        return String.format(Locale.ROOT, "%,d", v.longValue()).replace(',', '.') + "đ";
    }

    /**
     * Tách câu trả lời và thẻ cuối {@code [[KHOA: ...; CAP_CUU: CO|KHONG]]}. Thiếu / hỏng thẻ → không gợi ý khoa, không
     * báo cấp cứu (từ khoá cứng vẫn bắt ca nguy hiểm). Khoa không có trong danh sách đang hoạt động → null.
     */
    static ChatReply parse(String content, List<SpecialtyOption> specialties) {
        String reply = visiblePart(content).strip();
        Matcher m = TAG.matcher(content);
        if (!m.find()) {
            // Model nhỏ đôi khi quên dòng thẻ: câu trả lời nhắc đúng MỘT khoa đang hoạt động thì dùng khoa đó; nhắc nhiều
            // khoa thì không đoán. Cấp cứu vẫn có từ khoá cứng trong finish().
            String lower = reply.toLowerCase(Locale.ROOT);
            List<String> named = specialties.stream().map(SpecialtyOption::name)
                    .filter(n -> lower.contains(n.toLowerCase(Locale.ROOT))).toList();
            return new ChatReply(reply, named.size() == 1 ? named.get(0) : null, false);
        }
        String want = m.group(1).strip();
        String specialty = specialties.stream().map(SpecialtyOption::name)
                .filter(n -> n.equalsIgnoreCase(want)).findFirst().orElse(null);
        return new ChatReply(reply, specialty, m.group(2).equalsIgnoreCase("CO"));
    }

    static boolean hasRedFlag(String text) {
        String s = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replace('đ', 'd');
        return RED_FLAGS.stream().anyMatch(s::contains);
    }

    /** Tối đa {@link #MAX_PER_IP} câu / {@link #WINDOW} mỗi IP; đếm trong bộ nhớ (cùng cách BookingRateLimiter). */
    // ponytail: không giới hạn đồng thời toàn cục (mỗi request giữ thread tới 90 giây); đủ cho demo, mở công khai thì thêm semaphore
    void checkRate(String ip) {
        Instant now = clock.instant();
        Instant cutoff = now.minus(WINDOW);
        if (hits.size() > PURGE_AT) {
            hits.entrySet().removeIf(e -> {
                synchronized (e.getValue()) {
                    return e.getValue().isEmpty() || !e.getValue().peekLast().isAfter(cutoff);
                }
            });
        }
        ArrayDeque<Instant> q = hits.computeIfAbsent(ip == null ? "?" : ip, k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && !q.peekFirst().isAfter(cutoff)) q.pollFirst();
            if (q.size() >= MAX_PER_IP) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                        "Bạn hỏi quá nhanh, vui lòng chờ một lát rồi thử lại");
            }
            q.addLast(now);
        }
    }
}
