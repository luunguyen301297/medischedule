package vn.medischedule.notification.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;

/** Hàng đợi gửi Push / Zalo / SMS (phone dùng cho khách không có tài khoản) và thông báo trong ứng dụng (IN_APP). */
@Entity
@Table(name = "notification")
@Getter
@Setter
@NoArgsConstructor
public class Notification {

    public enum Channel { PUSH, ZALO, SMS, IN_APP }

    public enum Type {
        FOLLOW_UP,
        APPOINTMENT_RESCHEDULED,
        APPOINTMENT_REASSIGNED,
        APPOINTMENT_CANCELLED,
        APPOINTMENT_CONFIRMED,
        DOCTOR_REQUEST_SCHEDULED,
        DOCTOR_REQUEST_REJECTED,
        QUEUE_REORDERED,
        MEDICATION_REMINDER,
        APPOINTMENT_CREATED,
        DOCTOR_REQUEST_CREATED,
        DOCTOR_VISIT_COMPLETED,
        PATIENT_CHECKED_IN,
        LAB_RESULT_READY
    }

    public enum Status { QUEUED, SENT, FAILED }

    /** Khóa chính. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** users.id người nhận; NULL khi gửi cho khách không có tài khoản. */
    private Long userId;

    /** SĐT nhận (Zalo/SMS); ít nhất một trong userId hoặc phone. */
    private String phone;

    /** PUSH (FCM), ZALO, SMS, IN_APP (chuông khu bệnh nhân). */
    @Enumerated(EnumType.STRING)
    private Channel channel;

    /** Nội dung đã dựng sẵn: mã lịch, sắp đến lượt, nhắc thuốc, link khảo sát... */
    private String content;

    /** QUEUED (chờ gửi), SENT, FAILED. */
    @Enumerated(EnumType.STRING)
    private Status status = Status.QUEUED;

    /** Thời điểm xếp hàng. */
    @CreationTimestamp
    private OffsetDateTime createdAt;

    /** Thời điểm gửi thành công. */
    private OffsetDateTime sentAt;

    /** Loại thông báo; NULL với bản ghi cũ. */
    @Enumerated(EnumType.STRING)
    private Type type;

    /** Id đối tượng gốc (đa hình); FOLLOW_UP = medical_record.appointment_id. */
    private Long refId;

    /** JSON dựng nút hành động, vd {patientId, patientName, followUpDate}. */
    @JdbcTypeCode(SqlTypes.JSON)
    private String payload;

    /** Thời điểm người nhận đã đọc; NULL = chưa đọc. */
    private OffsetDateTime readAt;

    /** Người gửi (audit, không hiện ở giao diện). */
    private Long createdByUserId;

    /** Khóa idempotency của thông báo tự động; NULL với thông báo gửi thủ công. */
    private String dedupeKey;
}
