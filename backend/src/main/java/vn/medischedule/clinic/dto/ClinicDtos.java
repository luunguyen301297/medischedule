package vn.medischedule.clinic.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import vn.medischedule.clinic.domain.Room;
import vn.medischedule.clinic.domain.StaffDocumentType;

import java.time.OffsetDateTime;
import java.util.List;

/** Request/response của module clinic. */
public final class ClinicDtos {

    private ClinicDtos() {}

    public record SpecialtyRequest(
            @NotBlank(message = "Nhập tên chuyên khoa")
            @Size(max = 100, message = "Tên chuyên khoa tối đa 100 ký tự") String name,
            /** users.id của các bác sĩ thuộc khoa; null coi như rỗng. */
            List<Long> doctorUserIds,
            /** Thời gian khám mỗi lượt (phút), bội của 5; null: tạo = 15, sửa = giữ nguyên. */
            @Min(value = 5, message = "Thời gian khám từ 5 đến 120 phút")
            @Max(value = 120, message = "Thời gian khám từ 5 đến 120 phút") Integer slotMinutes) {

        public SpecialtyRequest(String name, List<Long> doctorUserIds) {
            this(name, doctorUserIds, null);
        }
    }

    /** singleRoomName / singleDoctorName chỉ có khi đúng 1 phòng / 1 bác sĩ; chỉ tính bác sĩ đang hoạt động. */
    public record SpecialtyResponse(Long id, String name, boolean active, long roomCount, String singleRoomName,
                                    List<Long> doctorUserIds, String singleDoctorName, int slotMinutes) {}

    /** Thông tin bác sĩ để đặt lịch: hồ sơ staff, khoa, thời gian khám và phòng đang hoạt động đầu tiên của khoa. */
    public record BookingDoctorInfo(Long staffId, Long userId, String fullName, Long specialtyId, String specialtyName,
                                    int slotMinutes, Long roomId, String roomName) {}

    /** Hồ sơ bác sĩ đang hoạt động cho phân hệ bác sĩ. */
    public record DoctorStaffInfo(Long staffId, Long userId, String fullName, Long specialtyId, String specialtyName,
                                  String degree, String licenseNo) {}

    /** Bác sĩ đang hoạt động cho ô chọn; specialtyId null = chưa có khoa. */
    public record DoctorOption(Long userId, String fullName, Long specialtyId, String specialtyName) {}

    public record RoomRequest(
            @NotBlank(message = "Nhập tên phòng")
            @Size(max = 50, message = "Tên phòng tối đa 50 ký tự") String name,
            @NotNull(message = "Chọn chuyên khoa") Long specialtyId) {}

    /** Chỉ dùng cho phòng thuộc chuyên khoa; phòng dùng chung không đi qua API này. */
    public record RoomResponse(Long id, String name, Long specialtyId, boolean active) {
        public static RoomResponse of(Room r) {
            return new RoomResponse(r.getId(), r.getName(), r.getSpecialty().getId(), r.isActive());
        }
    }

    /** Hồ sơ nhân viên cho admin xem; cột chuyên môn chỉ có với bác sĩ. */
    public record StaffProfile(Long userId, String fullName, String phone, String specialtyName, Long specialtyId, String degree,
                               String licenseNo, boolean acceptsDesignation, boolean active, String avatarUrl) {}

    /** Cột chuyên môn (specialtyId, degree, licenseNo, acceptsDesignation) chỉ lưu với bác sĩ. */
    public record StaffProfileRequest(
            Long specialtyId,
            @Size(max = 50, message = "Học hàm/học vị tối đa 50 ký tự") String degree,
            @Size(max = 30, message = "Số chứng chỉ tối đa 30 ký tự") String licenseNo,
            boolean acceptsDesignation,
            boolean active,
            @Size(max = 500, message = "Đường dẫn ảnh tối đa 500 ký tự")
            @Pattern(regexp = AVATAR_URL, message = "Ảnh phải là đường dẫn http(s):// hoặc ảnh đã tải lên") String avatarUrl) {}

    /** Ảnh hồ sơ: rỗng, https://… hoặc ảnh đã tải lên (/api/public/files/…); chặn javascript:, data:. */
    public static final String AVATAR_URL = "^((https?://|/api/public/files/)\\S+)?$";

    /** Bác sĩ đang hoạt động cho trang chủ (public); specialtyName null = chưa có khoa. */
    public record PublicDoctor(Long userId, String fullName, String degree, String specialtyName, String avatarUrl,
                               String licenseNo, boolean acceptsDesignation) {}

    /** Dữ liệu public cho form đặt lịch. */
    public record SpecialtyOption(Long id, String name) {}

    /** Giấy tờ chuyên môn của nhân viên (không có khoá MinIO). */
    public record StaffDocumentResponse(Long id, StaffDocumentType type, String name, String contentType,
                                        long sizeBytes, OffsetDateTime uploadedAt) {}

    /** Trường chữ của form thêm giấy tờ (multipart, cùng với part file). */
    public record StaffDocumentRequest(
            @NotBlank(message = "Chọn loại giấy tờ")
            @Pattern(regexp = "LICENSE|DEGREE|OTHER", message = "Chọn loại giấy tờ") String type,
            @NotBlank(message = "Nhập tên giấy tờ")
            @Size(max = 150, message = "Tên giấy tờ tối đa 150 ký tự") String name) {}
}
