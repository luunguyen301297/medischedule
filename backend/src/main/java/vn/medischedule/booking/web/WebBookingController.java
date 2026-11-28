package vn.medischedule.booking.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.medischedule.auth.security.AuthUser;
import vn.medischedule.booking.dto.AppointmentDtos.GuestBookingRequest;
import vn.medischedule.booking.dto.AppointmentDtos.PatientBookingRequest;
import vn.medischedule.booking.dto.AppointmentDtos.WebBookingResponse;
import vn.medischedule.booking.service.AppointmentService;
import vn.medischedule.booking.service.BookingRateLimiter;

/**
 * Đặt lịch từ form trang chủ: khách qua /api/public (SecurityConfig permitAll), bệnh nhân qua endpoint có xác thực.
 * Giới hạn tần suất kiểm trước service để lần bị từ chối không mở transaction.
 */
@RestController
@RequiredArgsConstructor
public class WebBookingController {

    private final AppointmentService service;
    private final BookingRateLimiter limiter;

    @PostMapping("/api/public/bookings")
    @ResponseStatus(HttpStatus.CREATED)
    public WebBookingResponse guest(HttpServletRequest http, @Valid @RequestBody GuestBookingRequest req) {
        // remoteAddr, không đọc X-Forwarded-For do client tự gửi được (design §7)
        limiter.check("ip:" + http.getRemoteAddr());
        return service.createByGuest(req);
    }

    @PostMapping("/api/bookings")
    @PreAuthorize("hasRole('PATIENT')")
    @ResponseStatus(HttpStatus.CREATED)
    public WebBookingResponse patient(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody PatientBookingRequest req) {
        limiter.check("user:" + me.id());
        return service.createByPatient(me.id(), req);
    }
}
