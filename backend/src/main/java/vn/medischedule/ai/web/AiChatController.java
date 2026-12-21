package vn.medischedule.ai.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import vn.medischedule.ai.dto.AiChatDtos.ChatReply;
import vn.medischedule.ai.dto.AiChatDtos.ChatRequest;
import vn.medischedule.ai.service.AiChatService;
import vn.medischedule.auth.security.AuthUser;
import vn.medischedule.common.exception.ApiException;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Trợ lý AI ở trang chủ (public theo SecurityConfig: /api/public/**). */
@Slf4j
@RestController
@RequestMapping("/api/public/ai")
@RequiredArgsConstructor
public class AiChatController {

    /** Lớn hơn read timeout 180 s của AiChatService: lần đầu nạp model + ảnh + sinh câu trả lời trên CPU. */
    private static final long STREAM_TIMEOUT_MS = 240_000;
    // ponytail: mỗi stream một virtual thread, giới hạn bởi rate limit 20 câu / 10 phút / IP; mở công khai thì thêm
    // semaphore giới hạn số stream đồng thời toàn hệ thống.
    private static final ExecutorService WORKERS = Executors.newVirtualThreadPerTaskExecutor();

    private final AiChatService service;

    /** Trả cả câu một lần (dùng cho scripts/ai_eval.py). */
    @PostMapping("/chat")
    public ChatReply chat(@Valid @RequestBody ChatRequest body, HttpServletRequest http,
                          @AuthenticationPrincipal AuthUser me) {
        // remoteAddr, không đọc X-Forwarded-For do client tự gửi được
        return service.chat(body.messages(), body.image(), http.getRemoteAddr(), me,
                Boolean.TRUE.equals(body.usePatientContext()));
    }

    /**
     * Hiện chữ dần: event {@code delta {text}} nhiều lần rồi {@code done {reply, specialty, emergency, doctors, booking}}; lỗi khi đang sinh
     * → {@code error {code, message}}. Lỗi đầu vào / rate limit ném trước khi mở stream nên vẫn là JSON 400 / 429.
     */
    @PostMapping(path = "/chat/stream", produces = {MediaType.TEXT_EVENT_STREAM_VALUE, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<SseEmitter> stream(@Valid @RequestBody ChatRequest body, HttpServletRequest http,
                                             @AuthenticationPrincipal AuthUser me) {
        AiChatService.Turn turn = service.prepare(body.messages(), body.image(), http.getRemoteAddr(), me,
                Boolean.TRUE.equals(body.usePatientContext()));
        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MS);
        WORKERS.execute(() -> {
            try {
                ChatReply reply = service.stream(turn, text -> send(emitter, "delta", Map.of("text", text)));
                send(emitter, "done", reply);
                emitter.complete();
            } catch (ApiException e) {
                send(emitter, "error", Map.of("code", e.getCode(), "message", e.getMessage()));
                emitter.complete();
            } catch (RuntimeException e) {
                if (e instanceof ClientGone || e.getCause() instanceof ClientGone) {
                    // Khách đóng khung / tải lại trang giữa chừng: bỏ dở, không cần báo
                    emitter.complete();
                    return;
                }
                log.warn("AI stream lỗi", e);
                emitter.completeWithError(e);
            }
        });
        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_EVENT_STREAM)
                .cacheControl(CacheControl.noCache())
                .header("X-Accel-Buffering", "no") // không để nginx đệm, chữ mới hiện dần được
                .body(emitter);
    }

    private static void send(SseEmitter emitter, String event, Object data) {
        try {
            emitter.send(SseEmitter.event().name(event).data(data, MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException e) {
            throw new ClientGone();
        }
    }

    /** Kết nối tới khách đã đóng: dừng đọc tiếp từ Ollama. */
    private static final class ClientGone extends RuntimeException {
        ClientGone() {
            super(null, null, false, false);
        }
    }
}
