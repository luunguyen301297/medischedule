package vn.medischedule.emr.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.web.PagedModel;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.medischedule.auth.security.AuthUser;
import vn.medischedule.auth.service.AuthService;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.emr.dto.FollowUpDtos.FollowUpFilter;
import vn.medischedule.emr.dto.FollowUpDtos.FollowUpList;
import vn.medischedule.emr.dto.FollowUpDtos.FollowUpRow;
import vn.medischedule.emr.dto.FollowUpDtos.RemindRequest;
import vn.medischedule.emr.dto.FollowUpDtos.RemindResult;
import vn.medischedule.emr.repository.FollowUpQueryRepository;
import vn.medischedule.emr.repository.FollowUpQueryRepository.FollowUpRowView;
import vn.medischedule.emr.repository.FollowUpQueryRepository.FollowUpSummaryView;
import vn.medischedule.notification.domain.Notification;
import vn.medischedule.notification.service.NotificationService;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** Nhắc tái khám: danh sách bệnh nhân đến hạn (read-model) và gửi thông báo trong ứng dụng cho chủ tài khoản. */
@Service
@RequiredArgsConstructor
public class FollowUpReminderService {

    static final int MAX_PAGE_SIZE = 100;
    static final int MAX_RANGE_DAYS = 366;
    static final int MAX_SELECTED = 200;
    static final int MAX_SEND_ALL = 1000;

    static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter VN_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final FollowUpQueryRepository followUps;
    private final NotificationService notifications;

    @Transactional(readOnly = true)
    public FollowUpList list(LocalDate from, LocalDate to, String q, int page, int size) {
        Search s = search(from, to, q);
        int pageSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        int pageNo = Math.max(page, 0);
        List<FollowUpRow> rows = followUps.search(s.from, s.to, s.term, s.like, s.prefix, s.code, pageSize,
                (long) pageNo * pageSize).stream().map(FollowUpReminderService::toRow).toList();
        FollowUpSummaryView sum = followUps.summary(s.from, s.to, s.term, s.like, s.prefix, s.code);
        PagedModel<FollowUpRow> paged = new PagedModel<>(new PageImpl<>(rows, PageRequest.of(pageNo, pageSize),
                sum.getTotal()));
        return new FollowUpList(paged, sum.getWithAccount(), sum.getRemindedWithAccount());
    }

    /**
     * Gửi nhắc. Điều kiện được tính lại trong transaction (AC-20): id không còn trong diện tái khám, không có tài
     * khoản hoặc (khi includeReminded = false) đã được nhắc → bỏ qua và đếm vào skipped.
     */
    @Transactional
    public RemindResult remind(AuthUser me, RemindRequest req) {
        if (req == null || (req.recordIds() == null) == (req.filter() == null)) {
            throw ApiException.badRequest("INVALID_REQUEST", "Chọn bệnh nhân cần nhắc hoặc gửi theo bộ lọc");
        }
        List<FollowUpRowView> rows;
        int requested;
        if (req.recordIds() != null) {
            List<Long> ids = req.recordIds().stream().filter(Objects::nonNull).distinct().toList();
            if (ids.isEmpty()) {
                throw ApiException.badRequest("INVALID_REQUEST", "Chưa chọn bệnh nhân nào");
            }
            if (ids.size() > MAX_SELECTED) {
                throw ApiException.badRequest("TOO_MANY", "Chỉ gửi tối đa %d bệnh nhân một lần".formatted(MAX_SELECTED));
            }
            rows = followUps.findEligibleByIds(ids);
            requested = ids.size();
        } else {
            FollowUpFilter f = req.filter();
            Search s = search(f.from(), f.to(), f.q());
            rows = followUps.search(s.from, s.to, s.term, s.like, s.prefix, s.code, MAX_SEND_ALL + 1, 0);
            if (rows.size() > MAX_SEND_ALL) {
                throw ApiException.badRequest("TOO_MANY",
                        "Quá %d bệnh nhân, vui lòng thu hẹp bộ lọc".formatted(MAX_SEND_ALL));
            }
            requested = (int) rows.stream().filter(r -> r.getOwnerUserId() != null).count();
        }

        int sent = 0;
        for (FollowUpRowView r : rows) {
            if (r.getOwnerUserId() == null) {
                continue;
            }
            if (!req.includeReminded() && r.getRemindCount() != null && r.getRemindCount() > 0) {
                continue;
            }
            notifications.sendInApp(r.getOwnerUserId(), Notification.Type.FOLLOW_UP, r.getRecordId(), content(r),
                    payload(r), me.id());
            sent++;
        }
        return new RemindResult(sent, Math.max(requested - sent, 0));
    }

    /** Nội dung cố định (GĐ-06); thiếu bác sĩ / chuyên khoa thì bỏ phần đó. */
    static String content(FollowUpRowView r) {
        String date = LocalDate.parse(r.getFollowUpDate()).format(VN_DATE);
        String by;
        if (r.getDoctorName() != null && r.getSpecialtyName() != null) {
            by = "BS " + r.getDoctorName() + " – " + r.getSpecialtyName();
        } else if (r.getDoctorName() != null) {
            by = "BS " + r.getDoctorName();
        } else if (r.getSpecialtyName() != null) {
            by = "bác sĩ chuyên khoa " + r.getSpecialtyName();
        } else {
            by = "bác sĩ";
        }
        return "Nhắc tái khám: %s có hẹn tái khám ngày %s theo chỉ định của %s. Vui lòng đặt lịch để được khám đúng hẹn."
                .formatted(r.getPatientName(), date, by);
    }

    private static Map<String, Object> payload(FollowUpRowView r) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("patientId", r.getPatientId());
        p.put("patientName", r.getPatientName());
        p.put("followUpDate", r.getFollowUpDate());
        return p;
    }

    private static Search search(LocalDate from, LocalDate to, String q) {
        if (from == null || to == null) {
            throw ApiException.badRequest("INVALID_RANGE", "Chọn khoảng ngày tái khám");
        }
        if (from.isAfter(to)) {
            throw ApiException.badRequest("INVALID_RANGE", "Ngày kết thúc phải sau ngày bắt đầu");
        }
        if (ChronoUnit.DAYS.between(from, to) > MAX_RANGE_DAYS) {
            throw ApiException.badRequest("INVALID_RANGE", "Chỉ xem tối đa %d ngày một lần".formatted(MAX_RANGE_DAYS));
        }
        String term = q == null ? "" : q.trim();
        String escaped = term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return new Search(from, to, term, "%" + escaped + "%", escaped + "%", term.toUpperCase(Locale.ROOT));
    }

    private static FollowUpRow toRow(FollowUpRowView v) {
        return new FollowUpRow(v.getRecordId(), v.getPatientId(), v.getPatientCode(), v.getPatientName(),
                v.getDateOfBirth(), v.getGender(), v.getPhone(), v.getOwnerUserId() != null,
                AuthService.publicEmail(v.getAccountEmail()),
                v.getFollowUpDate(), v.getVisitDate(), v.getBookingCode(), v.getDoctorName(), v.getSpecialtyName(),
                v.getIcd10Code(), v.getDiagnosis(), v.getAdvice(),
                v.getRemindCount() == null ? 0 : v.getRemindCount(), clinicTime(v.getLastRemindedAt()));
    }

    private static OffsetDateTime clinicTime(Instant at) {
        return at == null ? null : at.atZone(CLINIC_ZONE).toOffsetDateTime();
    }

    private record Search(LocalDate from, LocalDate to, String term, String like, String prefix, String code) {
    }
}
