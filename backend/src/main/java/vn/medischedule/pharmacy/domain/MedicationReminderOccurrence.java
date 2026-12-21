package vn.medischedule.pharmacy.domain;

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

import java.time.OffsetDateTime;

/** Một occurrence của giờ nhắc thuốc; state chỉ điều khiển lời nhắc, không phải báo cáo tuân thủ. */
@Entity
@Table(name = "medication_reminder_occurrence")
@Getter
@Setter
@NoArgsConstructor
public class MedicationReminderOccurrence {

    public enum State { PENDING, SENT, DONE, SNOOZED, EXPIRED }

    /** Khóa chính. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** medication_reminder.id. */
    private Long medicationReminderId;

    /** Mốc gửi dự kiến dạng TIMESTAMPTZ. */
    private OffsetDateTime scheduledAt;

    /** Trạng thái occurrence. */
    @Enumerated(EnumType.STRING)
    private State state = State.PENDING;

    /** Thời điểm gửi lại nếu bệnh nhân chọn snooze. */
    private OffsetDateTime snoozedUntil;

    /** Snooze tối đa một lần. */
    private short snoozeCount;

    /** Thời điểm tạo occurrence. */
    @CreationTimestamp
    private OffsetDateTime createdAt;

    /** Thời điểm DONE/EXPIRED. */
    private OffsetDateTime handledAt;
}
