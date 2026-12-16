package vn.medischedule.clinic.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.medischedule.auth.service.DoctorLoginResolver;
import vn.medischedule.clinic.domain.Specialty;
import vn.medischedule.clinic.domain.Staff;
import vn.medischedule.clinic.repository.SpecialtyRepository;
import vn.medischedule.clinic.repository.StaffRepository;

import java.util.Comparator;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hỗ trợ bác sĩ đăng nhập hoặc kích hoạt bằng Mã bác sĩ (BS18 / BS0018 / BS-0018) hoặc Số chứng chỉ hành nghề (GĐ-01).
 */
@Component
@RequiredArgsConstructor
@Transactional
public class ClinicDoctorLoginResolver implements DoctorLoginResolver {

    private static final Pattern DOCTOR_CODE = Pattern.compile("^BS[-_]?0*(\\d+)$", Pattern.CASE_INSENSITIVE);

    private final StaffRepository staff;
    private final SpecialtyRepository specialties;

    @Override
    @Transactional(readOnly = true)
    public Optional<Long> resolveDoctorUserId(String loginToken) {
        if (loginToken == null || loginToken.isBlank()) {
            return Optional.empty();
        }
        String trimmed = loginToken.trim();
        Matcher m = DOCTOR_CODE.matcher(trimmed);
        if (m.matches()) {
            try {
                Long staffId = Long.valueOf(m.group(1));
                Optional<Long> byId = staff.findById(staffId).map(Staff::getUserId);
                if (byId.isPresent()) {
                    return byId;
                }
            } catch (NumberFormatException ignored) {
                // quá phạm vi Long -> thử tiếp licenseNo
            }
        }
        return staff.findByLicenseNoIgnoreCase(trimmed.toUpperCase(Locale.ROOT)).map(Staff::getUserId);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> formatDoctorCode(Long userId) {
        if (userId == null) {
            return Optional.empty();
        }
        return staff.findByUserId(userId).map(s -> "BS%04d".formatted(s.getId()));
    }

    @Override
    public Optional<String> ensureDoctorProfileAndCode(Long userId, String fullName, String phone) {
        if (userId == null) {
            return Optional.empty();
        }
        Staff st = staff.findByUserId(userId).orElseGet(() -> {
            Staff created = new Staff();
            created.setUserId(userId);
            created.setFullName(fullName == null ? "" : fullName.trim());
            created.setPhone(phone == null || phone.isBlank() ? null : phone.trim());
            Specialty firstActive = specialties.findByActiveTrue().stream()
                    .min(Comparator.comparing(Specialty::getId))
                    .orElse(null);
            created.setSpecialty(firstActive);
            created.setActive(true);
            return staff.saveAndFlush(created);
        });
        if (!st.isActive()) {
            st.setActive(true);
            staff.flush();
        }
        return Optional.of("BS%04d".formatted(st.getId()));
    }
}
