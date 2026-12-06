package vn.medischedule.aftercare.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import vn.medischedule.aftercare.domain.Feedback;
import vn.medischedule.aftercare.dto.VisitReviewDtos.CreateVisitReview;
import vn.medischedule.aftercare.dto.VisitReviewDtos.VisitReview;
import vn.medischedule.aftercare.repository.FeedbackRepository;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.emr.dto.EmrDtos.ReviewableVisit;
import vn.medischedule.emr.service.EmrService;
import vn.medischedule.patient.dto.PatientDtos.PatientProfile;
import vn.medischedule.patient.service.PatientService;

import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Đánh giá lượt khám (visit-review AC-05, 07, 10, 11, 12, 15; TL Action Item 1, 4). Không Spring, không DB. */
class VisitReviewServiceTest {

    FeedbackRepository feedbacks = mock(FeedbackRepository.class);
    EmrService emr = mock(EmrService.class);
    PatientService patients = mock(PatientService.class);
    VisitReviewService service = new VisitReviewService(feedbacks, emr, patients);

    static final LocalDate TODAY = LocalDate.of(2026, 12, 1);
    static final Long ME = 20L;
    static final Long APPT = 7L;

    @BeforeEach
    void setUp() {
        service.clock = Clock.fixed(TODAY.atTime(23, 30).atZone(VisitReviewService.CLINIC_ZONE).toInstant(),
                VisitReviewService.CLINIC_ZONE);
        when(feedbacks.saveAndFlush(any())).thenAnswer(inv -> {
            Feedback f = inv.getArgument(0);
            f.setCreatedAt(OffsetDateTime.of(2026, 11, 30, 17, 30, 0, 0, ZoneOffset.UTC));
            return f;
        });
    }

    @Test
    void createsReviewWithSnapshotAndTrimmedComment() {
        visit(TODAY.minusDays(3));
        VisitReview r = service.create(ME, req("  Bác sĩ tận tình  "));

        ArgumentCaptor<Feedback> saved = ArgumentCaptor.forClass(Feedback.class);
        verify(feedbacks).saveAndFlush(saved.capture());
        Feedback f = saved.getValue();
        assertThat(f.getAppointmentId()).isEqualTo(APPT);
        assertThat(f.getPatientId()).isEqualTo(44L);
        assertThat(f.getDoctorId()).isEqualTo(300L);
        assertThat(f.getScoreService()).isEqualTo((short) 4);
        assertThat(f.getScoreDoctor()).isEqualTo((short) 5);
        assertThat(f.getComment()).isEqualTo("Bác sĩ tận tình");
        assertThat(f.getNps()).isNull();

        assertThat(r.serviceScore()).isEqualTo(4);
        assertThat(r.doctorScore()).isEqualTo(5);
        assertThat(r.createdAt().getOffset()).isEqualTo(ZoneOffset.ofHours(7));
        assertThat(r.createdAt().toLocalDate()).isEqualTo(LocalDate.of(2026, 12, 1));
    }

    @Test
    void blankCommentIsStoredAsNull() {
        visit(TODAY);
        service.create(ME, req("   \n "));
        ArgumentCaptor<Feedback> saved = ArgumentCaptor.forClass(Feedback.class);
        verify(feedbacks).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getComment()).isNull();
    }

    @Test
    void lastDayOfWindowIsAccepted() {
        visit(TODAY.minusDays(VisitReviewService.REVIEW_WINDOW_DAYS));
        assertThat(service.create(ME, req(null)).appointmentId()).isEqualTo(APPT);
    }

    @Test
    void dayAfterWindowIsExpired() {
        visit(TODAY.minusDays(VisitReviewService.REVIEW_WINDOW_DAYS + 1));
        assertApi(() -> service.create(ME, req(null)), HttpStatus.UNPROCESSABLE_ENTITY, "REVIEW_EXPIRED");
        verify(feedbacks, never()).saveAndFlush(any());
    }

    @Test
    void existingReviewIsConflict() {
        visit(TODAY);
        when(feedbacks.existsByAppointmentId(APPT)).thenReturn(true);
        assertApi(() -> service.create(ME, req(null)), HttpStatus.CONFLICT, "REVIEW_EXISTS");
        verify(feedbacks, never()).saveAndFlush(any());
    }

    @Test
    void raceOnUniqueAppointmentIsConflict() {
        visit(TODAY);
        doThrow(new DataIntegrityViolationException("dup",
                new SQLException("duplicate key value violates unique constraint \"feedback_appointment_id_key\"")))
                .when(feedbacks).saveAndFlush(any());
        assertApi(() -> service.create(ME, req(null)), HttpStatus.CONFLICT, "REVIEW_EXISTS");
    }

    @Test
    void otherIntegrityErrorIsRethrown() {
        visit(TODAY);
        DataIntegrityViolationException other = new DataIntegrityViolationException("check",
                new SQLException("violates check constraint \"chk_feedback_comment_len\""));
        doThrow(other).when(feedbacks).saveAndFlush(any());
        assertThatThrownBy(() -> service.create(ME, req(null))).isSameAs(other);
    }

    @Test
    void notReviewableVisitPropagatesNotFound() {
        when(emr.reviewableVisit(ME, APPT))
                .thenThrow(ApiException.notFound("RECORD_NOT_FOUND", "Không tìm thấy hồ sơ khám"));
        assertApi(() -> service.create(ME, req(null)), HttpStatus.NOT_FOUND, "RECORD_NOT_FOUND");
        verify(feedbacks, never()).saveAndFlush(any());
    }

    @Test
    void mineIsEmptyWithoutProfile() {
        when(patients.ownedBy(ME)).thenReturn(Optional.empty());
        assertThat(service.mine(ME)).isEmpty();
    }

    @Test
    void mineListsReviewsOfOwnedProfile() {
        PatientProfile profile = new PatientProfile(44L, "BN000044", "Mẫu", LocalDate.of(1988, 4, 12), "Nữ", null,
                "0912000111", null, null, null, null, null, "APP", null, null);
        when(patients.ownedBy(ME)).thenReturn(Optional.of(profile));
        Feedback f = new Feedback();
        f.setAppointmentId(APPT);
        f.setScoreService((short) 3);
        f.setScoreDoctor((short) 2);
        when(feedbacks.findByPatientIdOrderByCreatedAtDesc(44L)).thenReturn(List.of(f));
        assertThat(service.mine(ME)).singleElement()
                .satisfies(r -> {
                    assertThat(r.appointmentId()).isEqualTo(APPT);
                    assertThat(r.serviceScore()).isEqualTo(3);
                    assertThat(r.doctorScore()).isEqualTo(2);
                });
    }

    private void visit(LocalDate visitDate) {
        when(emr.reviewableVisit(ME, APPT)).thenReturn(new ReviewableVisit(APPT, 44L, 300L, visitDate));
    }

    private static CreateVisitReview req(String comment) {
        return new CreateVisitReview(APPT, 4, 5, comment);
    }

    private static void assertApi(Runnable call, HttpStatus status, String code) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.getStatus()).isEqualTo(status);
            assertThat(e.getCode()).isEqualTo(code);
        });
    }
}
