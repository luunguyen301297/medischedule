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
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.JdbcType;
import org.hibernate.type.descriptor.jdbc.LocalTimeJdbcType;

import java.time.LocalTime;
import java.time.OffsetDateTime;

/** Một giờ nhắc do bệnh nhân cấu hình riêng cho một dòng thuốc đã cấp phát. */
@Entity
@Table(name = "medication_reminder")
@Getter
@Setter
@NoArgsConstructor
public class MedicationReminder {

    /** Khóa chính. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** prescription_item.id; ownership được xác minh qua đơn/lượt khám/hồ sơ bệnh nhân. */
    private Long prescriptionItemId;

    /** Giờ địa phương Asia/Ho_Chi_Minh. LocalTimeJdbcType: tránh lệch giờ, xem WorkShift.startTime. */
    @JdbcType(LocalTimeJdbcType.class)
    private LocalTime reminderTime;

    /** Tắt thì scheduler không tạo occurrence mới. */
    private boolean enabled = true;

    /** Thời điểm tạo. */
    @CreationTimestamp
    private OffsetDateTime createdAt;

    /** Thời điểm cập nhật cấu hình. */
    @UpdateTimestamp
    private OffsetDateTime updatedAt;
}
