package vn.medischedule.billing.service;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.medischedule.billing.domain.MedicalService;
import vn.medischedule.billing.dto.BillingDtos.DesignationFee;
import vn.medischedule.billing.dto.BillingDtos.ServiceRequest;
import vn.medischedule.billing.dto.BillingDtos.ServiceResponse;
import vn.medischedule.billing.repository.MedicalServiceRepository;
import vn.medischedule.clinic.dto.ClinicDtos.SpecialtyResponse;
import vn.medischedule.clinic.service.ClinicCatalogService;
import vn.medischedule.common.exception.ApiException;

import java.math.BigDecimal;
import java.text.Collator;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/** Bảng giá dịch vụ: phí khám, cận lâm sàng, phí chỉ định bác sĩ theo khoa (spec price-list). */
@Service
@RequiredArgsConstructor
@Transactional
public class PriceListService {

    private static final Comparator<String> VI = Collator.getInstance(Locale.forLanguageTag("vi"))::compare;

    private final MedicalServiceRepository services;
    private final ClinicCatalogService catalog;

    /** AC-03: lọc theo loại, khoa, tên; sắp theo loại → khoa (dùng chung trước) → tên. */
    @Transactional(readOnly = true)
    public List<ServiceResponse> list(MedicalService.Type type, Long specialtyId, String q) {
        Map<Long, String> names = catalog.listSpecialties().stream()
                .collect(Collectors.toMap(SpecialtyResponse::id, SpecialtyResponse::name));
        String term = q == null ? "" : q.trim().toLowerCase(Locale.forLanguageTag("vi"));
        return services.findAll().stream()
                .filter(s -> type == null || s.getType() == type)
                .filter(s -> specialtyId == null || specialtyId.equals(s.getSpecialtyId()))
                .filter(s -> term.isEmpty() || s.getName().toLowerCase(Locale.forLanguageTag("vi")).contains(term))
                .map(s -> toResponse(s, names))
                .sorted(Comparator.comparing((ServiceResponse r) -> r.type().ordinal())
                        .thenComparing(r -> r.specialtyName() == null ? "" : r.specialtyName(), VI)
                        .thenComparing(ServiceResponse::name, VI))
                .toList();
    }

    /** AC-04..08. */
    public ServiceResponse create(ServiceRequest req) {
        MedicalService s = new MedicalService();
        apply(s, req, true);
        return save(s);
    }

    /** AC-05..08; đổi loại/khoa cũng phải qua kiểm AC-06/07 (TL Action Item 4). */
    public ServiceResponse update(Long id, ServiceRequest req) {
        MedicalService s = find(id);
        apply(s, req, !req.type().equals(s.getType()) || !Objects.equals(req.specialtyId(), s.getSpecialtyId()));
        return save(s);
    }

    /** AC-09: ngừng / mở lại; mở lại kiểm trùng tên và phí chỉ định trước khi bật (TL Action Item 2). */
    public ServiceResponse setActive(Long id, boolean active) {
        MedicalService s = find(id);
        if (active && !s.isActive()) {
            checkUnique(s.getId(), s.getName(), s.getType(), s.getSpecialtyId());
        }
        s.setActive(active);
        return save(s);
    }

    /** Phí chỉ định đang áp dụng của khoa; 0 khi khoa null, chưa khai báo hoặc đã ngừng (AC-14). */
    @Transactional(readOnly = true)
    public BigDecimal designationFee(Long specialtyId) {
        if (specialtyId == null) {
            return BigDecimal.ZERO;
        }
        return services.findFirstByTypeAndSpecialtyIdAndActiveTrue(MedicalService.Type.DESIGNATION_FEE, specialtyId)
                .map(MedicalService::getPrice).orElse(BigDecimal.ZERO);
    }

    /** AC-17: phí chỉ định đang áp dụng theo khoa, cho form đặt lịch. */
    @Transactional(readOnly = true)
    public List<DesignationFee> designationFees() {
        return services.findByTypeAndActiveTrue(MedicalService.Type.DESIGNATION_FEE).stream()
                .filter(s -> s.getSpecialtyId() != null)
                .map(s -> new DesignationFee(s.getSpecialtyId(), s.getPrice()))
                .toList();
    }

    private void apply(MedicalService s, ServiceRequest req, boolean specialtyChanged) {
        String name = req.name().trim().replaceAll("\\s+", " ");
        if (req.type() == MedicalService.Type.DESIGNATION_FEE && req.specialtyId() == null) {
            throw ApiException.badRequest("SPECIALTY_REQUIRED", "Phí chỉ định phải gắn với một chuyên khoa");
        }
        // AC-10: chỉ chọn được khoa đang hoạt động; giữ nguyên khoa cũ (đã ngừng) khi chỉ sửa tên/giá
        if (specialtyChanged && req.specialtyId() != null && catalog.activeSpecialtyOptions().stream()
                .noneMatch(o -> o.id().equals(req.specialtyId()))) {
            throw ApiException.badRequest("SPECIALTY_INVALID", "Chuyên khoa không tồn tại hoặc đã ngừng hoạt động");
        }
        if (s.getId() == null || s.isActive()) {
            checkUnique(s.getId(), name, req.type(), req.specialtyId());
        }
        s.setName(name);
        s.setType(req.type());
        s.setSpecialtyId(req.specialtyId());
        s.setPrice(req.price());
    }

    private void checkUnique(Long id, String name, MedicalService.Type type, Long specialtyId) {
        long self = id == null ? 0L : id;
        if (type == MedicalService.Type.DESIGNATION_FEE
                && services.existsByTypeAndSpecialtyIdAndActiveTrueAndIdNot(type, specialtyId, self)) {
            throw feeExists();
        }
        if (services.existsActiveName(name, type.name(), specialtyId, self)) {
            throw new ApiException(HttpStatus.CONFLICT, "SERVICE_NAME_EXISTS",
                    "Đã có dịch vụ đang áp dụng cùng tên trong loại và chuyên khoa này");
        }
    }

    /** Index unique là chốt cuối khi hai Admin cùng lưu (TL Action Item 1). */
    private ServiceResponse save(MedicalService s) {
        try {
            s = services.saveAndFlush(s);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("uq_service_designation_fee_specialty")) {
                throw feeExists();
            }
            throw e;
        }
        Map<Long, String> names = s.getSpecialtyId() == null ? Map.of() : catalog.listSpecialties().stream()
                .collect(Collectors.toMap(SpecialtyResponse::id, SpecialtyResponse::name));
        return toResponse(s, names);
    }

    private MedicalService find(Long id) {
        return services.findById(id)
                .orElseThrow(() -> ApiException.notFound("SERVICE_NOT_FOUND", "Dịch vụ không tồn tại"));
    }

    private static ApiException feeExists() {
        return new ApiException(HttpStatus.CONFLICT, "DESIGNATION_FEE_EXISTS",
                "Chuyên khoa này đã có phí chỉ định đang áp dụng");
    }

    private static ServiceResponse toResponse(MedicalService s, Map<Long, String> specialtyNames) {
        return new ServiceResponse(s.getId(), s.getName(), s.getType(), s.getSpecialtyId(),
                s.getSpecialtyId() == null ? null : specialtyNames.get(s.getSpecialtyId()), s.getPrice(), s.isActive());
    }
}
