# TECH REVIEW REPORT: Bỏ hồ sơ người thân

- **Verdict:** APPROVED
- **Reviewer:** Tech Lead
- **Revision Round:** 1

## 1. Đánh giá chi tiết

- **Khớp BA spec ↔ design:** Đạt — §5 design truy đủ AC-01..19; GĐ-02 (giữ source/SĐT), GĐ-03 (không xem bệnh án đặt
  hộ), GĐ-05 (nhãn Bản thân/Đặt hộ) được theo đúng. Không có phần design ngoài scope.
- **Kiến trúc & Pattern:** Đạt — đọc chéo bảng `patient` vẫn chỉ trong read-model native query (ngoại lệ đã có); ghi hồ
  sơ đi qua `PatientService`.
- **Dữ liệu & API Contract:** Đạt — migration một version, thứ tự backfill `booked_by_user_id` trước khi bỏ owner là đúng;
  `countPendingOn` đã đếm theo `booker_phone` nên AC-10 không cần đổi query. Đổi contract nhỏ, không cần phase contract.
- **Bảo mật & Phân quyền:** Đạt — phạm vi bệnh nhân vẫn `owner OR booked_by`; `isOwnedBy(null, …)` trả false.

## 2. Danh sách hành động (Action Items)

1. **Đặt version migration:** đã `git fetch`, cao nhất trên `origin/main` là V25 → dùng `V26`. Kiểm lại ngay trước commit.
2. **CHECK constraint lịch không hồ sơ:** đặt tên rõ (`ck_appointment_patient_or_name`, `ck_appointment_patient_after_booked`)
   để lỗi dễ đọc; `saveFlushCatchingSlotTaken` không được nuốt nhầm vi phạm CHECK thành SLOT_TAKEN.
3. **Không bỏ sót `getPatientId()` null:** `checkIn` dòng `patients.updateAtReception(a.getPatientId(), …)` phải nằm
   trong nhánh có hồ sơ; rà `toMine` / `row` / `QueueRow` mapping chấp nhận null. Web reception: mọi chỗ dùng
   `appointment.patientId` (CheckInDialog `getPatient`, `PatientQuickModal`, nút xem hồ sơ trong `TodayCheckInTab`) phải
   tắt khi null.
4. **`findOrCreateAtReception`:** so khớp chỉ hồ sơ chưa gộp (`merged_into_id IS NULL`), cùng SĐT; hồ sơ có tài khoản vẫn được chọn (người khám có thể đã có tài khoản) — dùng đúng hàm chuẩn hoá tên của `findOrCreateGuest`, không viết hàm thứ hai.
5. **Lỗi unique owner:** map theo tên constraint `uq_patient_owner` trong `PatientService` (cùng chỗ map CCCD hiện có),
   mã `PROFILE_EXISTS`.
6. **Test migration** chạy trên DB `qa_*` bằng lệnh test tích hợp chuẩn; không chạy backend vào DB dev trước khi user
   đồng ý vì V26 bỏ cột (không đảo ngược được).
