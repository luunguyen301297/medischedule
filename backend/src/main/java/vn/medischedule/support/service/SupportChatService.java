package vn.medischedule.support.service;

import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.medischedule.auth.dto.AuthDtos.UserBrief;
import vn.medischedule.auth.service.AuthService;
import vn.medischedule.common.config.AppProperties;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.support.domain.ConversationStatus;
import vn.medischedule.support.domain.SenderType;
import vn.medischedule.support.domain.SupportConversation;
import vn.medischedule.support.domain.SupportMessage;
import vn.medischedule.support.dto.SupportDtos;
import vn.medischedule.support.dto.SupportDtos.Assignee;
import vn.medischedule.support.dto.SupportDtos.ConversationDetail;
import vn.medischedule.support.dto.SupportDtos.ConversationEvent;
import vn.medischedule.support.dto.SupportDtos.ConversationSummary;
import vn.medischedule.support.dto.SupportDtos.CustomerConversation;
import vn.medischedule.support.dto.SupportDtos.CustomerInfo;
import vn.medischedule.support.dto.SupportDtos.CustomerKind;
import vn.medischedule.support.dto.SupportDtos.CustomerMessage;
import vn.medischedule.support.dto.SupportDtos.CustomerThread;
import vn.medischedule.support.dto.SupportDtos.StaffMessage;
import vn.medischedule.support.dto.SupportDtos.StaffMessages;
import vn.medischedule.support.dto.SupportDtos.UnreadCount;
import vn.medischedule.support.repository.SupportConversationRepository;
import vn.medischedule.support.repository.SupportMessageRepository;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Nghiệp vụ chat CSKH. Cột đếm / trạng thái của hội thoại chỉ đổi bằng UPDATE nguyên tử của repository; UPDATE chạy
 * TRƯỚC khi chèn tin để khoá dòng hội thoại, nhờ vậy tin của các request song song có id đúng thứ tự khoá (AC-18).
 */
@Service
@RequiredArgsConstructor
public class SupportChatService {

    static final int DEFAULT_PAGE = 50;
    static final int MAX_PAGE = 100;
    static final int PREVIEW_LEN = 200;
    private static final List<ConversationStatus> ACTIVE = List.of(ConversationStatus.NEW, ConversationStatus.OPEN);

    private final SupportConversationRepository conversations;
    private final SupportMessageRepository messages;
    private final AuthService auth;
    private final VisitorRateLimiter visitorLimiter;
    private final ApplicationEventPublisher events;
    private final AppProperties props;

    /** Đổi được trong test. */
    Clock clock = Clock.systemDefaultZone();

    // ================= Phía khách =================

    /** Hội thoại của khách + trang tin (cũ → mới); chưa nhắn lần nào thì {@code conversation = null}. */
    @Transactional(readOnly = true)
    public CustomerThread customerThread(CustomerIdentity who, Long before, Integer size) {
        Optional<SupportConversation> found = findOwn(who);
        if (found.isEmpty()) {
            return new CustomerThread(null, List.of(), false);
        }
        SupportConversation c = found.get();
        int n = pageSize(size);
        List<SupportMessage> page = page(c.getId(), before, n);
        boolean hasMore = page.size() > n;
        List<CustomerMessage> items = oldestFirst(page, n).stream().map(CustomerMessage::of).toList();
        boolean staffReplied = messages.existsByConversationIdAndSenderType(c.getId(), SenderType.STAFF);
        return new CustomerThread(
                new CustomerConversation(c.getId(), c.getStatus(), c.getCustomerUnread(), staffReplied), items, hasMore);
    }

    /**
     * Khách gửi tin: tạo hội thoại nếu chưa có (vãng lai bị giới hạn theo IP), mở lại hội thoại đã đóng (AC-10), giới hạn
     * số tin / phút (GĐ-09).
     */
    @Transactional
    public CustomerMessage sendAsCustomer(CustomerIdentity who, String ip, String rawBody) {
        String body = normalizeBody(rawBody);
        OffsetDateTime now = OffsetDateTime.now(clock);
        SupportConversation c = findOwn(who).orElse(null);
        if (c == null) {
            if (who.isVisitor()) {
                visitorLimiter.allowNew(ip);
                conversations.insertForVisitorIfAbsent(who.visitorTokenHash());
            } else {
                conversations.insertForPatientIfAbsent(who.patientUserId());
            }
            c = findOwn(who).orElseThrow(() -> new IllegalStateException("Không tạo được hội thoại CSKH"));
        }
        Long id = c.getId();
        conversations.onCustomerMessage(id, now, preview(body));
        // Đếm sau khi đã khoá dòng hội thoại: các request song song của cùng khách đếm tuần tự; vượt thì rollback cả UPDATE
        long recent = messages.countByConversationIdAndSenderTypeAndCreatedAtAfter(id, SenderType.CUSTOMER,
                now.minusSeconds(60));
        if (recent >= messagesPerMinute()) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                    "Bạn gửi tin quá nhanh, vui lòng chờ một lát rồi thử lại");
        }
        SupportMessage m = messages.save(new SupportMessage(id, SenderType.CUSTOMER, null, body, now));
        SupportConversation fresh = mustFind(id);
        events.publishEvent(new SupportEvents.MessageCreated(who.channelKey(), CustomerMessage.of(m),
                StaffMessage.of(m, null)));
        publishUpdated(fresh);
        return CustomerMessage.of(m);
    }

    /** Khách mở bảng chat: hết tin chưa đọc (AC-04). Chưa có hội thoại thì không làm gì. */
    @Transactional
    public void markCustomerRead(CustomerIdentity who) {
        findOwn(who).ifPresent(c -> conversations.markCustomerRead(c.getId()));
    }

    // ================= Phía nhân viên =================

    /** {@code status} null = NEW + OPEN; {@code mine} = chỉ hội thoại {@code me} phụ trách. */
    @Transactional(readOnly = true)
    public Page<ConversationSummary> list(ConversationStatus status, boolean mine, Long me, Integer page, Integer size) {
        List<ConversationStatus> statuses = status == null ? ACTIVE : List.of(status);
        int p = page == null || page < 0 ? 0 : page;
        Page<SupportConversation> rows = conversations.search(statuses, mine ? me : null,
                PageRequest.of(p, pageSize(size)));
        Map<Long, UserBrief> names = auth.briefs(userIds(rows.getContent()));
        return rows.map(c -> summary(c, names));
    }

    @Transactional(readOnly = true)
    public ConversationDetail detail(Long id) {
        SupportConversation c = mustFind(id);
        Map<Long, UserBrief> names = auth.briefs(userIds(List.of(c)));
        CustomerInfo customer;
        if (c.isVisitor()) {
            customer = new CustomerInfo(CustomerKind.VISITOR, null, null, null);
        } else {
            UserBrief u = names.get(c.getPatientUserId());
            customer = new CustomerInfo(CustomerKind.PATIENT, u == null ? null : u.fullName(),
                    u == null ? null : u.phone(), u == null ? null : u.email());
        }
        return new ConversationDetail(summary(c, names), customer);
    }

    @Transactional(readOnly = true)
    public StaffMessages staffMessages(Long id, Long before, Integer size) {
        mustFind(id);
        int n = pageSize(size);
        List<SupportMessage> page = page(id, before, n);
        boolean hasMore = page.size() > n;
        List<SupportMessage> items = oldestFirst(page, n);
        Map<Long, UserBrief> names = auth.briefs(items.stream().map(SupportMessage::getStaffUserId)
                .filter(Objects::nonNull).collect(java.util.stream.Collectors.toSet()));
        return new StaffMessages(items.stream().map(m -> StaffMessage.of(m, name(names, m.getStaffUserId()))).toList(),
                hasMore);
    }

    /**
     * Nhân viên gửi tin: nhận phụ trách nếu chưa ai nhận (UPDATE có điều kiện — D6), hội thoại đã đóng chuyển OPEN, khách
     * có thêm tin chưa đọc, đội coi như đã đọc.
     */
    @Transactional
    public StaffMessage sendAsStaff(Long id, Long staffId, String rawBody) {
        String body = normalizeBody(rawBody);
        mustFind(id);
        OffsetDateTime now = OffsetDateTime.now(clock);
        // Luôn gọi: chỉ đổi dòng khi assignee_id IS NULL, và là bước khoá dòng hội thoại đầu tiên
        conversations.claim(id, staffId);
        conversations.onStaffMessage(id, now, preview(body));
        SupportMessage m = messages.save(new SupportMessage(id, SenderType.STAFF, staffId, body, now));
        SupportConversation fresh = mustFind(id);
        StaffMessage forStaff = StaffMessage.of(m, name(auth.briefs(Set.of(staffId)), staffId));
        String customerKey = new CustomerIdentity(fresh.getPatientUserId(), fresh.getVisitorTokenHash()).channelKey();
        events.publishEvent(new SupportEvents.MessageCreated(customerKey, CustomerMessage.of(m), forStaff));
        publishUpdated(fresh);
        return forStaff;
    }

    /** Nhân viên mở hội thoại: tin chưa đọc của cả đội về 0 (D5, AC-16). */
    @Transactional
    public void markStaffRead(Long id) {
        SupportConversation c = mustFind(id);
        if (c.getStaffUnread() == 0) {
            return;
        }
        conversations.markStaffRead(id);
        publishUpdated(mustFind(id));
    }

    /** Đóng hội thoại: không đổi người phụ trách, không báo khách (AC-22). */
    @Transactional
    public ConversationSummary close(Long id) {
        mustFind(id);
        conversations.close(id);
        SupportConversation fresh = mustFind(id);
        ConversationSummary s = summary(fresh, auth.briefs(userIds(List.of(fresh))));
        events.publishEvent(new SupportEvents.ConversationUpdated(new ConversationEvent(s, unreadTotal())));
        return s;
    }

    @Transactional(readOnly = true)
    public UnreadCount unreadCount() {
        return new UnreadCount(unreadTotal());
    }

    // ================= Nội bộ =================

    private Optional<SupportConversation> findOwn(CustomerIdentity who) {
        return who.isVisitor()
                ? conversations.findByVisitorTokenHash(who.visitorTokenHash())
                : conversations.findByPatientUserId(who.patientUserId());
    }

    private SupportConversation mustFind(Long id) {
        return conversations.findById(id).orElseThrow(() -> ApiException.notFound("SUPPORT_CONVERSATION_NOT_FOUND",
                "Không tìm thấy hội thoại"));
    }

    private void publishUpdated(SupportConversation c) {
        ConversationSummary s = summary(c, auth.briefs(userIds(List.of(c))));
        events.publishEvent(new SupportEvents.ConversationUpdated(new ConversationEvent(s, unreadTotal())));
    }

    private long unreadTotal() {
        return conversations.countByStaffUnreadGreaterThan(0);
    }

    /** Lấy n + 1 tin để biết còn tin cũ hơn không. */
    private List<SupportMessage> page(Long conversationId, Long before, int n) {
        PageRequest pr = PageRequest.of(0, n + 1);
        return before == null
                ? messages.findByConversationIdOrderByIdDesc(conversationId, pr)
                : messages.findByConversationIdAndIdLessThanOrderByIdDesc(conversationId, before, pr);
    }

    private static List<SupportMessage> oldestFirst(List<SupportMessage> newestFirst, int n) {
        List<SupportMessage> items = new ArrayList<>(newestFirst.subList(0, Math.min(n, newestFirst.size())));
        Collections.reverse(items);
        return items;
    }

    private static Collection<Long> userIds(Collection<SupportConversation> list) {
        Set<Long> ids = new HashSet<>();
        for (SupportConversation c : list) {
            Stream.of(c.getPatientUserId(), c.getAssigneeId()).filter(Objects::nonNull).forEach(ids::add);
        }
        return ids;
    }

    private static ConversationSummary summary(SupportConversation c, Map<Long, UserBrief> names) {
        Assignee assignee = c.getAssigneeId() == null ? null
                : new Assignee(c.getAssigneeId(), name(names, c.getAssigneeId()));
        return new ConversationSummary(c.getId(),
                c.isVisitor() ? null : name(names, c.getPatientUserId()),
                c.isVisitor() ? CustomerKind.VISITOR : CustomerKind.PATIENT,
                c.getStatus(), assignee, c.getLastMessageAt(), c.getLastMessagePreview(), c.getStaffUnread());
    }

    private static String name(Map<Long, UserBrief> names, Long userId) {
        UserBrief u = userId == null ? null : names.get(userId);
        return u == null ? null : u.fullName();
    }

    private int pageSize(Integer size) {
        if (size == null || size <= 0) {
            return DEFAULT_PAGE;
        }
        return Math.min(size, MAX_PAGE);
    }

    private int messagesPerMinute() {
        return props.support() == null ? 10 : props.support().messagesPerMinute();
    }

    /** Bỏ khoảng trắng hai đầu; rỗng hoặc quá 2.000 ký tự → 400 (AC-08). */
    static String normalizeBody(String raw) {
        String body = raw == null ? "" : raw.strip();
        if (body.isEmpty()) {
            throw ApiException.badRequest("MESSAGE_EMPTY", "Nội dung tin không được để trống");
        }
        if (body.length() > SupportDtos.MAX_BODY) {
            throw ApiException.badRequest("MESSAGE_TOO_LONG", "Tin nhắn tối đa 2.000 ký tự");
        }
        return body;
    }

    /** Một dòng, tối đa 200 ký tự, không cắt đôi cặp surrogate (emoji). */
    static String preview(String body) {
        String oneLine = body.replaceAll("\\s+", " ");
        if (oneLine.length() <= PREVIEW_LEN) {
            return oneLine;
        }
        int end = Character.isHighSurrogate(oneLine.charAt(PREVIEW_LEN - 1)) ? PREVIEW_LEN - 1 : PREVIEW_LEN;
        return oneLine.substring(0, end);
    }
}
