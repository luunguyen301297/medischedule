package vn.medischedule.pharmacy.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalTime;
import java.time.OffsetDateTime;

/** Giờ ăn và giờ ngủ của bệnh nhân, để gợi ý giờ nhắc uống thuốc. */
@Entity
@Table(name = "patient_meal_time")
@Getter
@Setter
@NoArgsConstructor
public class PatientMealTime {

    /** users.id của tài khoản bệnh nhân. */
    @Id
    private Long userId;

    private LocalTime breakfast;
    private LocalTime lunch;
    private LocalTime dinner;
    private LocalTime bedtime;

    @UpdateTimestamp
    private OffsetDateTime updatedAt;
}
