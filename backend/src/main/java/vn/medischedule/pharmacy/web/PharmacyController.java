package vn.medischedule.pharmacy.web;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import vn.medischedule.auth.security.AuthUser;
import vn.medischedule.pharmacy.dto.PharmacyDtos.*;
import vn.medischedule.pharmacy.service.PharmacyService;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/pharmacy")
@PreAuthorize("hasAnyRole('ADMIN','PHARMACIST')")
@RequiredArgsConstructor
public class PharmacyController {
    private final PharmacyService service;

    @GetMapping("/drugs")
    public List<DrugRow> drugs(@RequestParam(required=false) String q,
                               @RequestParam(required=false) Boolean active) {
        return service.listDrugs(q, active);
    }

    @GetMapping("/drugs/{id}")
    public DrugRow drug(@PathVariable Long id) { return service.getDrug(id); }

    @GetMapping("/drugs/{id}/batches")
    public List<BatchRow> batches(@PathVariable Long id) { return service.batches(id); }

    @PostMapping("/drugs/{id}/batches")
    @ResponseStatus(HttpStatus.CREATED)
    public BatchRow addBatch(@PathVariable Long id, @Valid @RequestBody BatchRequest req) {
        return service.addBatch(id, req);
    }

    @GetMapping("/stock/alerts")
    public Map<String, Object> stockAlerts() { return service.stockAlerts(); }

    @PostMapping("/stock-adjustments")
    public StockAdjustmentRow adjust(@AuthenticationPrincipal AuthUser me,
                                     @Valid @RequestBody StockAdjustmentRequest req) {
        return service.adjustStock(me.id(), req);
    }

    @PostMapping("/purchase-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public PurchaseRequestRow purchase(@AuthenticationPrincipal AuthUser me,
                                       @Valid @RequestBody PurchaseRequestRequest req) {
        return service.createPurchase(me.id(), req);
    }

    @GetMapping("/purchase-requests")
    public List<PurchaseRequestRow> purchases() { return service.purchaseRequests(); }

    @GetMapping("/prescriptions")
    public List<PrescriptionRow> prescriptions(@RequestParam(required=false) String q,
                                               @RequestParam(required=false) String status) {
        return service.prescriptions(q, status);
    }

    @GetMapping("/prescriptions/{id}")
    public PrescriptionDetail prescription(@PathVariable Long id) { return service.prescription(id); }

    @PostMapping("/prescriptions/{id}/dispense")
    public DispenseResult dispense(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return service.dispense(me.id(), id);
    }

    @PostMapping("/prescriptions/{prescriptionId}/items/{itemId}/substitutions")
    public PrescriptionItemRow substitute(@PathVariable Long prescriptionId,
                                          @PathVariable Long itemId,
                                          @Valid @RequestBody SubstituteRequest req) {
        return service.substitute(prescriptionId, itemId, req);
    }

    @PostMapping("/over-the-counter/sales")
    @ResponseStatus(HttpStatus.CREATED)
    public OverTheCounterSaleResponse overTheCounterSale(@Valid @RequestBody OverTheCounterSaleRequest req) {
        return service.overTheCounterSale(req.patientId(), req);
    }
}
