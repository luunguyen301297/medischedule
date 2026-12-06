package vn.medischedule.aftercare.service;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.medischedule.aftercare.domain.Feedback;
import vn.medischedule.aftercare.dto.VisitReviewDtos.CreateVisitReview;
import vn.medischedule.aftercare.dto.VisitReviewDtos.VisitReview;
import vn.medischedule.aftercare.repository.FeedbackRepository;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.emr.dto.EmrDtos.ReviewableVisit;
import vn.medischedule.emr.service.EmrService;
import vn.medischedule.patient.service.PatientService;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

/**
 * Đánh giá lượt khám của bệnh nhân. Chiều phụ thuộc: aftercare → emr / patient; emr không biết aftercare.
 * Thiết kế: docs/design/visit-review-tech-design.md §3
 */
@Service
@RequiredArgsConstructor
@Transactional
public class VisitReviewService {

    static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    /**
     * Được đánh giá đến hết ngày (ngày khám + 30) theo giờ VN (GĐ-01). Web có hằng số trùng
     * REVIEW_WINDOW_DAYS ở web/src/features/patient/labels.ts — đổi thì đổi cả hai.
     */
    public static final int REVIEW_WINDOW_DAYS = 30;
    /** Tên mặc định Postgres của UNIQUE (appointment_id) trong V6. */
    static final String UNIQUE_APPOINTMENT = "feedback_appointment_id_key";

    private final FeedbackRepository feedbacks;
    private final EmrService emr;
    private final PatientService patients;

    /** Đổi được trong test. */
    Clock clock = Clock.system(CLINIC_ZONE);

    public VisitReview create(Long userId, CreateVisitReview req) {
        ReviewableVisit visit = emr.reviewableVisit(userId, req.appointmentId()); // 404 nếu không thuộc Lịch sử khám
        LocalDate today = LocalDate.now(clock);
        if (today.isAfter(visit.visitDate().plusDays(REVIEW_WINDOW_DAYS))) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "REVIEW_EXPIRED",
                    "Đã quá thời hạn đánh giá (" + REVIEW_WINDOW_DAYS + " ngày sau ngày khám)");
        }
        if (feedbacks.existsByAppointmentId(visit.appointmentId())) {
            throw reviewExists();
        }
        Feedback f = new Feedback();
        f.setAppointmentId(visit.appointmentId());
        f.setPatientId(visit.patientId());
        f.setDoctorId(visit.doctorStaffId());
        f.setScoreService(req.serviceScore().shortValue());
        f.setScoreDoctor(req.doctorScore().shortValue());
        f.setComment(normalize(req.comment()));
        try {
            return toView(feedbacks.saveAndFlush(f));
        } catch (DataIntegrityViolationException e) {
            // Hai yêu cầu đua: transaction đã rollback-only, ném lại lỗi nghiệp vụ, không trả thành công (TL Action Item 1).
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains(UNIQUE_APPOINTMENT)) {
                throw reviewExists();
            }
            throw e;
        }
    }

    /** Đánh giá của hồ sơ thuộc tài khoản, mới nhất trước; chưa có hồ sơ → rỗng. */
    @Transactional(readOnly = true)
    public List<VisitReview> mine(Long userId) {
        return patients.ownedBy(userId)
                .map(p -> feedbacks.findByPatientIdOrderByCreatedAtDesc(p.id()).stream()
                        .map(VisitReviewService::toView).toList())
                .orElse(List.of());
    }

    /** Bỏ khoảng trắng hai đầu; chỉ toàn khoảng trắng → không có nhận xét (AC-07). */
    static String normalize(String comment) {
        if (comment == null) {
            return null;
        }
        String s = comment.strip();
        return s.isEmpty() ? null : s;
    }

    private static ApiException reviewExists() {
        return new ApiException(HttpStatus.CONFLICT, "REVIEW_EXISTS", "Lượt khám này đã được đánh giá");
    }

    private static VisitReview toView(Feedback f) {
        return new VisitReview(f.getAppointmentId(), score(f.getScoreService()), score(f.getScoreDoctor()),
                f.getComment(), clinicTime(f.getCreatedAt()));
    }

    private static int score(Short s) {
        return s == null ? 0 : s;
    }

    /** createdAt theo giờ VN (TL Action Item 4). */
    private static OffsetDateTime clinicTime(OffsetDateTime at) {
        return at == null ? null : at.atZoneSameInstant(CLINIC_ZONE).toOffsetDateTime();
    }
}
