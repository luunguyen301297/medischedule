# Tech Design: Bảng giá — gộp phí khám và phí chỉ định theo chuyên khoa

- **BA spec:** `docs/tasks/modify-price-list-specialty-fee-ba-spec.md` (Approved)
- **Flow:** C — Modify. Đổi API (thêm endpoint) + thêm ràng buộc DB → `tl-review` riêng.
- **Nhánh:** cắt từ `origin/main` (local `main` đang chậm, `origin/main` đã có V29) → migration mới là **V30**.

## 1. Dữ liệu

Giữ bảng `service`, không thêm cột. Migration `V30__service_consult_one_per_specialty.sql`:

```sql
-- AC-17: khoa có nhiều phí khám đang áp dụng → giữ mục mới nhất (id lớn nhất), ngừng các mục còn lại
UPDATE service s SET active = false
WHERE s.type = 'CONSULT' AND s.active AND s.specialty_id IS NOT NULL
  AND EXISTS (SELECT 1 FROM service t WHERE t.type = 'CONSULT' AND t.active
              AND t.specialty_id = s.specialty_id AND t.id > s.id);

-- AC-16: mỗi khoa tối đa một phí khám đang áp dụng (NULL = dùng chung, không bị ràng buộc)
CREATE UNIQUE INDEX uq_service_consult_specialty ON service (specialty_id)
    WHERE type = 'CONSULT' AND active AND specialty_id IS NOT NULL;
```

## 2. API (ADMIN, dưới `/api/admin/services` — đã chặn ở SecurityConfig + `@PreAuthorize`)

### 2.1 `GET /api/admin/services/by-specialty` (AC-02..AC-04)

Trả `List<SpecialtyFeeRow>`:

```java
record SpecialtyFeeRow(Long specialtyId, String specialtyName, boolean specialtyActive,
                       BigDecimal consultFee, BigDecimal designationFee) {}   // null = Chưa khai báo
```

- Nguồn: `catalog.listSpecialties()` + `services.findByTypeInAndActiveTrueAndSpecialtyIdIsNotNull([CONSULT, DESIGNATION_FEE])`
  (2 truy vấn, gộp trong bộ nhớ — số khoa nhỏ).
- Gồm khoa đang hoạt động + khoa đã ngừng có ít nhất một giá đang áp dụng. Sắp theo tên khoa (Collator `vi`, dùng `VI`
  đã có).
- Tìm theo tên khoa (AC-05) lọc ở client.

### 2.2 `PUT /api/admin/services/by-specialty/{specialtyId}` (AC-06..AC-13, AC-15)

Body `SpecialtyFeeRequest(BigDecimal consultFee, BigDecimal designationFee)` — cả hai **nullable** (null = để trống),
cùng validation giá như `ServiceRequest` (`@PositiveOrZero`, `@Digits(12,0)`, `@DecimalMax`). Trả `SpecialtyFeeRow`.

`PriceListService.saveSpecialtyFees(specialtyId, req)` — `@Transactional`, áp cho từng loại `CONSULT`, `DESIGNATION_FEE`:

| Giá mới | Có mục đang áp dụng | Xử lý |
|---|---|---|
| null | có | `active = false` (AC-09) |
| null | không | không làm gì |
| P | có | `price = P` (AC-08) |
| P | không | khoa đang hoạt động → tạo mục mới tên `"Phí khám " + tên khoa` / `"Phí chỉ định bác sĩ " + tên khoa`, giá P (AC-10, AC-13); khoa đã ngừng → 400 `SPECIALTY_INVALID` (GĐ-06) |

- Khoa không tồn tại → 404 `SPECIALTY_NOT_FOUND`.
- Một transaction + `saveAndFlush` cả hai → lỗi ở một loại rollback cả hai (AC-07).
- Đụng `uq_service_consult_specialty` / `uq_service_designation_fee_specialty` (hai Admin cùng tạo) → 409
  `PRICE_CONFLICT` "Dữ liệu đã thay đổi, vui lòng tải lại" (AC-15). Hai Admin cùng sửa giá mục đã có → người lưu sau
  thắng (chấp nhận, không thêm optimistic lock).

### 2.3 Thay đổi endpoint cũ (tab Dịch vụ khác — AC-16, AC-18, AC-19)

- `GET /api/admin/services`: thêm `@RequestParam(defaultValue = "false") boolean others` → khi `true` chỉ trả `LAB`
  (mọi khoa) và `CONSULT` có `specialtyId == null`.
- `create` / `update` (trong `apply`): từ chối `type == DESIGNATION_FEE` và `type == CONSULT && specialtyId != null`
  → 400 `USE_SPECIALTY_TAB` "Phí khám theo khoa và phí chỉ định sửa ở tab Theo chuyên khoa". `update` một mục cũ
  thuộc loại đó cũng bị từ chối (không còn đường UI tới).
- `checkUnique`: thêm nhánh `CONSULT` + `specialtyId != null` → 409 `CONSULT_FEE_EXISTS` "Chuyên khoa này đã có phí
  khám đang áp dụng" (AC-16, dùng cho `setActive`). `save()` map thêm `uq_service_consult_specialty` → lỗi này.
- `designationFee(..)`, `designationFees()`, `PublicPriceController`, `AppointmentService`: **không đổi** (AC-20).

## 3. Web (`web/src/features/admin/pricing/`)

- `api.ts`: thêm `SpecialtyFeeRow`, `SpecialtyFeeRequest`, `priceApi.bySpecialty()`, `priceApi.saveSpecialty(id, body)`;
  `list` nhận thêm `others`.
- `PriceListPage.tsx`: bọc bằng AntD `Tabs` — `Theo chuyên khoa` (mặc định) và `Dịch vụ khác` (bảng hiện tại, gọi
  `list({ ...filter, others: true })`; ô Loại chỉ còn `LAB`, `CONSULT`; chọn `CONSULT` thì khóa chọn khoa = Dùng chung;
  bộ lọc loại bỏ `DESIGNATION_FEE`).
- Mới `SpecialtyFeeTab.tsx`: ô tìm tên khoa, bảng cột Chuyên khoa (kèm `Tag` "Khoa đã ngừng"), Phí khám, Phí chỉ định
  bác sĩ (null → "Chưa khai báo"), nút Sửa → Modal 2 `InputNumber` cho phép trống (`allowClear` qua xóa nội dung), lỗi
  tại ô; lưu xong invalidate query bảng giá + `designation-fees` (để form đặt lịch thấy giá mới).
- Theo quy ước UI dự án (`project-ux-spec.md`): không shadow/nền xám, không chữ secondary cho nội dung.

## 4. Kiểm thử

- `PriceListServiceTest`: thêm ca cho `saveSpecialtyFees` (4 nhánh bảng §2.2, khoa ngừng, 404, map 409), `USE_SPECIALTY_TAB`,
  `CONSULT_FEE_EXISTS`, `list(others=true)`; sửa các ca cũ đang tạo `DESIGNATION_FEE` qua `create` (nay bị từ chối) —
  chuyển sang kiểm qua `setActive` / `saveSpecialtyFees`.
- Migration V30: kiểm bằng test tích hợp hiện có của billing nếu có; không thì QA kiểm tay trên DB dev.

## 5. File dự kiến

`V30__service_consult_one_per_specialty.sql`, `BillingDtos.java`, `MedicalServiceRepository.java`,
`PriceListService.java`, `AdminPriceListController.java`, `PriceListServiceTest.java`, `web/.../pricing/api.ts`,
`PriceListPage.tsx`, `SpecialtyFeeTab.tsx` (mới).
