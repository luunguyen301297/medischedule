package vn.medischedule.notification.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import vn.medischedule.auth.service.AuthService;
import vn.medischedule.notification.domain.Notification;
import vn.medischedule.notification.dto.NotificationDtos.NotificationItem;
import vn.medischedule.notification.repository.NotificationRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Unit test thông báo trong ứng dụng: ghi IN_APP, hộp thư theo tài khoản, đánh dấu đã đọc. */
class NotificationServiceTest {

    static final Instant NOW = Instant.parse("2026-11-30T03:00:00Z");

    NotificationRepository repo = mock(NotificationRepository.class);
    NotificationService service = new NotificationService(repo, new ObjectMapper());

    {
        service.clock = Clock.fixed(NOW, ZoneOffset.UTC);
        when(repo.save(any())).thenAnswer(inv -> {
            Notification n = inv.getArgument(0);
            n.setId(9L);
            return n;
        });
    }

    @Test
    void sendInApp_savesSentInAppWithJsonPayload() {
        Long id = service.sendInApp(50L, Notification.Type.FOLLOW_UP, 1L, "Nội dung",
                Map.of("followUpDate", "2026-12-05"), 7L);

        ArgumentCaptor<Notification> cap = ArgumentCaptor.forClass(Notification.class);
        verify(repo).save(cap.capture());
        Notification n = cap.getValue();
        assertThat(id).isEqualTo(9L);
        assertThat(n.getUserId()).isEqualTo(50L);
        assertThat(n.getChannel()).isEqualTo(Notification.Channel.IN_APP);
        assertThat(n.getType()).isEqualTo(Notification.Type.FOLLOW_UP);
        assertThat(n.getRefId()).isEqualTo(1L);
        assertThat(n.getStatus()).isEqualTo(Notification.Status.SENT);
        assertThat(n.getSentAt()).isEqualTo(OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC));
        assertThat(n.getPayload()).isEqualTo("{\"followUpDate\":\"2026-12-05\"}");
        assertThat(n.getCreatedByUserId()).isEqualTo(7L);
        assertThat(n.getReadAt()).isNull();
    }

    @Test
    void inbox_mapsReadFlagAndPayloadAndClampsPageSize() {
        Notification unread = new Notification();
        unread.setId(1L);
        unread.setType(Notification.Type.FOLLOW_UP);
        unread.setContent("A");
        unread.setPayload("{\"patientId\":5}");
        Notification read = new Notification();
        read.setId(2L);
        read.setContent("B");
        read.setReadAt(OffsetDateTime.now());
        when(repo.findInbox(eq(50L), eq(false), any(Pageable.class)))
                .thenAnswer(inv -> new PageImpl<>(List.of(unread, read), inv.getArgument(2), 2));

        List<NotificationItem> items = service.inbox(50L, 0, 500).getContent();

        verify(repo).findInbox(50L, false, PageRequest.of(0, NotificationService.MAX_PAGE_SIZE));
        assertThat(items.get(0).read()).isFalse();
        assertThat(items.get(0).type()).isEqualTo("FOLLOW_UP");
        assertThat(items.get(0).payload().get("patientId").asLong()).isEqualTo(5L);
        assertThat(items.get(1).read()).isTrue();
        assertThat(items.get(1).type()).isNull();
        assertThat(items.get(1).payload()).isNull();
    }

    @Test
    void markRead_scopesToUserAndDedupes() {
        service.markRead(50L, Arrays.asList(3L, 3L, null, 4L));

        verify(repo).markRead(50L, List.of(3L, 4L), OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC));
    }

    @Test
    void markRead_emptyIsNoop() {
        service.markRead(50L, List.of());

        verify(repo, never()).markRead(anyLong(), any(), any());
    }

    @Test
    void unreadCount_delegatesWithUser() {
        when(repo.countUnread(50L)).thenReturn(3L);

        assertThat(service.unreadCount(50L)).isEqualTo(3L);
    }

    @Test
    void markAllRead_updatesAllUnreadForUser() {
        service.markAllRead(50L);

        verify(repo).markAllRead(50L, OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC));
    }

    @Test
    void sendInAppToRoleSafe_sendsToEachActiveUserAndSwallowsErrors() {
        AuthService auth = mock(AuthService.class);
        when(auth.activeUserIdsByRole("RECEPTIONIST")).thenReturn(List.of(10L, 11L));
        NotificationService withAuth = new NotificationService(repo, new ObjectMapper(), auth);
        withAuth.clock = Clock.fixed(NOW, ZoneOffset.UTC);

        withAuth.sendInAppToRoleSafe("RECEPTIONIST", Notification.Type.APPOINTMENT_CREATED, 99L,
                "Lịch mới", Map.of("route", "/admin/bookings"), 1L);

        verify(repo, org.mockito.Mockito.times(2)).save(any());
    }

    @Test
    void sendInAppSafe_doesNotThrowWhenSaveFails() {
        org.mockito.Mockito.doThrow(new RuntimeException("DB error")).when(repo).save(any());

        service.sendInAppSafe(50L, Notification.Type.PATIENT_CHECKED_IN, 1L, "Check-in", null, null);
    }
}
