package vn.medischedule.commission.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.medischedule.clinic.dto.ClinicDtos.DoctorStaffInfo;
import vn.medischedule.clinic.service.ClinicCatalogService;
import vn.medischedule.commission.domain.CommissionPolicy;
import vn.medischedule.commission.domain.DoctorCommission;
import vn.medischedule.commission.dto.DoctorIncomeDtos.DisputeRequest;
import vn.medischedule.commission.dto.DoctorIncomeDtos.DoctorIncomeResponse;
import vn.medischedule.commission.dto.DoctorIncomeDtos.IncomeVisitItem;
import vn.medischedule.commission.dto.DoctorIncomeDtos.PolicySummary;
import vn.medischedule.commission.repository.CommissionPolicyRepository;
import vn.medischedule.commission.repository.DoctorCommissionRepository;
import vn.medischedule.commission.service.DoctorVisitIncomeProvider.CompletedVisitIncomeSource;
import vn.medischedule.common.exception.ApiException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

/** Xem thu nhập, hoa hồng, thưởng theo tháng & gửi yêu cầu đối soát của chính bác sĩ (D7). */
@Service
@Transactional
public class DoctorIncomeService {

    private static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final CommissionPolicyRepository policies;
    private final DoctorCommissionRepository commissions;
    private final ClinicCatalogService catalog;
    private final List<DoctorVisitIncomeProvider> visitProviders;

    @Autowired
    public DoctorIncomeService(CommissionPolicyRepository policies,
                               DoctorCommissionRepository commissions,
                               ClinicCatalogService catalog,
                               @Autowired(required = false) List<DoctorVisitIncomeProvider> visitProviders) {
        this.policies = policies;
        this.commissions = commissions;
        this.catalog = catalog;
        this.visitProviders = visitProviders == null ? List.of() : visitProviders;
    }

    @Transactional(readOnly = true)
    public DoctorIncomeResponse getMyIncome(Long userId, String monthStr) {
        DoctorStaffInfo doc = catalog.requireDoctorStaff(userId);
        YearMonth ym = parseMonth(monthStr);
        LocalDate monthStart = ym.atDay(1);
        LocalDate monthEnd = ym.atEndOfMonth();

        Optional<DoctorCommission> existing = commissions.findByDoctorIdAndMonth(doc.staffId(), monthStart);
        CommissionPolicy policy = existing.map(DoctorCommission::getPolicy)
                .orElseGet(() -> resolvePolicy(monthEnd));

        List<CompletedVisitIncomeSource> rawVisits = fetchVisits(doc.staffId(), monthStart, monthEnd);
        List<IncomeVisitItem> items = rawVisits.stream().map(v -> computeItem(v, policy)).toList();

        boolean locked = existing.isPresent() && existing.get().getStatus() == DoctorCommission.Status.LOCKED;
        int visitCount = locked ? existing.get().getVisitCount() : items.size();
        int designatedCount = locked ? existing.get().getDesignatedCount()
                : (int) rawVisits.stream().filter(CompletedVisitIncomeSource::designated).count();
        BigDecimal totalAmount = locked ? existing.get().getAmount()
                : items.stream().map(IncomeVisitItem::totalEarned).reduce(BigDecimal.ZERO, BigDecimal::add);

        return new DoctorIncomeResponse(
                ym.toString(),
                locked ? DoctorCommission.Status.LOCKED.name() : DoctorCommission.Status.DRAFT.name(),
                toPolicySummary(policy),
                visitCount,
                designatedCount,
                totalAmount,
                existing.map(c -> c.getDisputeStatus() == null ? null : c.getDisputeStatus().name()).orElse(null),
                existing.map(DoctorCommission::getDisputeNote).orElse(null),
                items);
    }

    public DoctorIncomeResponse submitDispute(Long userId, DisputeRequest req) {
        DoctorStaffInfo doc = catalog.requireDoctorStaff(userId);
        YearMonth ym = parseMonth(req.month());
        LocalDate monthStart = ym.atDay(1);
        LocalDate monthEnd = ym.atEndOfMonth();

        DoctorCommission dc = commissions.findByDoctorIdAndMonth(doc.staffId(), monthStart).orElseGet(() -> {
            CommissionPolicy policy = resolvePolicy(monthEnd);
            List<CompletedVisitIncomeSource> rawVisits = fetchVisits(doc.staffId(), monthStart, monthEnd);
            List<IncomeVisitItem> items = rawVisits.stream().map(v -> computeItem(v, policy)).toList();
            DoctorCommission created = new DoctorCommission();
            created.setDoctorId(doc.staffId());
            created.setMonth(monthStart);
            created.setPolicy(policy);
            created.setVisitCount(items.size());
            created.setDesignatedCount((int) rawVisits.stream().filter(CompletedVisitIncomeSource::designated).count());
            created.setAmount(items.stream().map(IncomeVisitItem::totalEarned).reduce(BigDecimal.ZERO, BigDecimal::add));
            created.setStatus(DoctorCommission.Status.DRAFT);
            return created;
        });

        if (dc.getDisputeStatus() == DoctorCommission.DisputeStatus.OPEN) {
            throw new ApiException(HttpStatus.CONFLICT, "DISPUTE_ALREADY_OPEN",
                    "Tháng này đã có yêu cầu đối soát đang chờ xử lý");
        }
        dc.setDisputeStatus(DoctorCommission.DisputeStatus.OPEN);
        dc.setDisputeNote(req.note().trim());
        commissions.saveAndFlush(dc);
        return getMyIncome(userId, ym.toString());
    }

    private CommissionPolicy resolvePolicy(LocalDate monthEnd) {
        return policies.findFirstByEffectiveFromLessThanEqualOrderByEffectiveFromDesc(monthEnd)
                .or(() -> policies.findFirstByOrderByEffectiveFromAsc())
                .orElseThrow(() -> ApiException.notFound("COMMISSION_POLICY_MISSING",
                        "Chưa cấu hình chính sách hoa hồng phòng khám"));
    }

    private List<CompletedVisitIncomeSource> fetchVisits(Long doctorStaffId, LocalDate from, LocalDate to) {
        for (DoctorVisitIncomeProvider p : visitProviders) {
            return p.findCompletedVisits(doctorStaffId, from, to);
        }
        return List.of();
    }

    private static IncomeVisitItem computeItem(CompletedVisitIncomeSource v, CommissionPolicy p) {
        BigDecimal consultFee = v.consultFee() != null ? v.consultFee() : BigDecimal.ZERO;
        BigDecimal perVisit = p.getPerVisitAmount() != null ? p.getPerVisitAmount() : BigDecimal.ZERO;
        BigDecimal consultPct = p.getConsultPercent() != null ? p.getConsultPercent() : BigDecimal.ZERO;
        BigDecimal consultEarned = consultFee.multiply(consultPct)
                .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP);
        BigDecimal designationEarned = v.designated() && p.getDesignationBonus() != null
                ? p.getDesignationBonus() : BigDecimal.ZERO;
        BigDecimal total = perVisit.add(consultEarned).add(designationEarned);
        return new IncomeVisitItem(
                v.appointmentId(),
                v.bookingCode(),
                v.visitDate(),
                v.patientName(),
                v.specialtyName(),
                v.designated(),
                consultFee,
                perVisit,
                consultEarned,
                designationEarned,
                total);
    }

    private static PolicySummary toPolicySummary(CommissionPolicy p) {
        return new PolicySummary(p.getId(), p.getEffectiveFrom(), p.getPerVisitAmount(),
                p.getConsultPercent(), p.getDesignationBonus());
    }

    private static YearMonth parseMonth(String monthStr) {
        if (monthStr == null || monthStr.isBlank()) {
            return YearMonth.now(CLINIC_ZONE);
        }
        try {
            return YearMonth.parse(monthStr.trim());
        } catch (Exception e) {
            throw ApiException.badRequest("INVALID_MONTH", "Định dạng tháng không hợp lệ (YYYY-MM)");
        }
    }
}
