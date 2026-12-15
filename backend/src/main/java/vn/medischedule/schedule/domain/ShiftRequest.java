package vn.medischedule.schedule.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDate;
import java.time.OffsetDateTime;

/** Bác sĩ xin đổi ca (SWAP) hoặc báo bận đột xuất (UNAVAILABLE -> Lễ tân R3) (D4). */
@Entity
@Table(name = "shift_request")
@Getter
@Setter
@NoArgsConstructor
public class ShiftRequest {

    public enum Type { SWAP, UNAVAILABLE }

    public enum Status { PENDING, APPROVED, REJECTED, HANDLED, CANCELLED }

    /** Khóa chính. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Ca khám đã sinh (NULL khi buổi trực trên work_assignment chưa sinh dòng shift). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "shift_id")
    private Shift shift;

    /** staff.id của bác sĩ gửi yêu cầu. */
    @Column(name = "doctor_id", nullable = false)
    private Long doctorId;

    /** Ngày trực gốc của bác sĩ gửi yêu cầu. */
    @Column(name = "work_date", nullable = false)
    private LocalDate workDate;

    /** work_shift.id của buổi trực gốc. */
    @Column(name = "work_shift_id")
    private Long workShiftId;

    /** Ngày đích muốn đổi sang (bắt buộc khi type = SWAP). */
    @Column(name = "target_work_date")
    private LocalDate targetWorkDate;

    /** work_shift.id của buổi làm việc đích (bắt buộc khi type = SWAP). */
    @Column(name = "target_work_shift_id")
    private Long targetWorkShiftId;

    /** staff.id của bác sĩ đối ứng tại buổi đích khi chọn hoán đổi 2 bác sĩ; NULL = chuyển sang ca trống. */
    @Column(name = "target_doctor_id")
    private Long targetDoctorId;

    /** SWAP (xin đổi ca) hoặc UNAVAILABLE (báo bận đột xuất). */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private Type type;

    /** Lý do bác sĩ nhập. */
    @Column(nullable = false, length = 255)
    private String reason;

    /** PENDING, APPROVED/REJECTED (admin duyệt SWAP), HANDLED (lễ tân điều phối UNAVAILABLE), CANCELLED (bác sĩ tự thu hồi). */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Status status = Status.PENDING;

    /** staff.id của người duyệt / xử lý (nếu người xử lý có hồ sơ staff). */
    @Column(name = "handled_by")
    private Long handledBy;

    /** users.id của Admin hoặc Lễ tân xử lý. */
    @Column(name = "handled_by_user_id")
    private Long handledByUserId;

    /** Ghi chú khi Admin duyệt/từ chối hoặc khi Lễ tân hoàn tất điều phối R3. */
    @Column(name = "decision_note", length = 500)
    private String decisionNote;

    /** Thời điểm Admin / Lễ tân xử lý. */
    @Column(name = "handled_at")
    private OffsetDateTime handledAt;

    /** Thời điểm gửi yêu cầu. */
    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private OffsetDateTime createdAt;
}
