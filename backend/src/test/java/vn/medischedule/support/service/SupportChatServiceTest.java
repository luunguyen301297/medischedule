package vn.medischedule.support.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import vn.medischedule.auth.dto.AuthDtos.UserBrief;
import vn.medischedule.auth.service.AuthService;
import vn.medischedule.common.config.AppProperties;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.support.domain.ConversationStatus;
import vn.medischedule.support.domain.SenderType;
import vn.medischedule.support.domain.SupportConversation;
import vn.medischedule.support.domain.SupportMessage;
import vn.medischedule.support.dto.SupportDtos.CustomerMessage;
import vn.medischedule.support.dto.SupportDtos.CustomerThread;
import vn.medischedule.support.dto.SupportDtos.StaffMessage;
import vn.medischedule.support.repository.SupportConversationRepository;
import vn.medischedule.support.repository.SupportMessageRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit test nghiệp vụ chat CSKH: thứ tự khoá → chèn tin, nhận phụ trách có điều kiện, mở lại hội thoại đóng, giới hạn
 * tin, tạo hội thoại vãng lai, ẩn nhân viên phía khách. Ngữ nghĩa SQL (CASE / WHERE assignee_id IS NULL) kiểm ở
 * SupportChatIntegrationTest.
 */
class SupportChatServiceTest {

    static final Instant T0 = Instant.parse("2026-11-30T03:00:00Z");
    static final String HASH = CustomerIdentity.sha256("0b5b8e1c-2f3a-4a8b-9a7e-1d2c3b4a5f60");

    SupportConversationRepository conversations = mock(SupportConversationRepository.class);
    SupportMessageRepository messages = mock(SupportMessageRepository.class);
    AuthService auth = mock(AuthService.class);
    VisitorRateLimiter limiter = mock(VisitorRateLimiter.class);
    ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    AppProperties props = new AppProperties(null, null, null, null, new AppProperties.Support(5, 10, 10, 10));
    SupportChatService service = new SupportChatService(conversations, messages, auth, limiter, events, props);

    @BeforeEach
    void setUp() {
        service.clock = Clock.fixed(T0, ZoneOffset.UTC);
        when(auth.briefs(anyCollection())).thenReturn(Map.of(
                7L, new UserBrief(7L, "Nhân viên A", "0900000007", "a@x.vn"),
                20L, new UserBrief(20L, "Bệnh nhân B", "0900000020", "b@x.vn")));
        when(messages.save(any(SupportMessage.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    // ---------- nhân viên gửi / nhận phụ trách ----------

    @Test
    void staffReplyClaimsBeforeUpdatingAndInsertingSoMessageOrderFollowsLockOrder() {
        conv(1L, new SupportConversation(1L, null, HASH, ConversationStatus.NEW, null, 2, 0),
                new SupportConversation(1L, null, HASH, ConversationStatus.OPEN, 7L, 0, 1));
        when(conversations.claim(1L, 7L)).thenReturn(1);

        StaffMessage sent = service.sendAsStaff(1L, 7L, "  Chào anh/chị  ");

        InOrder order = inOrder(conversations, messages);
        order.verify(conversations).claim(1L, 7L);
        order.verify(conversations).onStaffMessage(eq(1L), any(), eq("Chào anh/chị"));
        order.verify(messages).save(any(SupportMessage.class));
        assertThat(sent.body()).isEqualTo("Chào anh/chị");
        assertThat(sent.staffName()).isEqualTo("Nhân viên A");
    }

    @Test
    void secondStaffLosingTheClaimStillSavesMessageAndKeepsAssignee() {
        // Người khác (id 9) đã nhận trước: claim trả 0, tin vẫn lưu, người phụ trách vẫn là 9 (AC-18, AC-19)
        conv(1L, new SupportConversation(1L, null, HASH, ConversationStatus.OPEN, 9L, 0, 0),
                new SupportConversation(1L, null, HASH, ConversationStatus.OPEN, 9L, 0, 1));
        when(conversations.claim(1L, 7L)).thenReturn(0);

        service.sendAsStaff(1L, 7L, "Em hỗ trợ thêm ạ");

        verify(messages).save(any(SupportMessage.class));
        SupportEvents.ConversationUpdated updated = captured(SupportEvents.ConversationUpdated.class);
        assertThat(updated.event().conversation().assignee().id()).isEqualTo(9L);
    }

    @Test
    void staffReplyPushesAnonymousCopyToCustomerChannel() {
        conv(1L, new SupportConversation(1L, null, HASH, ConversationStatus.OPEN, 7L, 0, 0),
                new SupportConversation(1L, null, HASH, ConversationStatus.OPEN, 7L, 0, 1));

        service.sendAsStaff(1L, 7L, "Dạ có ạ");

        SupportEvents.MessageCreated e = captured(SupportEvents.MessageCreated.class);
        assertThat(e.customerKey()).isEqualTo("v:" + HASH);
        assertThat(e.forCustomer().sender()).isEqualTo(SenderType.STAFF);
        assertThat(e.forStaff().staffName()).isEqualTo("Nhân viên A");
        // GĐ-04: bản cho khách không có trường nào về nhân viên
        assertThat(Arrays.stream(CustomerMessage.class.getRecordComponents()).map(c -> c.getName()))
                .containsExactly("id", "sender", "body", "createdAt");
    }

    @Test
    void staffReplyToMissingConversationIs404() {
        when(conversations.findById(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.sendAsStaff(99L, 7L, "x"))
                .isInstanceOf(ApiException.class).extracting("code").isEqualTo("SUPPORT_CONVERSATION_NOT_FOUND");
        verify(messages, never()).save(any());
    }

    // ---------- khách gửi ----------

    @Test
    void firstVisitorMessageIsRateLimitedByIpThenCreatesConversation() {
        when(conversations.findByVisitorTokenHash(HASH)).thenReturn(Optional.empty(),
                Optional.of(new SupportConversation(5L, null, HASH, ConversationStatus.NEW, null, 0, 0)));
        when(conversations.findById(5L)).thenReturn(
                Optional.of(new SupportConversation(5L, null, HASH, ConversationStatus.NEW, null, 1, 0)));

        service.sendAsCustomer(visitor(), "1.2.3.4", "Cho hỏi giá khám");

        InOrder order = inOrder(limiter, conversations, messages);
        order.verify(limiter).allowNew("1.2.3.4");
        order.verify(conversations).insertForVisitorIfAbsent(HASH);
        order.verify(conversations).onCustomerMessage(eq(5L), any(), eq("Cho hỏi giá khám"));
        order.verify(messages).save(any(SupportMessage.class));
    }

    @Test
    void visitorOverIpLimitCreatesNothing() {
        when(conversations.findByVisitorTokenHash(HASH)).thenReturn(Optional.empty());
        org.mockito.Mockito.doThrow(new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "x"))
                .when(limiter).allowNew(anyString());

        assertThatThrownBy(() -> service.sendAsCustomer(visitor(), "1.2.3.4", "spam"))
                .isInstanceOf(ApiException.class).extracting("code").isEqualTo("RATE_LIMITED");
        verify(conversations, never()).insertForVisitorIfAbsent(anyString());
        verify(messages, never()).save(any());
    }

    @Test
    void patientIsNotIpLimitedWhenCreatingConversation() {
        when(conversations.findByPatientUserId(20L)).thenReturn(Optional.empty(),
                Optional.of(new SupportConversation(6L, 20L, null, ConversationStatus.NEW, null, 0, 0)));
        when(conversations.findById(6L)).thenReturn(
                Optional.of(new SupportConversation(6L, 20L, null, ConversationStatus.NEW, null, 1, 0)));

        service.sendAsCustomer(CustomerIdentity.patient(20L), "1.2.3.4", "Tôi muốn đổi lịch");

        verify(limiter, never()).allowNew(anyString());
        verify(conversations).insertForPatientIfAbsent(20L);
        SupportEvents.ConversationUpdated u = captured(SupportEvents.ConversationUpdated.class);
        assertThat(u.event().conversation().customerName()).isEqualTo("Bệnh nhân B");
    }

    @Test
    void customerMessageToClosedConversationReusesItAndGoesThroughReopenUpdate() {
        // AC-10 / GĐ-06: không tạo hội thoại mới; UPDATE onCustomerMessage đưa CLOSED → NEW, bỏ người phụ trách
        when(conversations.findByVisitorTokenHash(HASH)).thenReturn(
                Optional.of(new SupportConversation(3L, null, HASH, ConversationStatus.CLOSED, 7L, 0, 0)));
        when(conversations.findById(3L)).thenReturn(
                Optional.of(new SupportConversation(3L, null, HASH, ConversationStatus.NEW, null, 1, 0)));

        service.sendAsCustomer(visitor(), "1.2.3.4", "Em hỏi thêm");

        verify(conversations, never()).insertForVisitorIfAbsent(anyString());
        verify(limiter, never()).allowNew(anyString());
        verify(conversations).onCustomerMessage(eq(3L), any(), eq("Em hỏi thêm"));
        SupportEvents.ConversationUpdated u = captured(SupportEvents.ConversationUpdated.class);
        assertThat(u.event().conversation().status()).isEqualTo(ConversationStatus.NEW);
        assertThat(u.event().conversation().assignee()).isNull();
    }

    @Test
    void eleventhCustomerMessageWithinAMinuteIsRejectedAfterLockingRow() {
        when(conversations.findByVisitorTokenHash(HASH)).thenReturn(
                Optional.of(new SupportConversation(3L, null, HASH, ConversationStatus.OPEN, 7L, 0, 0)));
        when(messages.countByConversationIdAndSenderTypeAndCreatedAtAfter(eq(3L), eq(SenderType.CUSTOMER),
                eq(OffsetDateTime.ofInstant(T0, ZoneOffset.UTC).minusSeconds(60)))).thenReturn(10L);

        assertThatThrownBy(() -> service.sendAsCustomer(visitor(), "1.2.3.4", "tin thứ 11"))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS))
                .extracting("code").isEqualTo("RATE_LIMITED");
        verify(messages, never()).save(any());
        verify(events, never()).publishEvent(any(Object.class));
    }

    @Test
    void tenthCustomerMessageWithinAMinuteIsAccepted() {
        when(conversations.findByVisitorTokenHash(HASH)).thenReturn(
                Optional.of(new SupportConversation(3L, null, HASH, ConversationStatus.OPEN, 7L, 0, 0)));
        when(conversations.findById(3L)).thenReturn(
                Optional.of(new SupportConversation(3L, null, HASH, ConversationStatus.OPEN, 7L, 1, 0)));
        when(messages.countByConversationIdAndSenderTypeAndCreatedAtAfter(anyLong(), any(), any())).thenReturn(9L);

        service.sendAsCustomer(visitor(), "1.2.3.4", "tin thứ 10");

        verify(messages).save(any(SupportMessage.class));
    }

    @Test
    void blankAndTooLongBodiesAreRejected() {
        assertThatThrownBy(() -> service.sendAsCustomer(visitor(), "ip", "   \n\t "))
                .isInstanceOf(ApiException.class).extracting("code").isEqualTo("MESSAGE_EMPTY");
        assertThatThrownBy(() -> service.sendAsStaff(1L, 7L, "a".repeat(2001)))
                .isInstanceOf(ApiException.class).extracting("code").isEqualTo("MESSAGE_TOO_LONG");
        assertThat(SupportChatService.normalizeBody(" " + "a".repeat(2000) + " ")).hasSize(2000);
        verify(messages, never()).save(any());
    }

    // ---------- phân quyền khách / đọc ----------

    @Test
    void visitorOnlySeesConversationOfItsOwnTokenHash() {
        CustomerIdentity other = CustomerIdentity.visitor("11111111-2222-4333-8444-555555555555");
        when(conversations.findByVisitorTokenHash(other.visitorTokenHash())).thenReturn(Optional.empty());

        CustomerThread thread = service.customerThread(other, null, null);

        assertThat(thread.conversation()).isNull();
        assertThat(thread.messages()).isEmpty();
        verify(conversations, never()).findByVisitorTokenHash(HASH);
        verify(messages, never()).findByConversationIdOrderByIdDesc(anyLong(), any());
    }

    @Test
    void threadReturnsOldestFirstAndHasMore() {
        when(conversations.findByPatientUserId(20L)).thenReturn(
                Optional.of(new SupportConversation(6L, 20L, null, ConversationStatus.OPEN, 7L, 0, 2)));
        when(messages.findByConversationIdOrderByIdDesc(eq(6L), any())).thenReturn(List.of(
                msg(13L), msg(12L), msg(11L)));

        CustomerThread thread = service.customerThread(CustomerIdentity.patient(20L), null, 2);

        assertThat(thread.messages()).extracting(CustomerMessage::id).containsExactly(12L, 13L);
        assertThat(thread.hasMore()).isTrue();
        assertThat(thread.conversation().customerUnread()).isEqualTo(2);
    }

    @Test
    void staffReadSkipsUpdateWhenNothingUnread() {
        when(conversations.findById(1L)).thenReturn(
                Optional.of(new SupportConversation(1L, null, HASH, ConversationStatus.OPEN, 7L, 0, 0)));
        service.markStaffRead(1L);
        verify(conversations, never()).markStaffRead(anyLong());
    }

    @Test
    void previewIsOneLineAndDoesNotSplitSurrogatePair() {
        assertThat(SupportChatService.preview("a\n\nb   c")).isEqualTo("a b c");
        String body = "x".repeat(199) + "😀" + "tail";
        assertThat(SupportChatService.preview(body)).hasSize(199);
    }

    @Test
    void visitorTokenHashIsCaseInsensitiveAndNeverTheRawToken() {
        CustomerIdentity a = CustomerIdentity.visitor("0B5B8E1C-2F3A-4A8B-9A7E-1D2C3B4A5F60");
        assertThat(a.visitorTokenHash()).isEqualTo(HASH).hasSize(64).doesNotContain("0b5b8e1c");
        assertThat(a.channelKey()).isEqualTo("v:" + HASH);
        assertThat(CustomerIdentity.patient(20L).channelKey()).isEqualTo("p:20");
    }

    // ---------- tiện ích ----------

    private CustomerIdentity visitor() {
        return new CustomerIdentity(null, HASH);
    }

    private void conv(Long id, SupportConversation before, SupportConversation after) {
        when(conversations.findById(id)).thenReturn(Optional.of(before), Optional.of(after));
    }

    private static SupportMessage msg(Long id) {
        SupportMessage m = new SupportMessage(6L, SenderType.CUSTOMER, null, "m" + id,
                OffsetDateTime.ofInstant(T0, ZoneOffset.UTC));
        org.springframework.test.util.ReflectionTestUtils.setField(m, "id", id);
        return m;
    }

    private <T> T captured(Class<T> type) {
        ArgumentCaptor<Object> c = ArgumentCaptor.forClass(Object.class);
        verify(events, org.mockito.Mockito.atLeastOnce()).publishEvent(c.capture());
        return c.getAllValues().stream().filter(type::isInstance).map(type::cast).reduce((a, b) -> b)
                .orElseThrow(() -> new AssertionError("Không phát " + type.getSimpleName()));
    }
}
