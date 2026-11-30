package vn.medischedule.support.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import vn.medischedule.auth.domain.RoleCode;
import vn.medischedule.auth.security.AuthUser;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.support.dto.SupportDtos.CustomerMessage;
import vn.medischedule.support.dto.SupportDtos.CustomerThread;
import vn.medischedule.support.dto.SupportDtos.SendMessageRequest;
import vn.medischedule.support.service.CustomerIdentity;
import vn.medischedule.support.service.SupportChatService;
import vn.medischedule.support.service.SupportEventHub;

import java.util.regex.Pattern;

/**
 * Chat CSKH phía khách (permitAll): bệnh nhân đăng nhập (JWT PATIENT) hoặc khách vãng lai (header X-Visitor-Token).
 * Không nhận id hội thoại từ client — chủ hội thoại suy ra từ danh tính (AC-13).
 */
@RestController
@RequestMapping("/api/public/support")
@RequiredArgsConstructor
public class SupportCustomerController {

    static final String VISITOR_HEADER = "X-Visitor-Token";
    private static final Pattern UUID = Pattern.compile(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    private final SupportChatService service;
    private final SupportEventHub hub;

    /** Hội thoại của khách + trang tin (cũ → mới). */
    @GetMapping("/conversation")
    public CustomerThread conversation(@AuthenticationPrincipal AuthUser me, HttpServletRequest req,
                                       @RequestParam(required = false) Long before,
                                       @RequestParam(required = false) Integer size) {
        return service.customerThread(identity(me, req), before, size);
    }

    /** Khách gửi tin. */
    @PostMapping("/messages")
    @ResponseStatus(HttpStatus.CREATED)
    public CustomerMessage send(@AuthenticationPrincipal AuthUser me, HttpServletRequest req,
                                @Valid @RequestBody SendMessageRequest body) {
        return service.sendAsCustomer(identity(me, req), req.getRemoteAddr(), body.body());
    }

    /** Khách đã đọc hết tin trả lời. */
    @PostMapping("/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void read(@AuthenticationPrincipal AuthUser me, HttpServletRequest req) {
        service.markCustomerRead(identity(me, req));
    }

    /** SSE: tin mới của khách (event 'message'). */
    @GetMapping(value = "/stream", produces = "text/event-stream")
    public ResponseEntity<SseEmitter> stream(@AuthenticationPrincipal AuthUser me, HttpServletRequest req) {
        CustomerIdentity who = identity(me, req);
        return SseHeaders.wrap(hub.subscribeCustomer(who.channelKey(), req.getRemoteAddr()));
    }

    /**
     * JWT PATIENT → bệnh nhân; JWT vai trò khác → 403 (AC-12); có Authorization mà token hỏng / hết hạn → 401 để FE đưa về
     * đăng nhập, không âm thầm thành khách vãng lai (TL Action Item 1); không đăng nhập → bắt buộc mã UUID.
     */
    static CustomerIdentity identity(AuthUser me, HttpServletRequest req) {
        if (me != null) {
            if (!RoleCode.PATIENT.equals(me.role())) {
                throw new ApiException(HttpStatus.FORBIDDEN, "SUPPORT_CUSTOMER_ONLY",
                        "Chỉ khách hàng mới dùng được ô chat CSKH");
            }
            return CustomerIdentity.patient(me.id());
        }
        String authz = req.getHeader(HttpHeaders.AUTHORIZATION);
        if (authz != null && !authz.isBlank()) {
            throw ApiException.unauthorized("UNAUTHORIZED", "Chưa đăng nhập hoặc phiên đã hết hạn");
        }
        String token = req.getHeader(VISITOR_HEADER);
        if (token == null || !UUID.matcher(token).matches()) {
            throw ApiException.badRequest("VISITOR_TOKEN_REQUIRED", "Thiếu mã khách truy cập");
        }
        return CustomerIdentity.visitor(token);
    }
}
