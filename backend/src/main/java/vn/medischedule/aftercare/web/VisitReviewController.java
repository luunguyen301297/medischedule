package vn.medischedule.aftercare.web;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.medischedule.aftercare.dto.VisitReviewDtos.CreateVisitReview;
import vn.medischedule.aftercare.dto.VisitReviewDtos.VisitReview;
import vn.medischedule.aftercare.service.VisitReviewService;
import vn.medischedule.auth.security.AuthUser;

import java.util.List;

/** Bệnh nhân đánh giá lượt khám trong Lịch sử khám. Người dùng lấy từ JWT, body không mang patientId (AC-14). */
@RestController
@RequestMapping("/api/patient/visit-reviews")
@PreAuthorize("hasRole('PATIENT')")
@RequiredArgsConstructor
public class VisitReviewController {

    private final VisitReviewService service;

    @GetMapping
    public List<VisitReview> mine(@AuthenticationPrincipal AuthUser me) {
        return service.mine(me.id());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public VisitReview create(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody CreateVisitReview req) {
        return service.create(me.id(), req);
    }
}
