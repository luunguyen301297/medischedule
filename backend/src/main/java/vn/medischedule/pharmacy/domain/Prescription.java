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

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.SafetyWarning;

import java.time.OffsetDateTime;
import java.util.List;

/** Đơn thuốc của một lượt khám. */
@Entity
@Table(name = "prescription")
@Getter
@Setter
@NoArgsConstructor
public class Prescription {

    public enum Status { DRAFT, SIGNED, DISPENSED }

    /** Khóa chính. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** appointment.id; mỗi lượt khám tối đa một đơn. */
    private Long appointmentId;

    /** Mã đơn thuốc liên thông quốc gia, duy nhất. */
    private String nationalRxCode;

    /** DRAFT (bác sĩ đang kê), SIGNED (đã ký, chờ cấp), DISPENSED (dược sĩ đã cấp). */
    @Enumerated(EnumType.STRING)
    private Status status = Status.DRAFT;

    /** Thời điểm bác sĩ ký đơn. */
    private OffsetDateTime signedAt;

    /** Lý do lâm sàng khi bác sĩ xác nhận ngoại lệ dù có cảnh báo dị ứng / trùng hoạt chất. */
    private String allergyOverrideReason;

    /** staff.id của dược sĩ cấp thuốc. */
    private Long dispensedBy;

    /** Thời điểm cấp thuốc. */
    private OffsetDateTime dispensedAt;

    public enum AiReviewStatus { PENDING, DONE, FAILED }

    /** Trạng thái AI soát đơn; NULL = chưa yêu cầu (đơn trống hoặc đơn cũ). */
    @Enumerated(EnumType.STRING)
    private AiReviewStatus aiReviewStatus;

    /** SHA-256 nội dung đơn mà AI đang / đã soát. */
    private String aiReviewFingerprint;

    /** Vấn đề AI nêu ra. */
    @JdbcTypeCode(SqlTypes.JSON)
    private List<SafetyWarning> aiReviewFindings;

    /** Model đã soát, để truy vết. */
    private String aiReviewModel;

    private OffsetDateTime aiReviewRequestedAt;

    private OffsetDateTime aiReviewFinishedAt;

    /** Cảnh báo tại lúc ký; NULL với đơn ký trước tính năng này. */
    @JdbcTypeCode(SqlTypes.JSON)
    private List<SafetyWarning> signedWarnings;

    /** true = bác sĩ xác nhận ký khi AI chưa soát xong. */
    private boolean signedWithoutAi;
}
