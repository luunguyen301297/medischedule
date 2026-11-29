package vn.medischedule.pharmacy.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.OffsetDateTime;

@Entity
@Table(name = "purchase_request")
@Getter @Setter @NoArgsConstructor
public class PurchaseRequest {
    public enum Status { PENDING, APPROVED, REJECTED, ORDERED, CANCELLED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "drug_id")
    private Drug drug;
    private int quantity;
    private String note;
    @Enumerated(EnumType.STRING)
    private Status status = Status.PENDING;
    private Long requestedBy;
    private Long handledBy;
    @CreationTimestamp
    private OffsetDateTime createdAt;
    private OffsetDateTime handledAt;
}
