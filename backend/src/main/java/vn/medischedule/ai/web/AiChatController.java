package vn.medischedule.ai.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.medischedule.ai.dto.AiChatDtos.ChatReply;
import vn.medischedule.ai.dto.AiChatDtos.ChatRequest;
import vn.medischedule.ai.service.AiChatService;

/** Trợ lý AI ở trang chủ (public theo SecurityConfig: /api/public/**). */
@RestController
@RequestMapping("/api/public/ai")
@RequiredArgsConstructor
public class AiChatController {

    private final AiChatService service;

    @PostMapping("/chat")
    public ChatReply chat(@Valid @RequestBody ChatRequest body, HttpServletRequest http) {
        // remoteAddr, không đọc X-Forwarded-For do client tự gửi được
        return service.chat(body.messages(), http.getRemoteAddr());
    }
}
