package vn.medischedule.emr.service;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import vn.medischedule.auth.security.AuthUser;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.emr.dto.FollowUpDtos.FollowUpFilter;
import vn.medischedule.emr.dto.FollowUpDtos.FollowUpList;
import vn.medischedule.emr.dto.FollowUpDtos.RemindRequest;
import vn.medischedule.emr.dto.FollowUpDtos.RemindResult;
import vn.medischedule.emr.repository.FollowUpQueryRepository;
import vn.medischedule.emr.repository.FollowUpQueryRepository.FollowUpRowView;
import vn.medischedule.emr.repository.FollowUpQueryRepository.FollowUpSummaryView;
import vn.medischedule.notification.domain.Notification;
import vn.medischedule.notification.service.NotificationService;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.isNull;

/** Unit test Nhắc tái khám: validate khoảng ngày / request, gửi theo lựa chọn và gửi tất cả, nội dung thông báo. */
class FollowUpReminderServiceTest {

    static final LocalDate FROM = LocalDate.of(2026, 12, 1);
    static final LocalDate TO = LocalDate.of(2026, 12, 8);
    static final AuthUser ME = new AuthUser(7L, "letan@example.com", "RECEPTIONIST");

    FollowUpQueryRepository repo = mock(FollowUpQueryRepository.class);
    NotificationService notifications = mock(NotificationService.class);
    AutomaticFollowUpSender automaticSender = mock(AutomaticFollowUpSender.class);
    FollowUpReminderService service = new FollowUpReminderService(repo, notifications);

    FollowUpReminderServiceTest() {
        service.automaticFollowUpSender = automaticSender;
    }

    /** Dòng read-model giả (record thay cho mock để dùng được bên trong when(...).thenReturn). */
    record Row(Long getRecordId, Long getPatientId, String getPatientCode, String getPatientName,
               String getDateOfBirth, String getGender, String getPhone, Long getOwnerUserId, String getAccountEmail,
               String getFollowUpDate, String getVisitDate, String getBookingCode, String getDoctorName,
               String getSpecialtyName, String getIcd10Code, String getDiagnosis, String getAdvice,
               Integer getRemindCount, java.time.Instant getLastRemindedAt) implements FollowUpRowView {
    }

    static FollowUpRowView row(long recordId, Long ownerUserId, int remindCount) {
        return row(recordId, ownerUserId, remindCount, "Nguyễn Văn B", "Tim mạch");
    }

    static FollowUpRowView row(long recordId, Long ownerUserId, int remindCount, String doctor, String specialty) {
        return new Row(recordId, 100 + recordId, "BN" + recordId, "Trần Thị A", null, null, "0900000000", ownerUserId,
                null, "2026-12-05", "2026-11-05", "ABC" + recordId, doctor, specialty, null, "Chẩn đoán", null,
                remindCount, null);
    }

    record Summary(long getTotal, long getWithAccount, long getRemindedWithAccount) implements FollowUpSummaryView {
    }

    static FollowUpSummaryView summary(long total, long withAccount, long reminded) {
        return new Summary(total, withAccount, reminded);
    }

    // ---------- Danh sách ----------

    @Test
    void list_returnsRowsAndSummaryOverWholeFilter() {
        when(repo.search(eq(FROM), eq(TO), eq(""), eq("%%"), eq("%"), eq(""), eq(20), eq(0L)))
                .thenReturn(List.of(row(1, 50L, 0), row(2, null, 0)));
        when(repo.summary(FROM, TO, "", "%%", "%", "")).thenReturn(summary(45, 30, 4));

        FollowUpList res = service.list(FROM, TO, null, 0, 20);

        assertThat(res.page().getContent()).hasSize(2);
        assertThat(res.page().getContent().get(0).hasAccount()).isTrue();
        assertThat(res.page().getContent().get(1).hasAccount()).isFalse();
        assertThat(res.page().getMetadata().totalElements()).isEqualTo(45);
        assertThat(res.withAccount()).isEqualTo(30);
        assertThat(res.remindedWithAccount()).isEqualTo(4);
    }

    @Test
    void list_escapesLikeWildcardsAndUppercasesCode() {
        when(repo.summary(any(), any(), anyString(), anyString(), anyString(), anyString())).thenReturn(summary(0, 0, 0));

        service.list(FROM, TO, "  bn_1% ", 0, 20);

        verify(repo).search(FROM, TO, "bn_1%", "%bn\\_1\\%%", "bn\\_1\\%%", "BN_1%", 20, 0L);
    }

    @Test
    void list_clampsPageSizeTo100() {
        when(repo.summary(any(), any(), anyString(), anyString(), anyString(), anyString())).thenReturn(summary(0, 0, 0));

        service.list(FROM, TO, "", 2, 500);

        verify(repo).search(any(), any(), anyString(), anyString(), anyString(), anyString(), eq(100), eq(200L));
    }

    @Test
    void list_rejectsMissingOrInvertedOrTooLongRange() {
        assertThatThrownBy(() -> service.list(null, TO, "", 0, 20))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("INVALID_RANGE"));
        assertThatThrownBy(() -> service.list(TO, FROM, "", 0, 20))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("INVALID_RANGE"));
        assertThatThrownBy(() -> service.list(FROM, FROM.plusDays(367), "", 0, 20))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("INVALID_RANGE"));
        verifyNoInteractions(repo);
    }

    @Test
    void list_accepts366DayRange() {
        when(repo.summary(any(), any(), anyString(), anyString(), anyString(), anyString())).thenReturn(summary(0, 0, 0));

        service.list(FROM, FROM.plusDays(366), "", 0, 20);

        verify(repo).summary(eq(FROM), eq(FROM.plusDays(366)), anyString(), anyString(), anyString(), anyString());
    }

    // ---------- Validate gửi ----------

    @Test
    void remind_requiresExactlyOneMode() {
        assertThatThrownBy(() -> service.remind(ME, new RemindRequest(null, null, false)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("INVALID_REQUEST"));
        assertThatThrownBy(() -> service.remind(ME, new RemindRequest(List.of(1L), new FollowUpFilter(FROM, TO, ""), false)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("INVALID_REQUEST"));
        assertThatThrownBy(() -> service.remind(ME, null))
                .isInstanceOf(ApiException.class);
        verifyNoInteractions(notifications);
    }

    @Test
    void remind_emptySelectionRejectedWithoutQuery() {
        assertThatThrownBy(() -> service.remind(ME, new RemindRequest(List.of(), null, false)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("INVALID_REQUEST"));
        verify(repo, never()).findEligibleByIds(any());
    }

    @Test
    void remind_moreThan200SelectedRejected() {
        List<Long> ids = new ArrayList<>();
        for (long i = 1; i <= 201; i++) {
            ids.add(i);
        }
        assertThatThrownBy(() -> service.remind(ME, new RemindRequest(ids, null, true)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("TOO_MANY"));
        verifyNoInteractions(notifications);
    }

    @Test
    void remind_sendAllOver1000Rejected() {
        List<FollowUpRowView> many = Collections.nCopies(1001, row(1, 50L, 0));
        when(repo.search(eq(FROM), eq(TO), anyString(), anyString(), anyString(), anyString(), eq(1001), eq(0L)))
                .thenReturn(many);

        assertThatThrownBy(() -> service.remind(ME, new RemindRequest(null, new FollowUpFilter(FROM, TO, ""), false)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("TOO_MANY"));
        verifyNoInteractions(notifications);
    }

    @Test
    void remind_sendAllInvalidRange() {
        assertThatThrownBy(() -> service.remind(ME, new RemindRequest(null, new FollowUpFilter(TO, FROM, ""), false)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("INVALID_RANGE"));
    }

    // ---------- Gửi theo lựa chọn ----------

    @Test
    void remind_selected_sendsToOwnerAndCountsVanishedAsSkipped() {
        // id 3 không còn trong diện (đã đặt lịch) → không có trong kết quả; id 2 không có tài khoản
        when(repo.findEligibleByIds(List.of(1L, 2L, 3L))).thenReturn(List.of(row(1, 50L, 0), row(2, null, 0)));
        when(repo.findEligibleByIds(List.of(1L))).thenReturn(List.of(row(1, 50L, 0)));

        RemindResult res = service.remind(ME, new RemindRequest(List.of(1L, 2L, 3L, 1L), null, false));

        assertThat(res.sent()).isEqualTo(1);
        assertThat(res.skipped()).isEqualTo(2);
        verify(notifications).sendInApp(eq(50L), eq(Notification.Type.FOLLOW_UP), eq(1L), anyString(),
                argThat(p -> p instanceof Map<?, ?> m && m.get("patientId").equals(101L)
                        && "2026-12-05".equals(m.get("followUpDate"))),
                eq(7L));
    }

    @Test
    void remind_selected_skipsRemindedUnlessIncluded() {
        when(repo.findEligibleByIds(List.of(1L, 2L))).thenReturn(List.of(row(1, 50L, 2), row(2, 51L, 0)));
        when(repo.findEligibleByIds(List.of(1L))).thenReturn(List.of(row(1, 50L, 2)));
        when(repo.findEligibleByIds(List.of(2L))).thenReturn(List.of(row(2, 51L, 0)));

        RemindResult skip = service.remind(ME, new RemindRequest(List.of(1L, 2L), null, false));
        assertThat(skip.sent()).isEqualTo(1);
        assertThat(skip.skipped()).isEqualTo(1);

        RemindResult resend = service.remind(ME, new RemindRequest(List.of(1L, 2L), null, true));
        assertThat(resend.sent()).isEqualTo(2);
        assertThat(resend.skipped()).isZero();
        verify(notifications, times(2)).sendInApp(eq(51L), any(), anyLong(), anyString(), any(), anyLong());
        verify(notifications, times(1)).sendInApp(eq(50L), any(), anyLong(), anyString(), any(), anyLong());
    }

    @Test
    void remind_selectedRechecksReminderCountAfterPhoneLock() {
        var appointmentService = mock(vn.medischedule.booking.service.AppointmentService.class);
        ReflectionTestUtils.setField(service, "appointmentService", appointmentService);
        FollowUpRowView beforeLock = row(9, 59L, 0);
        FollowUpRowView afterConcurrentReminder = row(9, 59L, 1);
        when(repo.findEligibleByIds(List.of(9L))).thenReturn(List.of(beforeLock), List.of(afterConcurrentReminder));

        RemindResult result = service.remind(ME, new RemindRequest(List.of(9L), null, false));

        assertThat(result.sent()).isZero();
        assertThat(result.skipped()).isEqualTo(1);
        verify(appointmentService).lockPhoneForReminder(beforeLock.getPhone());
        verify(notifications, never()).sendInApp(anyLong(), any(), anyLong(), anyString(), any(), anyLong());
    }

    @Test
    void remind_oneNotificationPerProfile() {
        // Hai hồ sơ khác nhau cùng đến hạn → hai thông báo (AC-18)
        when(repo.findEligibleByIds(List.of(1L, 2L))).thenReturn(List.of(row(1, 50L, 0), row(2, 60L, 0)));
        when(repo.findEligibleByIds(List.of(1L))).thenReturn(List.of(row(1, 50L, 0)));
        when(repo.findEligibleByIds(List.of(2L))).thenReturn(List.of(row(2, 60L, 0)));

        service.remind(ME, new RemindRequest(List.of(1L, 2L), null, false));

        verify(notifications).sendInApp(eq(50L), any(), eq(1L), anyString(), any(), eq(7L));
        verify(notifications).sendInApp(eq(60L), any(), eq(2L), anyString(), any(), eq(7L));
    }

    // ---------- Gửi tất cả ----------

    @Test
    void remind_all_skipsNoAccountSilentlyAndCountsRemindedAsSkipped() {
        when(repo.search(eq(FROM), eq(TO), eq("an"), anyString(), anyString(), anyString(), eq(1001), eq(0L)))
                .thenReturn(List.of(row(1, 50L, 0), row(2, null, 0), row(3, 52L, 1)));
        when(repo.findEligibleByIds(List.of(1L))).thenReturn(List.of(row(1, 50L, 0)));
        when(repo.findEligibleByIds(List.of(3L))).thenReturn(List.of(row(3, 52L, 1)));

        RemindResult res = service.remind(ME, new RemindRequest(null, new FollowUpFilter(FROM, TO, "an"), false));

        assertThat(res.sent()).isEqualTo(1);
        assertThat(res.skipped()).isEqualTo(1);
        verify(notifications).sendInApp(eq(50L), any(), eq(1L), anyString(), any(), eq(7L));
        verify(notifications, never()).sendInApp(eq(52L), any(), anyLong(), anyString(), any(), anyLong());
    }

    // ---------- Nội dung ----------

    @Test
    void content_followsFixedTemplate() {
        assertThat(FollowUpReminderService.content(row(1, 50L, 0))).isEqualTo(
                "Nhắc tái khám: Trần Thị A có hẹn tái khám ngày 05/12/2026 theo chỉ định của BS Nguyễn Văn B – Tim mạch."
                        + " Vui lòng đặt lịch để được khám đúng hẹn.");
    }

    @Test
    void content_withoutDoctor() {
        FollowUpRowView r = row(1, 50L, 0, null, null);
        assertThat(FollowUpReminderService.content(r)).contains("theo chỉ định của bác sĩ.");
        verify(repo, never()).search(any(), any(), anyString(), anyString(), anyString(), anyString(), anyInt(), anyLong());
    }

        @Test
        void automaticFollowUps_rechecksEligibilityAndUsesStableDedupeKeyPerOffset() {
        LocalDate today = LocalDate.now(FollowUpReminderService.CLINIC_ZONE);
        LocalDate inThreeDays = today.plusDays(3);
        LocalDate tomorrow = today.plusDays(1);
        FollowUpRowView threeDay = row(31, 51L, 0);
        FollowUpRowView oneDay = row(32, 52L, 0);
        when(repo.automaticPage(eq(inThreeDays), eq(0L), eq(FollowUpReminderService.AUTO_PAGE_SIZE)))
            .thenReturn(List.of(threeDay));
        when(repo.automaticPage(eq(tomorrow), eq(0L), eq(FollowUpReminderService.AUTO_PAGE_SIZE)))
            .thenReturn(List.of(oneDay));
        when(repo.findEligibleByIds(List.of(31L))).thenReturn(List.of(threeDay));
        when(repo.findEligibleByIds(List.of(32L))).thenReturn(List.of(oneDay));

        service.sendAutomaticFollowUps();

        verify(automaticSender).send(threeDay, inThreeDays, 3);
        verify(automaticSender).send(oneDay, tomorrow, 1);
        }

        @Test
        void automaticFollowUps_skipsRecordThatBecameIneligible() {
        LocalDate target = LocalDate.now(FollowUpReminderService.CLINIC_ZONE).plusDays(3);
        FollowUpRowView stale = row(41, 61L, 0);
        when(repo.automaticPage(eq(target), eq(0L), eq(FollowUpReminderService.AUTO_PAGE_SIZE)))
            .thenReturn(List.of(stale));
        when(repo.findEligibleByIds(List.of(41L))).thenReturn(List.of());

        service.sendAutomaticFollowUps();

        verify(automaticSender).send(stale, target, 3);
        }

    @Test
    void automaticFollowUpsContinuesBeyondFirstPage() {
        LocalDate target = LocalDate.now(FollowUpReminderService.CLINIC_ZONE).plusDays(3);
        FollowUpRowView row = row(51, 71L, 0);
        List<FollowUpRowView> firstPage = new ArrayList<>();
        for (long id = 51; id <= 250; id++) firstPage.add(row(id, 71L, 0));
        FollowUpRowView next = row(251, 71L, 0);
        when(repo.automaticPage(eq(target), eq(0L), eq(FollowUpReminderService.AUTO_PAGE_SIZE)))
            .thenReturn(firstPage);
        when(repo.automaticPage(eq(target), eq(250L), eq(FollowUpReminderService.AUTO_PAGE_SIZE)))
            .thenReturn(List.of(next));

        service.sendAutomaticFollowUps();

        verify(repo).automaticPage(eq(target), eq(250L), eq(FollowUpReminderService.AUTO_PAGE_SIZE));
        verify(automaticSender, org.mockito.Mockito.times(FollowUpReminderService.AUTO_PAGE_SIZE + 1))
            .send(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(target),
                    org.mockito.ArgumentMatchers.anyInt());
    }
}
