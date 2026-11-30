package vn.medischedule.billing.web;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.medischedule.billing.domain.MedicalService;
import vn.medischedule.billing.dto.BillingDtos.ServiceRequest;
import vn.medischedule.billing.dto.BillingDtos.ServiceResponse;
import vn.medischedule.billing.dto.BillingDtos.SpecialtyFeeRequest;
import vn.medischedule.billing.dto.BillingDtos.SpecialtyFeeRow;
import vn.medischedule.billing.service.PriceListService;

import java.util.List;

/** Cài đặt > Bảng giá, chỉ ADMIN (chặn cả ở SecurityConfig: /api/admin/**). */
@RestController
@RequestMapping("/api/admin/services")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminPriceListController {

    private final PriceListService prices;

    @GetMapping
    public List<ServiceResponse> list(@RequestParam(required = false) MedicalService.Type type,
                                      @RequestParam(required = false) Long specialtyId,
                                      @RequestParam(required = false) String q,
                                      @RequestParam(defaultValue = "false") boolean others) {
        return prices.list(type, specialtyId, q, others);
    }

    /** Tab Theo chuyên khoa: mỗi khoa một dòng phí khám + phí chỉ định. */
    @GetMapping("/by-specialty")
    public List<SpecialtyFeeRow> bySpecialty() {
        return prices.bySpecialty();
    }

    @PutMapping("/by-specialty/{specialtyId}")
    public SpecialtyFeeRow saveSpecialtyFees(@PathVariable Long specialtyId,
                                             @Valid @RequestBody SpecialtyFeeRequest req) {
        return prices.saveSpecialtyFees(specialtyId, req);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ServiceResponse create(@Valid @RequestBody ServiceRequest req) {
        return prices.create(req);
    }

    @PutMapping("/{id}")
    public ServiceResponse update(@PathVariable Long id, @Valid @RequestBody ServiceRequest req) {
        return prices.update(id, req);
    }

    @PatchMapping("/{id}/active")
    public ServiceResponse setActive(@PathVariable Long id, @RequestParam boolean value) {
        return prices.setActive(id, value);
    }
}
