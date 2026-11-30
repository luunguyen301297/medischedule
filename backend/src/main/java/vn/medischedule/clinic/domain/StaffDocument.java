package vn.medischedule.clinic.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;

/** Ảnh/PDF chứng chỉ, bằng cấp của một hồ sơ nhân viên; file lưu MinIO riêng tư, chỉ admin xem. */
@Entity
@Table(name = "staff_document")
@Getter
@Setter
@NoArgsConstructor
public class StaffDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Staff staff;

    @Enumerated(EnumType.STRING)
    private StaffDocumentType type;

    /** Tên giấy tờ do admin nhập (tối đa 150 ký tự). */
    private String name;

    /** Khoá object trên MinIO (private/...); không bao giờ trả ra client. */
    private String objectKey;

    private String contentType;

    private long sizeBytes;

    /** users.id của admin tải lên. */
    private Long uploadedBy;

    private OffsetDateTime uploadedAt;
}
