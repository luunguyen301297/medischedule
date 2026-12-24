package vn.medischedule.pharmacy.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.medischedule.billing.domain.Invoice;
import vn.medischedule.billing.service.BillingPharmacyService;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.pharmacy.domain.*;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.AiReview;
import vn.medischedule.pharmacy.dto.PharmacyDtos.*;
import vn.medischedule.pharmacy.repository.*;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional
public class PharmacyService {
    private final DrugRepository drugs;
    private final DrugBatchRepository batches;
    private final PrescriptionRepository prescriptions;
    private final PrescriptionItemRepository prescriptionItems;
    private final DrugStockAdjustmentRepository adjustments;
    private final PurchaseRequestRepository purchaseRequests;
    private final BillingPharmacyService billing;

    @Transactional(readOnly=true)
    public List<DrugRow> listDrugs(String q, Boolean active) {
        String needle = q == null ? "" : q.trim().toLowerCase();
        return drugs.findAll().stream()
                .filter(d -> active == null || d.isActive() == active)
                .filter(d -> needle.isEmpty() || d.getName().toLowerCase().contains(needle) || d.getActiveIngredient().toLowerCase().contains(needle))
                .sorted(Comparator.comparing(Drug::getName, String.CASE_INSENSITIVE_ORDER))
                .map(d -> DrugRow.of(d, available(d.getId())))
                .toList();
    }

    @Transactional(readOnly=true)
    public DrugRow getDrug(Long id) {
        Drug d = drug(id);
        return DrugRow.of(d, available(id));
    }

    @Transactional(readOnly=true)
    public List<BatchRow> batches(Long drugId) {
        drug(drugId);
        LocalDate today = LocalDate.now();
        return batches.findByDrugIdOrderByExpiryDateAscIdAsc(drugId).stream()
                .map(b -> new BatchRow(b.getId(), b.getBatchNo(), b.getExpiryDate(), b.getQuantity(), b.getImportPrice(), b.getSupplier(), b.getReceivedAt(), b.getExpiryDate().isBefore(today)))
                .toList();
    }

    public BatchRow addBatch(Long drugId, BatchRequest req) {
        Drug d = drug(drugId);
        if (req.expiryDate().isBefore(LocalDate.now())) throw ApiException.badRequest("INVALID_BATCH", "Không nhập lô đã hết hạn");
        if (batches.findByDrugIdAndBatchNo(drugId, req.batchNo().trim()).isPresent())
            throw new ApiException(HttpStatus.CONFLICT, "BATCH_EXISTS", "Số lô đã tồn tại cho thuốc này");
        DrugBatch b = new DrugBatch(); b.setDrug(d); b.setBatchNo(req.batchNo().trim()); b.setExpiryDate(req.expiryDate()); b.setQuantity(req.quantity()); b.setImportPrice(req.importPrice()); b.setSupplier(blank(req.supplier()));
        b = batches.save(b);
        return new BatchRow(b.getId(), b.getBatchNo(), b.getExpiryDate(), b.getQuantity(), b.getImportPrice(), b.getSupplier(), b.getReceivedAt(), false);
    }

    public StockAdjustmentRow adjustStock(Long userId, StockAdjustmentRequest req) {
        Drug d = drug(req.drugId());
        DrugBatch batch = batches.lockById(req.batchId())
                .orElseThrow(() -> ApiException.notFound("BATCH_NOT_FOUND", "Không tìm thấy lô thuốc"));
        if (!batch.getDrug().getId().equals(d.getId()))
            throw ApiException.badRequest("INVALID_ADJUSTMENT", "Lô thuốc không thuộc thuốc được chỉ định");
        int before = batch.getQuantity();
        int after = before + req.changeQuantity();
        if (after < 0)
            throw ApiException.badRequest("STOCK_WENT_NEGATIVE", "Điều chỉnh làm tồn kho âm");
        batch.setQuantity(after);
        batches.save(batch);

        DrugStockAdjustment a=new DrugStockAdjustment();
        a.setDrug(d); a.setBatch(batch); a.setQuantityBefore(before); a.setQuantityAfter(after);
        a.setChangeQuantity(req.changeQuantity()); a.setReason(req.reason().trim()); a.setAdjustedBy(userId);
        a=adjustments.save(a);
        return new StockAdjustmentRow(a.getId(), d.getId(), batch.getId(), before, after,
                req.changeQuantity(), a.getReason(), a.getCreatedAt());
    }

    public PurchaseRequestRow createPurchase(Long userId, PurchaseRequestRequest req) {
        Drug d=drug(req.drugId());
        PurchaseRequest r=new PurchaseRequest(); r.setDrug(d); r.setQuantity(req.quantity()); r.setNote(blank(req.note())); r.setRequestedBy(userId); r=purchaseRequests.save(r);
        return new PurchaseRequestRow(r.getId(), d.getId(), d.getName(), r.getQuantity(), r.getNote(), r.getStatus().name(), r.getCreatedAt());
    }

    @Transactional(readOnly=true)
    public List<PurchaseRequestRow> purchaseRequests() {
        return purchaseRequests.findAll().stream().map(r -> new PurchaseRequestRow(r.getId(), r.getDrug().getId(), r.getDrug().getName(), r.getQuantity(), r.getNote(), r.getStatus().name(), r.getCreatedAt())).toList();
    }

    @Transactional(readOnly=true)
    public PrescriptionDetail prescription(Long id) {
        Prescription p=prescriptions.findById(id).orElseThrow(() -> ApiException.notFound("PRESCRIPTION_NOT_FOUND","Không tìm thấy đơn thuốc"));
        return detail(p);
    }

    public DispenseResult dispense(Long userId, Long id) {
        Prescription p=prescriptions.lockById(id).orElseThrow(() -> ApiException.notFound("PRESCRIPTION_NOT_FOUND","Không tìm thấy đơn thuốc"));
        if(p.getStatus()==Prescription.Status.DISPENSED)
            throw new ApiException(HttpStatus.CONFLICT, "PRESCRIPTION_ALREADY_DISPENSED", "Đơn thuốc đã được cấp phát");
        if(p.getStatus()!=Prescription.Status.SIGNED)
            throw new ApiException(HttpStatus.CONFLICT, "PRESCRIPTION_NOT_SIGNED", "Đơn thuốc chưa được ký");
        for(PrescriptionItem item: prescriptionItems.findByPrescriptionId(id)) {
            Drug actual=item.getSubstituteStatus()==PrescriptionItem.SubstituteStatus.APPROVED&&item.getSubstituteDrug()!=null?item.getSubstituteDrug():item.getDrug();
            int need=item.getQuantity();
            if(available(actual.getId())<need) throw ApiException.badRequest("INSUFFICIENT_STOCK","Thuốc "+actual.getName()+" không đủ tồn kho");
        }
        List<PrescriptionItem> items=prescriptionItems.findByPrescriptionId(id);
        for(PrescriptionItem item:items){
            Drug actual=item.getSubstituteStatus()==PrescriptionItem.SubstituteStatus.APPROVED&&item.getSubstituteDrug()!=null?item.getSubstituteDrug():item.getDrug();
            consumeFefo(actual.getId(),item.getQuantity());
        }
        p.setStatus(Prescription.Status.DISPENSED); p.setDispensedBy(userId); p.setDispensedAt(OffsetDateTime.now()); prescriptions.save(p);
        return new DispenseResult(p.getId(),p.getStatus().name(),p.getDispensedAt(),items.stream().map(this::itemRow).toList());
    }

    public PrescriptionItemRow substitute(Long prescriptionId, Long itemId, SubstituteRequest req) {
        PrescriptionItem item=prescriptionItems.findById(itemId).orElseThrow(() -> ApiException.notFound("PRESCRIPTION_ITEM_NOT_FOUND","Không tìm thấy dòng đơn"));
        if (!item.getPrescription().getId().equals(prescriptionId))
            throw ApiException.badRequest("SUBSTITUTE_NOT_ALLOWED","Dòng thuốc không thuộc đơn được chỉ định");
        if(item.getPrescription().getStatus()!=Prescription.Status.SIGNED)
            throw ApiException.badRequest("SUBSTITUTE_NOT_ALLOWED","Chỉ đề xuất thay thế cho đơn đã ký");
        Drug substitute=drug(req.substituteDrugId());
        item.setSubstituteDrug(substitute);
        item.setSubstituteStatus(PrescriptionItem.SubstituteStatus.PENDING);
        item=prescriptionItems.save(item);
        return itemRow(item);
    }

    public OverTheCounterSaleResponse overTheCounterSale(Long patientId, OverTheCounterSaleRequest req) {
        if(req.items()==null||req.items().isEmpty()) throw ApiException.badRequest("EMPTY_SALE_ITEMS","Chưa chọn thuốc");
        Map<Long,Integer> totals=new HashMap<>();
        for(SaleItem s:req.items()) totals.merge(s.drugId(),s.quantity(),Integer::sum);
        List<BillingPharmacyService.SaleLine> lines=new ArrayList<>();
        for(Map.Entry<Long,Integer> e:totals.entrySet()){
            Drug d=drug(e.getKey()); if(e.getValue()<1) throw ApiException.badRequest("INVALID_QUANTITY","Số lượng phải lớn hơn 0");
            if(available(d.getId())<e.getValue()) throw ApiException.badRequest("INSUFFICIENT_STOCK","Thuốc "+d.getName()+" không đủ tồn kho");
            lines.add(new BillingPharmacyService.SaleLine(d.getId(),e.getValue(),d.getSalePrice()));
        }
        for(Map.Entry<Long,Integer> e:totals.entrySet()) consumeFefo(e.getKey(),e.getValue());
        Invoice invoice=billing.createUnpaidOverTheCounter(patientId,lines);
        List<SaleLine> saleLines=lines.stream().map(l->{Drug d=drug(l.drugId()); return new SaleLine(d.getId(),d.getName(),l.quantity(),l.unitPrice(),l.unitPrice().multiply(java.math.BigDecimal.valueOf(l.quantity())));}).toList();
        return new OverTheCounterSaleResponse(invoice.getId(),invoice.getInvoiceNo(),invoice.getTotal(),invoice.getStatus().name(),saleLines);
    }

    @Transactional(readOnly=true)
    public Map<String, Object> stockAlerts(){
        LocalDate today=LocalDate.now();
        List<StockAlertRow> low=drugs.findAll().stream().filter(Drug::isActive).map(d->new StockAlertRow(d.getId(),d.getName(),available(d.getId()),d.getMinStock())).filter(r->r.availableQuantity()<r.minStock()).toList();
        List<BatchRow> expired=batches.findExpired(today).stream().map(b->new BatchRow(b.getId(),b.getBatchNo(),b.getExpiryDate(),b.getQuantity(),b.getImportPrice(),b.getSupplier(),b.getReceivedAt(),true)).toList();
        List<BatchRow> soon=batches.findAll().stream().filter(b->!b.getExpiryDate().isBefore(today)&&!b.getExpiryDate().isAfter(today.plusDays(30))).map(b->new BatchRow(b.getId(),b.getBatchNo(),b.getExpiryDate(),b.getQuantity(),b.getImportPrice(),b.getSupplier(),b.getReceivedAt(),false)).toList();
        return java.util.Map.of("lowStock",low,"expiringSoon",soon,"expired",expired);
    }

    @Transactional(readOnly=true)
    public List<PrescriptionRow> prescriptions(String q, String status) {
        return prescriptions.findAll().stream()
                .filter(p -> status == null || status.isBlank() || p.getStatus().name().equals(status))
                .filter(p -> q == null || q.isBlank() || (p.getNationalRxCode() != null && p.getNationalRxCode().contains(q)))
                .sorted(Comparator.comparing(Prescription::getId).reversed())
                .map(p -> new PrescriptionRow(p.getId(), p.getAppointmentId(), p.getNationalRxCode(), p.getStatus().name(), p.getSignedAt(), p.getDispensedAt(), prescriptionItems.findByPrescriptionId(p.getId()).size()))
                .toList();
    }

    private PrescriptionDetail detail(Prescription p){return new PrescriptionDetail(p.getId(),p.getAppointmentId(),p.getNationalRxCode(),p.getStatus().name(),p.getSignedAt(),p.getDispensedAt(),prescriptionItems.findByPrescriptionId(p.getId()).stream().map(this::itemRow).toList(),p.getSignedWarnings()==null?List.of():p.getSignedWarnings(),p.getAllergyOverrideReason(),AiReview.of(p,OffsetDateTime.now()));}
    private PrescriptionItemRow itemRow(PrescriptionItem i){return new PrescriptionItemRow(i.getId(),i.getDrug().getId(),i.getDrug().getName(),i.getQuantity(),i.getDosage(),i.getDays(),i.getSubstituteDrug()==null?null:i.getSubstituteDrug().getId(),i.getSubstituteDrug()==null?null:i.getSubstituteDrug().getName(),i.getSubstituteStatus()==null?null:i.getSubstituteStatus().name(),i.intake()==null?null:i.intake().text());}
    private Drug drug(Long id){return drugs.findById(id).orElseThrow(() -> ApiException.notFound("DRUG_NOT_FOUND","Không tìm thấy thuốc"));}
    private int available(Long drugId){return batches.findByDrugIdOrderByExpiryDateAscIdAsc(drugId).stream().filter(b->b.getQuantity()>0&&!b.getExpiryDate().isBefore(LocalDate.now())).mapToInt(DrugBatch::getQuantity).sum();}
    private void consumeFefo(Long drugId,int quantity){int left=quantity; for(DrugBatch b:batches.fefoAvailable(drugId,LocalDate.now())){b=batches.lockById(b.getId()).orElse(b); int n=Math.min(left,b.getQuantity()); b.setQuantity(b.getQuantity()-n); batches.save(b); left-=n; if(left==0)return;} if(left>0)throw ApiException.badRequest("INSUFFICIENT_STOCK","Không đủ tồn kho");}
    private static String blank(String s){return s==null||s.isBlank()?null:s.trim();}
}
