package vn.medischedule.support.web;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Header chung cho stream SSE: không cache, không để nginx đệm (R2). */
final class SseHeaders {

    private SseHeaders() {}

    static ResponseEntity<SseEmitter> wrap(SseEmitter emitter) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noCache())
                .header("X-Accel-Buffering", "no")
                .body(emitter);
    }
}
