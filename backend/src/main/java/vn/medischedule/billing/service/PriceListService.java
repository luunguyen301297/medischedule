package vn.medischedule.billing.service;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.medischedule.billing.domain.MedicalService;
import vn.medischedule.billing.domain.MedicalService.Type;
import vn.medischedule.billing.dto.BillingDtos.DesignationFee;
import vn.medischedule.billing.dto.BillingDtos.ServiceRequest;
import vn.medischedule.billing.dto.BillingDtos.ServiceResponse;
import vn.medischedule.billing.dto.BillingDtos.SpecialtyFeeRequest;
import vn.medischedule.billing.dto.BillingDtos.SpecialtyFeeRow;
import vn.medischedule.billing.repository.MedicalServiceRepository;
import vn.medischedule.clinic.dto.ClinicDtos.SpecialtyResponse;
import vn.medischedule.clinic.service.ClinicCatalogService;
import vn.medischedule.common.exception.ApiException;

import java.math.BigDecimal;
import java.text.Collator;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Bảng giá dịch vụ: phí khám, cận lâm sàng, phí chỉ định bác sĩ theo khoa (spec price-list).
 * Phí khám gắn khoa và phí chỉ định sửa theo từng khoa (spec modify-price-list-specialty-fee).
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PriceListService {

    private static final Comparator<String> VI = Collator.getInstance(Locale.forLanguageTag("vi"))::compare;
    private static final int NAME_MAX = 200;
    private static final String CONSULT_PREFIX = "Phí khám ";
    private static final String DESIGNATION_PREFIX = "Phí chỉ định bác sĩ ";
    private static final String UQ_CONSULT = "uq_service_consult_specialty";
    private static final String UQ_DESIGNATION = "uq_service_designation_fee_specialty";

    private final MedicalServiceRepository services;
    private final ClinicCatalogService catalog;

    /**
     * AC-03: lọc theo loại, khoa, tên; sắp theo loại → khoa (dùng chung trước) → tên.
     * others = true: chỉ tab Dịch vụ khác — cận lâm sàng và phí khám dùng chung (AC-18).
     */
    @Transactional(readOnly = true)
    public List<ServiceResponse> list(Type type, Long specialtyId, String q, boolean others) {
        Map<Long, String> names = catalog.listSpecialties().stream()
                .collect(Collectors.toMap(SpecialtyResponse::id, SpecialtyResponse::name));
        String term = q == null ? "" : q.trim().toLowerCase(Locale.forLanguageTag("vi"));
        return services.findAll().stream()
                .filter(s -> !others || !isSpecialtyTabType(s.getType(), s.getSpecialtyId()))
                .filter(s -> type == null || s.getType() == type)
                .filter(s -> specialtyId == null || specialtyId.equals(s.getSpecialtyId()))
                .filter(s -> term.isEmpty() || s.getName().toLowerCase(Locale.forLanguageTag("vi")).contains(term))
                .map(s -> toResponse(s, names))
                .sorted(Comparator.comparing((ServiceResponse r) -> r.type().ordinal())
                        .thenComparing(r -> r.specialtyName() == null ? "" : r.specialtyName(), VI)
                        .thenComparing(ServiceResponse::name, VI))
                .toList();
    }

    @Transactional(readOnly = true)
    public ServiceResponse requireActiveLab(Long serviceId) {
        MedicalService s = find(serviceId);
        if (!s.isActive() || s.getType() != Type.LAB) {
            throw ApiException.badRequest("LAB_SERVICE_INVALID", "Dịch vụ cận lâm sàng không tồn tại hoặc đã ngừng áp dụng");
        }
        return toResponse(s, Map.of());
    }

    /** AC-04..08; phí khám theo khoa và phí chỉ định không tạo ở đây (AC-19). */
    public ServiceResponse create(ServiceRequest req) {
        MedicalService s = new MedicalService();
        apply(s, req, true);
        return save(s);
    }

    /** AC-05..08; đổi loại/khoa cũng phải qua kiểm AC-06/07 (TL Action Item 4). */
    public ServiceResponse update(Long id, ServiceRequest req) {
        MedicalService s = find(id);
        rejectSpecialtyTabType(s.getType(), s.getSpecialtyId());
        apply(s, req, !req.type().equals(s.getType()) || !Objects.equals(req.specialtyId(), s.getSpecialtyId()));
        return save(s);
    }

    /** AC-09: ngừng / mở lại; mở lại kiểm trùng tên, phí chỉ định và phí khám theo khoa trước khi bật (AC-16). */
    public ServiceResponse setActive(Long id, boolean active) {
        MedicalService s = find(id);
        if (active && !s.isActive()) {
            checkUnique(s.getId(), s.getName(), s.getType(), s.getSpecialtyId());
        }
        s.setActive(active);
        return save(s);
    }

    /**
     * AC-02..04: mỗi khoa một dòng với phí khám và phí chỉ định đang áp dụng (null = Chưa khai báo).
     * Gồm khoa đang hoạt động và khoa đã ngừng còn ít nhất một giá đang áp dụng; sắp theo tên khoa.
     */
    @Transactional(readOnly = true)
    public List<SpecialtyFeeRow> bySpecialty() {
        Map<Long, Map<Type, BigDecimal>> fees = new HashMap<>();
        for (MedicalService s : services.findByTypeInAndActiveTrueAndSpecialtyIdIsNotNull(
                List.of(Type.CONSULT, Type.DESIGNATION_FEE))) {
            fees.computeIfAbsent(s.getSpecialtyId(), k -> new EnumMap<>(Type.class)).put(s.getType(), s.getPrice());
        }
        return catalog.listSpecialties().stream()
                .filter(sp -> sp.active() || fees.containsKey(sp.id()))
                .map(sp -> {
                    Map<Type, BigDecimal> f = fees.getOrDefault(sp.id(), Map.of());
                    return new SpecialtyFeeRow(sp.id(), sp.name(), sp.active(),
                            f.get(Type.CONSULT), f.get(Type.DESIGNATION_FEE));
                })
                .sorted(Comparator.comparing(SpecialtyFeeRow::specialtyName, VI))
                .toList();
    }

    /**
     * AC-06..13, AC-15: lưu cả hai giá của khoa trong một transaction. Với từng loại: null + có mục → ngừng mục (AC-09);
     * giá + có mục → đổi giá (AC-08); giá + chưa có → tạo mục tên tự sinh (AC-10, AC-13), khoa đã ngừng thì từ chối (GĐ-06).
     */
    public SpecialtyFeeRow saveSpecialtyFees(Long specialtyId, SpecialtyFeeRequest req) {
        SpecialtyResponse sp = catalog.listSpecialties().stream()
                .filter(x -> x.id().equals(specialtyId))
                .findFirst()
                .orElseThrow(() -> ApiException.notFound("SPECIALTY_NOT_FOUND", "Chuyên khoa không tồn tại"));
        Optional<MedicalService> consult =
                services.findFirstByTypeAndSpecialtyIdAndActiveTrue(Type.CONSULT, specialtyId);
        Optional<MedicalService> designation =
                services.findFirstByTypeAndSpecialtyIdAndActiveTrue(Type.DESIGNATION_FEE, specialtyId);
        // Kiểm hết trước khi ghi để không loại nào bị lưu dở (AC-07)
        if (!sp.active() && ((req.consultFee() != null && consult.isEmpty())
                || (req.designationFee() != null && designation.isEmpty()))) {
            throw ApiException.badRequest("SPECIALTY_INVALID",
                    "Chuyên khoa đã ngừng hoạt động, không thêm được giá mới");
        }
        applyFee(sp, Type.CONSULT, CONSULT_PREFIX, consult, req.consultFee());
        applyFee(sp, Type.DESIGNATION_FEE, DESIGNATION_PREFIX, designation, req.designationFee());
        return new SpecialtyFeeRow(sp.id(), sp.name(), sp.active(), req.consultFee(), req.designationFee());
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

    private void applyFee(SpecialtyResponse sp, Type type, String prefix, Optional<MedicalService> current,
                          BigDecimal price) {
        MedicalService s;
        if (price == null) {
            if (current.isEmpty()) {
                return;
            }
            s = current.get();
            s.setActive(false);
        } else if (current.isPresent()) {
            s = current.get();
            s.setPrice(price);
        } else {
            s = new MedicalService();
            s.setName(autoName(prefix, sp.name()));
            s.setType(type);
            s.setSpecialtyId(sp.id());
            s.setPrice(price);
        }
        // Index unique là chốt cuối khi hai Admin cùng tạo (AC-15, TL Action Item 3)
        try {
            services.saveAndFlush(s);
        } catch (DataIntegrityViolationException e) {
            String cause = String.valueOf(e.getMostSpecificCause().getMessage());
            if (cause.contains(UQ_CONSULT) || cause.contains(UQ_DESIGNATION)) {
                throw new ApiException(HttpStatus.CONFLICT, "PRICE_CONFLICT", "Dữ liệu đã thay đổi, vui lòng tải lại");
            }
            throw e;
        }
    }

    /** AC-13 + TL Action Item 4: tên khoa đã trim, cắt còn 200 ký tự. */
    private static String autoName(String prefix, String specialtyName) {
        String name = prefix + specialtyName.trim();
        return name.length() > NAME_MAX ? name.substring(0, NAME_MAX) : name;
    }

    private void apply(MedicalService s, ServiceRequest req, boolean specialtyChanged) {
        String name = req.name().trim().replaceAll("\\s+", " ");
        rejectSpecialtyTabType(req.type(), req.specialtyId());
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

    /** Phí khám gắn khoa và phí chỉ định chỉ thuộc tab Theo chuyên khoa. */
    private static boolean isSpecialtyTabType(Type type, Long specialtyId) {
        return type == Type.DESIGNATION_FEE || (type == Type.CONSULT && specialtyId != null);
    }

    /** AC-19: tab Dịch vụ khác không tạo / sửa phí khám theo khoa và phí chỉ định. */
    private static void rejectSpecialtyTabType(Type type, Long specialtyId) {
        if (isSpecialtyTabType(type, specialtyId)) {
            throw ApiException.badRequest("USE_SPECIALTY_TAB",
                    "Phí khám theo khoa và phí chỉ định sửa ở tab Theo chuyên khoa");
        }
    }

    private void checkUnique(Long id, String name, Type type, Long specialtyId) {
        long self = id == null ? 0L : id;
        if (type == Type.DESIGNATION_FEE
                && services.existsByTypeAndSpecialtyIdAndActiveTrueAndIdNot(type, specialtyId, self)) {
            throw feeExists();
        }
        if (type == Type.CONSULT && specialtyId != null
                && services.existsByTypeAndSpecialtyIdAndActiveTrueAndIdNot(type, specialtyId, self)) {
            throw consultFeeExists();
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
            String cause = String.valueOf(e.getMostSpecificCause().getMessage());
            if (cause.contains(UQ_DESIGNATION)) {
                throw feeExists();
            }
            if (cause.contains(UQ_CONSULT)) {
                throw consultFeeExists();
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

    private static ApiException consultFeeExists() {
        return new ApiException(HttpStatus.CONFLICT, "CONSULT_FEE_EXISTS",
                "Chuyên khoa này đã có phí khám đang áp dụng");
    }

    private static ServiceResponse toResponse(MedicalService s, Map<Long, String> specialtyNames) {
        return new ServiceResponse(s.getId(), s.getName(), s.getType(), s.getSpecialtyId(),
                s.getSpecialtyId() == null ? null : specialtyNames.get(s.getSpecialtyId()), s.getPrice(), s.isActive());
    }
}
