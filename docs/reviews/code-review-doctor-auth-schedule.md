# CODE REVIEW REPORT: Khu Bác sĩ — Lô 2 (`doctor-auth-schedule`)

- **Verdict:** `LGTM`
- **Reviewer:** Independent Senior Code Reviewer
- **Rounds:** 2 (Round 1: `REQUEST CHANGES` → Round 2: `LGTM`, 0 Critical / 0 Major)

## Tổng kết kiểm tra

1. **Major 1 (`AppointmentService.context` & `DoctorQueueService.transferDoctor`):** Đã bổ sung `WorkScheduleService.isDoctorUnavailable(...)` và chặn đặt lịch mới / check-in / vãng lai / chuyển phòng vào bác sĩ đang có `ShiftRequest(UNAVAILABLE)` ở trạng thái `PENDING` hoặc `HANDLED` (`409 DOCTOR_UNAVAILABLE_ON_SHIFT`).
2. **Major 2 (`ClinicDoctorLoginResolver.ensureDoctorProfileAndCode` & `SupportChatIntegrationTest`):** Đã tự khởi tạo hồ sơ `Staff` mặc định khi Admin tạo tài khoản `DOCTOR` mới nên hộp thoại `POST /api/admin/users` trả ngay `doctorCode` (`BSxxxx`) và bác sĩ kích hoạt xong vào `/doctor/queue` không bị `403 DOCTOR_PROFILE_REQUIRED`. Đã cập nhật cleanup `staff` trong `SupportChatIntegrationTest`.
3. **Major 3 (`DoctorAuthService.startActivation` & `enableSelfTwoFactor`):** Đã bổ sung `checkNotLocked` + `recordFailure` chống brute-force 5 lần/5 phút.
4. **Major 4 (`DoctorScheduleService.mySchedule` & `enrichRequests`):** Đã khử toàn bộ N+1 SQL bằng `findByDoctorIdAndWorkDateBetween`, `findTop100ByOrderByCreatedAtDesc`, `firstActiveRoomNamesBySpecialty()` và đếm batch `activeCounts(docId, min, max)`.
5. **Major 5 & Minor (`http.ts`, `DoctorUnavailableTab.tsx`, `DoctorScheduleController.java`, `SchedulePage.tsx`):** Đã thêm `/activate-doctor` vào `onAuthPage` trong `http.ts` để không bị redirect 401 khi nhập sai mã kích hoạt; mở nút Hủy lịch cho `CHECKED_IN` trong `DoctorUnavailableTab.tsx`; thu hẹp `@PreAuthorize("hasRole('DOCTOR')")` cho các API ghi của bác sĩ.
6. **Xác minh sau sửa:** 89/89 unit tests Backend (`mvnw test`) và `npm run typecheck` trên Web đều xanh (exit 0).
