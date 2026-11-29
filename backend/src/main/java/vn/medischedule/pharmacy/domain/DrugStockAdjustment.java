package vn.medischedule.pharmacy.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.OffsetDateTime;

@Entity
@Table(name = "drug_stock_adjustment")
@Getter @Setter @NoArgsConstructor
public class DrugStockAdjustment {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "drug_id")
    private Drug drug;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "batch_id")
    private DrugBatch batch;
    private int quantityBefore;
    private int quantityAfter;
    private int changeQuantity;
    private String reason;
    private Long adjustedBy;
    @CreationTimestamp
    private OffsetDateTime createdAt;
}
