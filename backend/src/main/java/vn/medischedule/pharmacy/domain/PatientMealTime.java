package vn.medischedule.pharmacy.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.JdbcType;
import org.hibernate.type.descriptor.jdbc.LocalTimeJdbcType;

import java.time.LocalTime;
import java.time.OffsetDateTime;

/** Giờ ăn và giờ ngủ của bệnh nhân, để gợi ý giờ nhắc uống thuốc. LocalTimeJdbcType: xem WorkShift.startTime. */
@Entity
@Table(name = "patient_meal_time")
@Getter
@Setter
@NoArgsConstructor
public class PatientMealTime {

    /** users.id của tài khoản bệnh nhân. */
    @Id
    private Long userId;

    @JdbcType(LocalTimeJdbcType.class)
    private LocalTime breakfast;
    @JdbcType(LocalTimeJdbcType.class)
    private LocalTime lunch;
    @JdbcType(LocalTimeJdbcType.class)
    private LocalTime dinner;
    @JdbcType(LocalTimeJdbcType.class)
    private LocalTime bedtime;

    @UpdateTimestamp
    private OffsetDateTime updatedAt;
}
