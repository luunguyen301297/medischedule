# CHANGE SPEC (Flow C): Lễ tân đổi lịch hẹn hộ khách (`reception-reschedule`)

- **Trạng thái:** Đã phê duyệt (User xác nhận nghiệp vụ & TL Review inline)
- **Domain:** `booking`

## 1. Mục tiêu & Delta thay đổi
Cho phép nhân viên (`ADMIN`, `RECEPTIONIST`) đổi lịch hẹn hộ khách trực tiếp trên màn **Lịch hẹn** (`/admin/bookings`) và Tab **Tiếp đón hôm nay** (`/admin/reception`) cho các lịch đang ở trạng thái `BOOKED`, giữ nguyên mã lịch `bookingCode`, hồ sơ bệnh nhân, kênh đặt và triệu chứng.

## 2. Quy tắc nghiệp vụ (AC)
- **AC-01 (Quyền):** Chỉ `ADMIN` và `RECEPTIONIST` gọi được `POST /api/reception/appointments/{id}/reschedule`; `DOCTOR`, `PHARMACIST`, `PATIENT` bị 403; chưa đăng nhập bị 401.
- **AC-02 (Trạng thái):** Chỉ đổi được lịch `BOOKED`; trạng thái khác (`CHECKED_IN`, `IN_PROGRESS`, `DONE`, `CANCELLED`, `NO_SHOW`) → 409 `NOT_RESCHEDULABLE`.
- **AC-03 (Không chặn hạn 2h & trần 2 lần):** Lễ tân đổi hộ không bị giới hạn `booking.cancel_before_hours` và không bị chặn bởi trần 2 lần đổi của khách. Nếu `reschedule_count < 2` thì tăng `+1`; nếu đã đạt `2` thì giữ nguyên `2` (đảm bảo ràng buộc DB `CHECK (reschedule_count BETWEEN 0 AND 2)`).
- **AC-04 (Chọn bác sĩ / bỏ bác sĩ):**
  - Chọn bác sĩ trực buổi mới → bắt buộc chọn `startTime` hợp lệ (slot còn trống, không quá giờ nếu là hôm nay); chốt `designated = true` và `designationFee = prices.designationFee(doctor.specialtyId)`.
  - Không chọn bác sĩ → chuyển về lịch chưa xếp (`shiftId = null`, `doctorId = null`, `startAt = null`, `designated = false`, `designationFee = 0`), giữ `specialtyId` mới nếu có.
- **AC-05 (Trùng lịch hiện tại):** Từ chối 400 `SAME_SCHEDULE` nếu ngày, buổi, bác sĩ và giờ (hoặc chuyên khoa khi không có bác sĩ) giống hệt lịch hiện tại. Cho phép đổi sang **giờ khác** cùng ngày/buổi/bác sĩ.
- **AC-06 (Giới hạn chờ theo ngày):** Kiểm `booking.max_pending_per_phone` ở ngày mới **không tính chính lịch đang đổi** (`excludeId = id`).
- **AC-07 (Giao diện):** Nút **Đổi lịch** hiển thị trên dòng `BOOKED` ở `/admin/bookings` và Tab *Tiếp đón hôm nay*; mở hộp thoại chọn ngày (7 ngày tới), buổi, chuyên khoa, bác sĩ (hiện phụ phí chỉ định), lưới giờ trống; lưu thành công cập nhật bảng ngay.

## 3. TL Review (inline — APPROVED)
- Thứ tự khóa giữ đồng nhất với `rescheduleByPatient`: `lockById(id)` → `assignSchedule` (`lockOrCreateClinicShift`) → `lockPhone(bookerPhone)`.
- Không đổi schema DB (tái sử dụng cột `reschedule_count` đã có); không gọi chéo repository; DTO record + `@Valid`.
- Lưu ý: nếu đổi lịch cùng bác sĩ cùng ngày sang giờ khác, giờ cũ tự động giải phóng ngay khi `saveAndFlush`.
