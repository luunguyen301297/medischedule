# TECH REVIEW REPORT: Cài đặt > Bảng giá

- **Verdict:** APPROVED
- **Reviewer:** Tech Lead
- **Revision Round:** 1 (Flow C, Solo — không có tech design riêng; plan dưới đây là phần được duyệt)

## 1. Đánh giá chi tiết

- **Khớp BA spec ↔ design:** Đạt — AC-01..10 → API + trang quản trị; AC-11..16 → booking gán phí; AC-17..19 → endpoint
  phí công khai + form; AC-18 đã có sẵn.
- **Kiến trúc & Pattern:** Đạt — module `billing` theo mẫu `clinic` (AdminSpecialtyController / SpecialtyPage).
  booking gọi service của billing, không gọi repository chéo.
- **Dữ liệu & API Contract:** Đạt — bảng `service` đã có; chỉ thêm 1 partial unique index + seed. Contract nhỏ, không cần
  phase `contract`.
- **Bảo mật & Phân quyền:** Đạt — `/api/admin/**` chặn ở SecurityConfig + `@PreAuthorize("hasRole('ADMIN')")`; endpoint
  công khai chỉ trả `{specialtyId, fee}` của phí chỉ định đang áp dụng.

## 2. Plan được duyệt

**DB — `V28__service_price_list.sql`** (V26 trên `origin/main`, V27 đã giữ cho staff-credentials):
- `CREATE UNIQUE INDEX uq_service_designation_fee_specialty ON service (specialty_id) WHERE type = 'DESIGNATION_FEE' AND active;`
- Seed idempotent (memory: mock data vào Flyway): phí khám mỗi khoa đang hoạt động, phí chỉ định cho vài khoa
  (`WHERE NOT EXISTS`).

**Backend `billing`:**
- `MedicalServiceRepository`, `PriceListService`, `AdminPriceListController` (`/api/admin/services`: GET list có lọc
  `type`, `specialtyId`, `q`; POST; PUT `/{id}`; PATCH `/{id}/active?value=`), `PublicPriceController`
  (`GET /api/public/designation-fees` → `[{specialtyId, fee}]`), `BillingDtos` (record).
- `PriceListService.designationFee(Long specialtyId)` → `BigDecimal` (0 nếu không có/ngừng/specialtyId null).
- Tên chuyên khoa và kiểm khoa đang hoạt động lấy qua `ClinicCatalogService` (không đọc `SpecialtyRepository`).

**Backend `booking` (`AppointmentService`):**
- `assignSchedule` nhánh có bác sĩ: `designationFee = prices.designationFee(c.doctor.specialtyId())`; nhánh không bác sĩ:
  0 (thay dòng `setDesignationFee(ZERO)` hiện tại). Đây là đường của createByGuest / createByPatient / createByStaff /
  rescheduleByPatient.
- `reassignDoctor`: đặt `designationFee = 0` (AC-13). `createFromDoctorRequest`, `checkIn`, `walkIn`: giữ 0 (GĐ-06).

**Web:**
- `features/admin/pricing/` (PriceListPage + api.ts) gắn `/admin/prices` trong `AdminRoutes.tsx`, menu "Bảng giá" trong
  nhóm Cài đặt ở `AdminLayout.tsx`.
- `features/landing`: `designationFeeApi` + hook `useDesignationFee(specialtyId)` export qua `index.ts`; dùng trong
  BookingWidget, `patient/RescheduleDialog`, `admin/booking/BookingCreateDialog`.

## 3. Danh sách hành động (Action Items)

1. **Race AC-07:** hai Admin cùng thêm phí chỉ định cho một khoa → index unique là chốt cuối; service bắt
   `DataIntegrityViolationException` (saveAndFlush) đổi thành `ApiException` 409 `DESIGNATION_FEE_EXISTS`, không để lộ 500.
2. **Thứ tự kiểm khi mở lại (AC-09):** kiểm trùng tên (AC-08) và phí chỉ định (AC-07) trước khi set `active = true`.
3. **Trùng tên AC-08:** so `lower(trim(name))` cùng `type` và cùng `specialty_id` (null = dùng chung — so `IS NOT
   DISTINCT FROM`), bỏ qua chính bản ghi khi sửa.
4. **Không đổi loại/khoa của phí chỉ định thành trùng:** PUT cho phép đổi `type`/`specialtyId`, nên cũng chạy kiểm AC-06/07.
5. **Phí chốt theo khoa của bác sĩ**, không theo `specialtyId` khách chọn trong form (bác sĩ có thể khác khoa lọc).
6. Unit test `PriceListServiceTest` (AC-05..09) và cập nhật test booking hiện có cho phí (AC-11..16).
