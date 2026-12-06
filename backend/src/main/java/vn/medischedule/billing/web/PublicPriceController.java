package vn.medischedule.billing.web;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.medischedule.billing.dto.BillingDtos.DesignationFee;
import vn.medischedule.billing.service.PriceListService;

import java.util.List;

/** Phí chỉ định bác sĩ theo khoa cho form đặt lịch (public theo SecurityConfig: /api/public/**). */
@RestController
@RequestMapping("/api/public/designation-fees")
@RequiredArgsConstructor
public class PublicPriceController {

    private final PriceListService prices;

    @GetMapping
    public List<DesignationFee> list() {
        return prices.designationFees();
    }
}
