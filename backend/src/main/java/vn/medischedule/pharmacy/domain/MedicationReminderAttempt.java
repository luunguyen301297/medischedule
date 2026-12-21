package vn.medischedule.pharmacy.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.OffsetDateTime;

/** Một lần giao thông báo cho occurrence, ban đầu hoặc sau một lần snooze. */
@Entity
@Table(name = "medication_reminder_attempt")
@Getter
@Setter
@NoArgsConstructor
public class MedicationReminderAttempt {

    /** Khóa chính. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** medication_reminder_occurrence.id. */
    private Long occurrenceId;

    /** 1 = lần đầu, 2 = lần snooze duy nhất. */
    private short attemptNo;

    /** notification.id của thông báo đã tạo. */
    private Long notificationId;

    /** Thời điểm tạo attempt/gửi in-app. */
    @CreationTimestamp
    private OffsetDateTime sentAt;
}
