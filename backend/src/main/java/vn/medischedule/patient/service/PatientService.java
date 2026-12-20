package vn.medischedule.patient.service;

import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.medischedule.auth.domain.RoleCode;
import vn.medischedule.auth.domain.User;
import vn.medischedule.auth.dto.AuthDtos.UserBrief;
import vn.medischedule.auth.dto.AuthDtos.UserCreatedEvent;
import vn.medischedule.auth.service.AuthService;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.patient.domain.Patient;
import vn.medischedule.patient.dto.PatientDtos.PatientAccountCreated;
import vn.medischedule.patient.dto.PatientDtos.PatientLite;
import vn.medischedule.patient.dto.PatientDtos.PatientProfile;
import vn.medischedule.patient.dto.PatientDtos.PatientRequest;
import vn.medischedule.patient.dto.PatientDtos.ReceptionPatientRequest;
import vn.medischedule.patient.dto.PatientDtos.SelfPatientRequest;
import vn.medischedule.patient.repository.PatientRepository;

import java.security.SecureRandom;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional
public class PatientService {

    private static final Set<Short> BHYT_RATES = Set.of((short) 80, (short) 95, (short) 100);
    private static final String PHONE_REGEX = "^0\\d{9}$";
    private static final char[] TEMP_PASSWORD_CHARS =
            "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789".toCharArray();
    private static final int TEMP_PASSWORD_LENGTH = 6;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final PatientRepository patients;
    private final AuthService auth;

    /** Hồ sơ của tài khoản (mỗi tài khoản tối đa một hồ sơ). */
    @Transactional(readOnly = true)
    public Optional<PatientProfile> ownedBy(Long userId) {
        return patients.findByOwnerUserIdAndMergedIntoIsNullOrderByIdAsc(userId).stream()
                .findFirst()
                .map(PatientProfile::of);
    }

    /** Như {@link #ownedBy} nhưng dạng danh sách (0 hoặc 1 phần tử) cho API liệt kê hồ sơ của tài khoản. */
    @Transactional(readOnly = true)
    public List<PatientProfile> byOwner(Long userId) {
        return ownedBy(userId).stream().toList();
    }

    /**
     * Hồ sơ có thuộc tài khoản không — nguồn duy nhất cho kiểm sở hữu ở khu bệnh nhân (lịch hẹn, bệnh án). Hồ sơ đã gộp
     * vẫn tính theo chủ sở hữu của chính nó.
     */
    @Transactional(readOnly = true)
    public boolean isOwnedBy(Long patientId, Long userId) {
        return patientId != null && userId != null && patients.findById(patientId)
                .map(p -> userId.equals(p.getOwnerUserId()))
                .orElse(false);
    }

    /** Hồ sơ thuộc tài khoản; không có hoặc của tài khoản khác → 404 PATIENT_NOT_FOUND (không phân biệt hai trường hợp). */
    @Transactional(readOnly = true)
    public PatientProfile requireOwned(Long patientId, Long userId) {
        return patients.findById(patientId)
                .filter(p -> userId != null && userId.equals(p.getOwnerUserId()))
                .map(PatientProfile::of)
                .orElseThrow(() -> ApiException.notFound("PATIENT_NOT_FOUND", "Hồ sơ bệnh nhân không tồn tại"));
    }

    /** Admin tạo hồ sơ cho tài khoản chưa có hồ sơ; mã BN sinh theo id (BN000123). Đã có → 409 PROFILE_EXISTS. */
    public PatientProfile create(PatientRequest req) {
        if (req.ownerUserId() == null) {
            throw ApiException.badRequest("OWNER_REQUIRED", "Thiếu tài khoản sở hữu hồ sơ");
        }
        String nationalId = blankToNull(req.nationalId());
        if (nationalId != null && patients.existsByNationalId(nationalId)) {
            throw new ApiException(HttpStatus.CONFLICT, "NATIONAL_ID_EXISTS", "CCCD đã thuộc hồ sơ khác");
        }
        Patient p = new Patient();
        p.setOwnerUserId(req.ownerUserId());
        p.setSource(Patient.Source.RECEPTION);
        // ponytail: mã tạm rồi đổi theo id sau khi insert, khỏi tự đếm max (đua nhau khi tạo đồng thời)
        p.setPatientCode("TMP" + UUID.randomUUID().toString().substring(0, 16));
        apply(p, req);
        save(p);
        p.setPatientCode("BN%06d".formatted(p.getId()));
        return PatientProfile.of(save(p));
    }

    /** Hồ sơ còn hiệu lực theo SĐT khớp chính xác (GĐ-09); SĐT sai định dạng thì trả rỗng. */
    @Transactional(readOnly = true)
    public List<PatientLite> findByPhone(String phone) {
        String p = phone == null ? "" : phone.trim();
        if (!p.matches("^0\\d{9}$")) {
            return List.of();
        }
        return patients.findTop20ByPhoneAndMergedIntoIsNullOrderByIdAsc(p).stream().map(PatientLite::of).toList();
    }

    /** Hồ sơ còn hiệu lực để gắn lịch hẹn; đã gộp hoặc không có → PATIENT_NOT_FOUND. */
    @Transactional(readOnly = true)
    public PatientLite requireActive(Long id) {
        return patients.findById(id)
                .filter(x -> x.getMergedInto() == null)
                .map(PatientLite::of)
                .orElseThrow(() -> ApiException.notFound("PATIENT_NOT_FOUND", "Hồ sơ bệnh nhân không tồn tại"));
    }

    /** Tìm hồ sơ còn hiệu lực cho bác sĩ tra cứu EMR (D5) theo Mã BN, CCCD, SĐT hoặc họ tên. */
    @Transactional(readOnly = true)
    public List<PatientProfile> searchForDoctor(String q) {
        String raw = q == null ? "" : q.trim();
        if (raw.isEmpty()) {
            return List.of();
        }
        String esc = raw.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return patients.searchForDoctor(raw, esc.toUpperCase(Locale.ROOT) + "%", "%" + esc.toLowerCase(Locale.ROOT) + "%")
                .stream()
                .map(PatientProfile::of)
                .toList();
    }

    /** Hồ sơ đầy đủ còn hiệu lực cho bác sĩ xem; đã gộp hoặc không có → 404 PATIENT_NOT_FOUND. */
    @Transactional(readOnly = true)
    public PatientProfile requireActiveProfile(Long id) {
        return patients.findById(id)
                .filter(x -> x.getMergedInto() == null)
                .map(PatientProfile::of)
                .orElseThrow(() -> ApiException.notFound("PATIENT_NOT_FOUND", "Hồ sơ bệnh nhân không tồn tại"));
    }

    /**
     * Hồ sơ cùng SĐT và cùng họ tên (không phân biệt hoa thường, khoảng trắng thừa) thì dùng lại; không có thì tạo mới.
     * Tránh hồ sơ trùng khi lễ tân gõ lại tên khách quen mà không bấm chọn hồ sơ có sẵn.
     */
    public PatientLite findOrCreateAtReception(String fullName, String phone, LocalDate dateOfBirth, String gender) {
        String name = normalizeName(fullName);
        return patients.findTop20ByPhoneAndMergedIntoIsNullOrderByIdAsc(phone.trim()).stream()
                .filter(p -> normalizeName(p.getFullName()).equals(name))
                .findFirst()
                .map(PatientLite::of)
                .orElseGet(() -> createAtReception(fullName, phone, dateOfBirth, gender));
    }

    /** Như {@link #findOrCreateAtReception} nhưng hồ sơ mới có nguồn GUEST (khách tự đặt trên web, chưa gắn tài khoản). */
    public PatientLite findOrCreateGuest(String fullName, String phone) {
        String name = normalizeName(fullName);
        return patients.findTop20ByPhoneAndMergedIntoIsNullOrderByIdAsc(phone.trim()).stream()
                .filter(p -> normalizeName(p.getFullName()).equals(name))
                .findFirst()
                .map(PatientLite::of)
                .orElseGet(() -> PatientLite.of(createUnowned(fullName, phone, null, null, Patient.Source.GUEST)));
    }

    /**
     * Lễ tân gắn hồ sơ cho lịch chưa có hồ sơ (đặt hộ không SĐT) lúc check-in: hồ sơ cùng SĐT + họ tên thì dùng lại và
     * cập nhật thông tin vừa nhập, không có thì tạo mới như khách vãng lai.
     */
    public PatientLite findOrCreateFromReception(ReceptionPatientRequest req) {
        String name = normalizeName(req.fullName());
        return patients.findTop20ByPhoneAndMergedIntoIsNullOrderByIdAsc(req.phone().trim()).stream()
                .filter(p -> normalizeName(p.getFullName()).equals(name))
                .findFirst()
                .map(p -> updateAtReception(p.getId(), req))
                .orElseGet(() -> createAtReceptionFull(req));
    }

    /** Hồ sơ của tài khoản; chưa có thì tạo từ họ tên + SĐT tài khoản, nguồn APP. */
    public PatientLite findOrCreateSelf(Long userId, String fullName, String phone) {
        return patients.findByOwnerUserIdAndMergedIntoIsNullOrderByIdAsc(userId).stream()
                .findFirst()
                .map(PatientLite::of)
                .orElseGet(() -> {
                    Patient p = new Patient();
                    p.setOwnerUserId(userId);
                    p.setSource(Patient.Source.APP);
                    p.setPatientCode("TMP" + UUID.randomUUID().toString().substring(0, 16));
                    p.setFullName(fullName.trim());
                    p.setPhone(phone.trim());
                    save(p);
                    p.setPatientCode("BN%06d".formatted(p.getId()));
                    return PatientLite.of(save(p));
                });
    }

    /**
     * Tài khoản bệnh nhân vừa tạo (tự đăng ký hoặc admin tạo) có ngay hồ sơ đi khám từ họ tên + SĐT, nguồn APP.
     * Chạy cùng transaction với tạo tài khoản. Chưa có SĐT (admin tạo không nhập) thì bỏ qua: admin tạo sau trong hộp thoại hồ sơ.
     */
    @EventListener
    public void onUserCreated(UserCreatedEvent e) {
        if (RoleCode.PATIENT.equals(e.roleCode()) && e.phone() != null && !e.phone().isBlank()) {
            findOrCreateSelf(e.userId(), e.fullName(), e.phone());
        }
    }

    static String normalizeName(String s) {
        return s == null ? "" : Normalizer.normalize(s, Normalizer.Form.NFC).trim().replaceAll("\\s+", " ")
                .toLowerCase(Locale.forLanguageTag("vi"));
    }

    /** Lễ tân tạo hồ sơ cho khách chưa có tài khoản: chủ sở hữu NULL, nguồn RECEPTION (AC-12). */
    public PatientLite createAtReception(String fullName, String phone, LocalDate dateOfBirth, String gender) {
        return PatientLite.of(createUnowned(fullName, phone, dateOfBirth, gender, Patient.Source.RECEPTION));
    }

    private Patient createUnowned(String fullName, String phone, LocalDate dateOfBirth, String gender, Patient.Source source) {
        Patient p = new Patient();
        p.setSource(source);
        p.setPatientCode("TMP" + UUID.randomUUID().toString().substring(0, 16));
        p.setFullName(fullName.trim());
        p.setPhone(phone.trim());
        p.setDateOfBirth(dateOfBirth);
        p.setGender(blankToNull(gender));
        save(p);
        p.setPatientCode("BN%06d".formatted(p.getId()));
        return save(p);
    }

    public PatientProfile update(Long id, PatientRequest req) {
        Patient p = patients.findById(id)
                .filter(x -> x.getMergedInto() == null)
                .orElseThrow(() -> ApiException.notFound("PATIENT_NOT_FOUND", "Hồ sơ không tồn tại"));
        String nationalId = blankToNull(req.nationalId());
        if (nationalId != null && patients.existsByNationalIdAndIdNot(nationalId, id)) {
            throw new ApiException(HttpStatus.CONFLICT, "NATIONAL_ID_EXISTS", "CCCD đã thuộc hồ sơ khác");
        }
        if (req.bhytRate() != null && !BHYT_RATES.contains(req.bhytRate())) {
            throw ApiException.badRequest("BHYT_RATE_INVALID", "Mức hưởng BHYT: 80, 95 hoặc 100");
        }
        if (p.getOwnerUserId() != null) {
            auth.updateContact(p.getOwnerUserId(), req.fullName(), req.phone());
        }
        apply(p, req);
        return PatientProfile.of(save(p));
    }

    /**
     * Bệnh nhân tự cập nhật hồ sơ của chính tài khoản (AC-05…AC-12). Một transaction: SĐT trùng tài khoản khác thì không
     * lưu gì. Đổi số thẻ BHYT → xoá mức hưởng để quầy xác nhận lại (AC-09).
     */
    public PatientProfile updateMine(Long userId, SelfPatientRequest req) {
        Patient p = patients.findByOwnerUserIdAndMergedIntoIsNullOrderByIdAsc(userId).stream().findFirst()
                .orElseThrow(() -> ApiException.notFound("PATIENT_NOT_FOUND", "Hồ sơ bệnh nhân không tồn tại"));
        String nationalId = blankToNull(req.nationalId());
        if (nationalId != null && patients.existsByNationalIdAndIdNot(nationalId, p.getId())) {
            throw new ApiException(HttpStatus.CONFLICT, "NATIONAL_ID_EXISTS",
                    "CCCD đã thuộc hồ sơ khác, vui lòng liên hệ quầy lễ tân");
        }
        validateBhyt(req.bhytNumber(), null);
        auth.updateContact(userId, req.fullName(), req.phone());

        String bhyt = blankToNull(req.bhytNumber());
        bhyt = bhyt == null ? null : bhyt.toUpperCase(Locale.ROOT);
        if (!Objects.equals(bhyt, p.getBhytNumber())) {
            p.setBhytRate(null);
        }
        p.setFullName(req.fullName().trim());
        p.setDateOfBirth(req.dateOfBirth());
        p.setGender(blankToNull(req.gender()));
        p.setNationalId(nationalId);
        p.setPhone(req.phone().trim());
        p.setAddress(blankToNull(req.address()));
        p.setBhytNumber(bhyt);
        p.setBhytValidTo(req.bhytValidTo());
        p.setAllergyNote(blankToNull(req.allergyNote()));
        return PatientProfile.of(save(p));
    }

    /** users.id chủ sở hữu của hồ sơ bệnh nhân (rỗng nếu khách chưa gắn tài khoản). */
    @Transactional(readOnly = true)
    public Optional<Long> ownerUserIdOf(Long patientId) {
        if (patientId == null) {
            return Optional.empty();
        }
        return patients.findById(patientId).map(Patient::getOwnerUserId);
    }

    /** Đọc hồ sơ đầy đủ cho hộp thoại tại quầy lễ tân (kèm email thật nếu có và cờ SĐT đã gắn TK khác). */
    @Transactional(readOnly = true)
    public PatientLite getForReception(Long id) {
        Patient p = patients.findById(id)
                .filter(x -> x.getMergedInto() == null)
                .orElseThrow(() -> ApiException.notFound("PATIENT_NOT_FOUND", "Hồ sơ không tồn tại"));
        String email = p.getOwnerUserId() == null ? null
                : auth.briefs(List.of(p.getOwnerUserId())).values().stream()
                .map(b -> AuthService.publicEmail(b.email()))
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
        boolean phoneUsedByOther = false;
        if (p.getOwnerUserId() == null && p.getPhone() != null && !p.getPhone().isBlank()) {
            phoneUsedByOther = auth.phoneOwners(List.of(p.getPhone().trim())).containsKey(p.getPhone().trim());
        }
        return PatientLite.of(p, email, phoneUsedByOther);
    }

    /** Tìm kiếm phân trang hồ sơ còn hiệu lực tại quầy lễ tân theo tên, SĐT, CCCD hoặc mã bệnh nhân. */
    @Transactional(readOnly = true)
    public Page<PatientLite> searchForReception(String q, int page, int size) {
        String term = q == null ? "" : q.trim();
        String like = "%" + term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        int pageSize = Math.min(Math.max(size, 1), 100);
        int pageNo = Math.max(page, 0);
        long offset = (long) pageNo * pageSize;
        List<Patient> list = patients.searchForReception(term, like, pageSize, offset);
        List<Long> ownerIds = list.stream()
                .map(Patient::getOwnerUserId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, UserBrief> briefs = ownerIds.isEmpty() ? Map.of() : auth.briefs(ownerIds);
        List<String> unownedPhones = list.stream()
                .filter(p -> p.getOwnerUserId() == null && p.getPhone() != null && !p.getPhone().isBlank())
                .map(p -> p.getPhone().trim())
                .distinct()
                .toList();
        Map<String, Long> phoneOwners = unownedPhones.isEmpty() ? Map.of() : auth.phoneOwners(unownedPhones);
        List<PatientLite> rows = list.stream()
                .map(p -> {
                    UserBrief b = p.getOwnerUserId() == null ? null : briefs.get(p.getOwnerUserId());
                    String pubEmail = b == null ? null : AuthService.publicEmail(b.email());
                    boolean phoneUsedByOther = p.getOwnerUserId() == null
                            && p.getPhone() != null
                            && phoneOwners.containsKey(p.getPhone().trim());
                    return PatientLite.of(p, pubEmail, phoneUsedByOther);
                })
                .toList();
        long total = patients.countForReception(term, like);
        return new PageImpl<>(rows, PageRequest.of(pageNo, pageSize), total);
    }

    /**
     * Lễ tân cấp tài khoản đăng nhập bằng SĐT cho hồ sơ bệnh nhân đã tồn tại.
     * Mật khẩu 6 ký tự ngẫu nhiên được sinh an toàn và chỉ trả về một lần trong response.
     */
    public PatientAccountCreated createAccountForPatient(Long patientId) {
        Patient p = patients.findById(patientId)
                .filter(x -> x.getMergedInto() == null)
                .orElseThrow(() -> ApiException.notFound("PATIENT_NOT_FOUND", "Hồ sơ bệnh nhân không tồn tại"));
        if (p.getOwnerUserId() != null) {
            throw new ApiException(HttpStatus.CONFLICT, "PATIENT_ALREADY_HAS_ACCOUNT",
                    "Hồ sơ này đã được liên kết tài khoản");
        }
        String phone = p.getPhone() == null ? "" : p.getPhone().trim();
        if (phone.isEmpty()) {
            throw ApiException.badRequest("PHONE_REQUIRED", "Hồ sơ chưa có số điện thoại để tạo tài khoản");
        }
        if (!phone.matches(PHONE_REGEX)) {
            throw ApiException.badRequest("PHONE_INVALID",
                    "Số điện thoại không đúng định dạng 10 chữ số bắt đầu bằng 0");
        }
        String rawPassword = generateTempPassword();
        User created = auth.createPatientAccountByPhone(rawPassword, p.getFullName(), phone);
        p.setOwnerUserId(created.getId());
        save(p);
        return new PatientAccountCreated(p.getId(), p.getPatientCode(), created.getId(),
                p.getFullName(), phone, rawPassword);
    }

    /**
     * Lễ tân cấp lại mật khẩu tạm 6 ký tự ngẫu nhiên cho hồ sơ bệnh nhân đã có tài khoản.
     */
    public PatientAccountCreated resetPasswordForPatient(Long patientId) {
        Patient p = patients.findById(patientId)
                .filter(x -> x.getMergedInto() == null)
                .orElseThrow(() -> ApiException.notFound("PATIENT_NOT_FOUND", "Hồ sơ bệnh nhân không tồn tại"));
        if (p.getOwnerUserId() == null) {
            throw ApiException.badRequest("PATIENT_HAS_NO_ACCOUNT", "Hồ sơ này chưa được liên kết tài khoản");
        }
        String rawPassword = generateTempPassword();
        User updated = auth.resetPatientPassword(p.getOwnerUserId(), rawPassword);
        String loginPhone = updated.getPhone() != null && !updated.getPhone().isBlank()
                ? updated.getPhone() : p.getPhone();
        return new PatientAccountCreated(p.getId(), p.getPatientCode(), updated.getId(),
                p.getFullName(), loginPhone, rawPassword);
    }

    private static String generateTempPassword() {
        char[] buf = new char[TEMP_PASSWORD_LENGTH];
        for (int i = 0; i < buf.length; i++) {
            buf[i] = TEMP_PASSWORD_CHARS[SECURE_RANDOM.nextInt(TEMP_PASSWORD_CHARS.length)];
        }
        return new String(buf);
    }

    /** Lễ tân cập nhật nhanh CCCD, BHYT, địa chỉ, dị ứng tại quầy mà không đổi chủ sở hữu; nếu đã có TK thì đồng bộ họ tên + SĐT đăng nhập. */
    public PatientLite updateAtReception(Long id, ReceptionPatientRequest req) {
        Patient p = patients.findById(id)
                .filter(x -> x.getMergedInto() == null)
                .orElseThrow(() -> ApiException.notFound("PATIENT_NOT_FOUND", "Hồ sơ bệnh nhân không tồn tại"));
        String nationalId = blankToNull(req.nationalId());
        if (nationalId != null && patients.existsByNationalIdAndIdNot(nationalId, id)) {
            throw new ApiException(HttpStatus.CONFLICT, "NATIONAL_ID_EXISTS", "CCCD đã thuộc hồ sơ khác");
        }
        validateBhyt(req.bhytNumber(), req.bhytRate());
        if (p.getOwnerUserId() != null) {
            auth.updateContact(p.getOwnerUserId(), req.fullName(), req.phone());
        }
        applyReception(p, req);
        return PatientLite.of(save(p));
    }

    /** Lễ tân tạo hồ sơ mới độc lập (khách vãng lai chọn "tạo hồ sơ mới"): tuyệt đối không tự ghi đè hồ sơ cũ cùng SĐT (AC-09). */
    public PatientLite createAtReceptionFull(ReceptionPatientRequest req) {
        String nationalId = blankToNull(req.nationalId());
        if (nationalId != null && patients.existsByNationalId(nationalId)) {
            throw new ApiException(HttpStatus.CONFLICT, "NATIONAL_ID_EXISTS", "CCCD đã thuộc hồ sơ khác");
        }
        Patient p = new Patient();
        p.setSource(Patient.Source.RECEPTION);
        p.setPatientCode("TMP" + UUID.randomUUID().toString().substring(0, 16));
        applyReception(p, req);
        save(p);
        p.setPatientCode("BN%06d".formatted(p.getId()));
        return PatientLite.of(save(p));
    }

    private static void applyReception(Patient p, ReceptionPatientRequest r) {
        validateBhyt(r.bhytNumber(), r.bhytRate());
        p.setFullName(r.fullName().trim());
        p.setDateOfBirth(r.dateOfBirth());
        p.setGender(blankToNull(r.gender()));
        p.setNationalId(blankToNull(r.nationalId()));
        p.setPhone(r.phone().trim());
        p.setAddress(blankToNull(r.address()));
        String bhyt = blankToNull(r.bhytNumber());
        p.setBhytNumber(bhyt == null ? null : bhyt.toUpperCase(Locale.ROOT));
        p.setBhytValidTo(r.bhytValidTo());
        p.setBhytRate(r.bhytRate());
        p.setAllergyNote(blankToNull(r.allergyNote()));
    }

    private static void validateBhyt(String bhytNumber, Short bhytRate) {
        if (bhytRate != null && !BHYT_RATES.contains(bhytRate)) {
            throw ApiException.badRequest("BHYT_RATE_INVALID", "Mức hưởng BHYT chỉ nhận 80, 95 hoặc 100");
        }
        String bhyt = blankToNull(bhytNumber);
        if (bhyt != null && !bhyt.matches("^([A-Za-z0-9]{10}|[A-Za-z0-9]{15})$")) {
            throw ApiException.badRequest("BHYT_NUMBER_INVALID", "Số thẻ BHYT gồm 10 hoặc 15 ký tự chữ-số");
        }
    }

    private static void apply(Patient p, PatientRequest r) {
        if (r.bhytRate() != null && !BHYT_RATES.contains(r.bhytRate())) {
            throw ApiException.badRequest("BHYT_RATE_INVALID", "Mức hưởng BHYT: 80, 95 hoặc 100");
        }
        p.setFullName(r.fullName().trim());
        p.setDateOfBirth(r.dateOfBirth());
        p.setGender(blankToNull(r.gender()));
        p.setNationalId(blankToNull(r.nationalId()));
        p.setPhone(r.phone().trim());
        p.setAddress(blankToNull(r.address()));
        p.setBhytNumber(blankToNull(r.bhytNumber()));
        p.setBhytValidTo(r.bhytValidTo());
        p.setBhytRate(r.bhytRate());
        p.setAllergyNote(blankToNull(r.allergyNote()));
        p.setAvatarUrl(blankToNull(r.avatarUrl()));
    }

    /** Index unique (CCCD, một hồ sơ / tài khoản) chặn ở DB, đổi thành lỗi nghiệp vụ. */
    private Patient save(Patient p) {
        try {
            return patients.saveAndFlush(p);
        } catch (DataIntegrityViolationException e) {
            String msg = String.valueOf(e.getMostSpecificCause().getMessage());
            if (msg.contains("national_id")) {
                throw new ApiException(HttpStatus.CONFLICT, "NATIONAL_ID_EXISTS", "CCCD đã thuộc hồ sơ khác");
            }
            if (msg.contains("uq_patient_owner")) {
                throw new ApiException(HttpStatus.CONFLICT, "PROFILE_EXISTS", "Tài khoản đã có hồ sơ bệnh nhân");
            }
            throw e;
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
