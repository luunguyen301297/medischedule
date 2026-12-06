package vn.medischedule.billing.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import vn.medischedule.billing.domain.MedicalService;

import java.math.BigDecimal;

/** DTO bảng giá dịch vụ (price-list). */
public final class BillingDtos {

    private BillingDtos() {}

    /** Thêm / sửa dịch vụ. specialtyId null = dùng chung; giá là số nguyên VND (GĐ-05). */
    public record ServiceRequest(
            @NotBlank(message = "Nhập tên dịch vụ")
            @Size(max = 200, message = "Tên dịch vụ tối đa 200 ký tự") String name,
            @NotNull(message = "Chọn loại dịch vụ") MedicalService.Type type,
            Long specialtyId,
            @NotNull(message = "Nhập giá")
            @PositiveOrZero(message = "Giá không được âm")
            @Digits(integer = 12, fraction = 0, message = "Giá là số nguyên VND")
            @DecimalMax(value = "999999999999", message = "Giá tối đa 999.999.999.999 đ") BigDecimal price) {}

    /** Một dòng bảng giá; specialtyName null = dùng chung. */
    public record ServiceResponse(Long id, String name, MedicalService.Type type, Long specialtyId,
                                  String specialtyName, BigDecimal price, boolean active) {}

    /** Một dòng tab Theo chuyên khoa; giá null = Chưa khai báo (không có mục đang áp dụng). */
    public record SpecialtyFeeRow(Long specialtyId, String specialtyName, boolean specialtyActive,
                                  BigDecimal consultFee, BigDecimal designationFee) {}

    /** Sửa hai giá của một khoa cùng lúc; null = để trống (không thu, ngừng mục đang áp dụng). */
    public record SpecialtyFeeRequest(
            @PositiveOrZero(message = "Giá không được âm")
            @Digits(integer = 12, fraction = 0, message = "Giá là số nguyên VND")
            @DecimalMax(value = "999999999999", message = "Giá tối đa 999.999.999.999 đ") BigDecimal consultFee,
            @PositiveOrZero(message = "Giá không được âm")
            @Digits(integer = 12, fraction = 0, message = "Giá là số nguyên VND")
            @DecimalMax(value = "999999999999", message = "Giá tối đa 999.999.999.999 đ") BigDecimal designationFee) {}

    /** Phí chỉ định bác sĩ đang áp dụng của một khoa (public). */
    public record DesignationFee(Long specialtyId, BigDecimal fee) {}
}
