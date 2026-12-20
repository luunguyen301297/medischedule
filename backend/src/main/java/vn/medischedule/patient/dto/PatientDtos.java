package vn.medischedule.patient.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import vn.medischedule.patient.domain.Patient;

import java.time.LocalDate;
import java.time.OffsetDateTime;

/** Request/response của module patient. */
public final class PatientDtos {

    private PatientDtos() {}

    /** Ảnh hồ sơ: rỗng, https://… hoặc ảnh đã tải lên (/api/public/files/…); chặn javascript:, data:. */
    public static final String AVATAR_URL = "^((https?://|/api/public/files/)\\S+)?$";

    public record PatientProfile(Long id, String patientCode, String fullName, LocalDate dateOfBirth,
                                 String gender, String nationalId, String phone, String address, String bhytNumber,
                                 LocalDate bhytValidTo, Short bhytRate, String allergyNote, String source,
                                 OffsetDateTime createdAt, String avatarUrl) {
        public static PatientProfile of(Patient p) {
            return new PatientProfile(p.getId(), p.getPatientCode(), p.getFullName(),
                    p.getDateOfBirth(), p.getGender(), p.getNationalId(), p.getPhone(), p.getAddress(),
                    p.getBhytNumber(), p.getBhytValidTo(), p.getBhytRate(), p.getAllergyNote(),
                    p.getSource() == null ? null : p.getSource().name(), p.getCreatedAt(), p.getAvatarUrl());
        }
    }

    /** Admin tạo/sửa hồ sơ đi khám. ownerUserId chỉ dùng khi tạo. bhytRate: 80, 95, 100 hoặc null. */
    public record PatientRequest(
            Long ownerUserId,
            @NotBlank(message = "Nhập họ tên") @Size(max = 120, message = "Họ tên tối đa 120 ký tự") String fullName,
            LocalDate dateOfBirth,
            @Size(max = 6) String gender,
            @Pattern(regexp = "^(\\d{12})?$", message = "CCCD gồm 12 số") String nationalId,
            @NotBlank(message = "Nhập số điện thoại")
            @Pattern(regexp = "^0\\d{9}$", message = "Số điện thoại gồm 10 số, bắt đầu bằng 0") String phone,
            @Size(max = 255, message = "Địa chỉ tối đa 255 ký tự") String address,
            @Size(max = 15, message = "Số thẻ BHYT tối đa 15 ký tự") String bhytNumber,
            LocalDate bhytValidTo,
            Short bhytRate,
            String allergyNote,
            @Size(max = 500, message = "Đường dẫn ảnh tối đa 500 ký tự")
            @Pattern(regexp = AVATAR_URL, message = "Ảnh phải là đường dẫn http(s):// hoặc ảnh đã tải lên") String avatarUrl) {}

    /** Hồ sơ cho ô chọn và cập nhật nhanh tại quầy lễ tân. */
    public record PatientLite(Long id, String patientCode, String fullName, LocalDate dateOfBirth, String gender,
                              String phone, String nationalId, String address, String bhytNumber,
                              LocalDate bhytValidTo, Short bhytRate, String allergyNote,
                              Long ownerUserId, String accountEmail, boolean phoneUsedByOtherAccount) {

        public PatientLite(Long id, String patientCode, String fullName, LocalDate dateOfBirth, String gender,
                           String phone) {
            this(id, patientCode, fullName, dateOfBirth, gender, phone, null, null, null, null, null, null, null, null, false);
        }

        public PatientLite(Long id, String patientCode, String fullName, LocalDate dateOfBirth, String gender,
                           String phone, String nationalId, String address, String bhytNumber,
                           LocalDate bhytValidTo, Short bhytRate, String allergyNote) {
            this(id, patientCode, fullName, dateOfBirth, gender, phone, nationalId, address, bhytNumber,
                    bhytValidTo, bhytRate, allergyNote, null, null, false);
        }

        public PatientLite(Long id, String patientCode, String fullName, LocalDate dateOfBirth, String gender,
                           String phone, String nationalId, String address, String bhytNumber,
                           LocalDate bhytValidTo, Short bhytRate, String allergyNote,
                           Long ownerUserId, String accountEmail) {
            this(id, patientCode, fullName, dateOfBirth, gender, phone, nationalId, address, bhytNumber,
                    bhytValidTo, bhytRate, allergyNote, ownerUserId, accountEmail, false);
        }

        public static PatientLite of(Patient p) {
            return of(p, null, false);
        }

        public static PatientLite of(Patient p, String accountEmail) {
            return of(p, accountEmail, false);
        }

        public static PatientLite of(Patient p, String accountEmail, boolean phoneUsedByOtherAccount) {
            return new PatientLite(p.getId(), p.getPatientCode(), p.getFullName(), p.getDateOfBirth(), p.getGender(),
                    p.getPhone(), p.getNationalId(), p.getAddress(), p.getBhytNumber(), p.getBhytValidTo(),
                    p.getBhytRate(), p.getAllergyNote(), p.getOwnerUserId(), accountEmail, phoneUsedByOtherAccount);
        }
    }

    /** Kết quả sau khi lễ tân cấp tài khoản bệnh nhân bằng SĐT (mật khẩu tạm chỉ trả về một lần). */
    public record PatientAccountCreated(Long patientId, String patientCode, Long userId, String fullName,
                                        String phone, String temporaryPassword) {}

    /** Thông tin hành chính, BHYT và dị ứng lễ tân nhập/cập nhật nhanh tại quầy (không đổi chủ tài khoản). */
    public record ReceptionPatientRequest(
            @NotBlank(message = "Nhập họ và tên") @Size(max = 120, message = "Họ tên tối đa 120 ký tự") String fullName,
            LocalDate dateOfBirth,
            @Pattern(regexp = "^(Nam|Nữ|Khác)?$", message = "Giới tính: Nam, Nữ hoặc Khác") String gender,
            @Pattern(regexp = "^(\\d{12})?$", message = "CCCD gồm 12 chữ số") String nationalId,
            @NotBlank(message = "Nhập số điện thoại")
            @Pattern(regexp = "^0\\d{9}$", message = "Số điện thoại gồm 10 số, bắt đầu bằng 0") String phone,
            @Size(max = 255, message = "Địa chỉ tối đa 255 ký tự") String address,
            @Pattern(regexp = "^([A-Za-z0-9]{10}|[A-Za-z0-9]{15})?$", message = "Số thẻ BHYT gồm 10 hoặc 15 ký tự chữ-số") String bhytNumber,
            LocalDate bhytValidTo,
            Short bhytRate,
            @Size(max = 1000, message = "Ghi chú dị ứng tối đa 1000 ký tự") String allergyNote) {}

    /**
     * Bệnh nhân tự cập nhật hồ sơ của chính tài khoản (tab Hồ sơ bệnh án). Không có id hồ sơ, mã BN, mức hưởng BHYT:
     * mức hưởng do quầy xác nhận. Họ tên và SĐT đồng bộ sang tài khoản (SĐT dùng đăng nhập).
     */
    public record SelfPatientRequest(
            @NotBlank(message = "Vui lòng nhập họ tên") @Size(max = 120, message = "Họ tên tối đa 120 ký tự") String fullName,
            @PastOrPresent(message = "Ngày sinh không được ở tương lai") LocalDate dateOfBirth,
            @Pattern(regexp = "^(Nam|Nữ|Khác)?$", message = "Giới tính: Nam, Nữ hoặc Khác") String gender,
            @Pattern(regexp = "^(\\d{12})?$", message = "CCCD gồm 12 chữ số") String nationalId,
            @NotBlank(message = "Nhập số điện thoại")
            @Pattern(regexp = "^0\\d{9}$", message = "Số điện thoại gồm 10 số, bắt đầu bằng 0") String phone,
            @Size(max = 255, message = "Địa chỉ tối đa 255 ký tự") String address,
            @Pattern(regexp = "^([A-Za-z0-9]{10}|[A-Za-z0-9]{15})?$", message = "Số thẻ BHYT gồm 10 hoặc 15 ký tự chữ-số") String bhytNumber,
            LocalDate bhytValidTo,
            @Size(max = 1000, message = "Ghi chú dị ứng tối đa 1000 ký tự") String allergyNote) {}
}
