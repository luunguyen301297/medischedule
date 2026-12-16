package vn.medischedule.auth.service;

import java.util.Optional;

/**
 * Phân giải định danh chuyên môn của bác sĩ (vd. Mã bác sĩ BS0018, số chứng chỉ hành nghề) sang users.id
 * mà không tạo vòng phụ thuộc auth -> clinic.
 */
public interface DoctorLoginResolver {

    /** Tìm users.id từ định danh đăng nhập/kích hoạt chuyên môn của bác sĩ. */
    Optional<Long> resolveDoctorUserId(String loginToken);

    /** Mã bác sĩ hiển thị chuẩn (vd. BS0018) theo users.id, nếu đã có hồ sơ staff. */
    default Optional<String> formatDoctorCode(Long userId) {
        return Optional.empty();
    }

    /**
     * Đảm bảo tài khoản DOCTOR có hồ sơ staff (trả về Mã bác sĩ BSxxxx); nếu chưa có thì tự khởi tạo hồ sơ mặc định
     * với chuyên khoa đang hoạt động đầu tiên để bác sĩ kích hoạt xong dùng được ngay phân hệ /doctor/*.
     */
    default Optional<String> ensureDoctorProfileAndCode(Long userId, String fullName, String phone) {
        return formatDoctorCode(userId);
    }
}
