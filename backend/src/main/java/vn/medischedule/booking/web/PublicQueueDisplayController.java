package vn.medischedule.booking.web;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import vn.medischedule.booking.dto.DoctorQueueDtos.QueueDisplaySnapshot;
import vn.medischedule.booking.service.QueueDisplayService;

/** Màn hình gọi số công khai tại khu chờ (public theo SecurityConfig: /api/public/**). */
@RestController
@RequestMapping("/api/public/queue-display")
@RequiredArgsConstructor
public class PublicQueueDisplayController {

    private final QueueDisplayService display;

    @GetMapping
    public QueueDisplaySnapshot snapshot(@RequestParam(required = false) Long specialtyId,
                                         @RequestParam(required = false) Long roomId) {
        return display.snapshot(specialtyId, roomId);
    }

    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> stream(HttpServletRequest req) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header("X-Accel-Buffering", "no")
                .body(display.subscribe(req.getRemoteAddr()));
    }
}
