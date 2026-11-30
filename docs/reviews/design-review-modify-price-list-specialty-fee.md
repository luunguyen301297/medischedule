# TECH REVIEW REPORT: Bảng giá — gộp phí khám và phí chỉ định theo chuyên khoa

- **Verdict:** APPROVED
- **Reviewer:** Tech Lead
- **Revision Round:** 1

## 1. Đánh giá chi tiết

- **Khớp BA spec ↔ design:** Đạt — AC-01..AC-20 đều có phần đáp ứng (AC-14, AC-20 là "không đổi"); GĐ-02, GĐ-03, GĐ-06
  theo đúng. Không có phần design ngoài scope.
- **Kiến trúc & Pattern:** Đạt — giữ bảng `service`, logic trong `PriceListService`, cùng pattern index unique một phần +
  map `DataIntegrityViolationException` như phí chỉ định.
- **Dữ liệu & API Contract:** Đạt — 2 endpoint mới nhỏ, không cần contract chi tiết (`needs_api_detail: false`,
  `needs_db_detail: false`).
- **Bảo mật & Phân quyền:** Đạt — endpoint mới nằm dưới controller có `@PreAuthorize("hasRole('ADMIN')")`.

## 2. Danh sách hành động (Action Items)

1. Migration **V30**, nhánh cắt từ `origin/main` (local `main` chậm, thiếu V29). Không sửa V28.
2. Trong V30, `UPDATE` ngừng mục trùng phải chạy **trước** `CREATE UNIQUE INDEX`, nếu không index tạo lỗi trên dữ liệu
   đang trùng.
3. `saveSpecialtyFees`: lấy mục đang áp dụng bằng `findFirstByTypeAndSpecialtyIdAndActiveTrue` (đã có); `saveAndFlush`
   trong `try` để map cả hai index unique sang 409 `PRICE_CONFLICT` — không để lọt 500.
4. Tên mục tự sinh dùng tên khoa đã `trim`; nếu `"Phí khám " + tên` vượt 200 ký tự thì cắt còn 200 (tên khoa hiện không
   giới hạn chặt).
5. Giữ nguyên đầu ra `/api/public/designation-fees` và `designationFee(..)` — có test cũ bảo vệ, không sửa test đó.
6. FE: sau khi lưu tab Theo chuyên khoa phải invalidate cả query danh sách tab Dịch vụ khác lẫn query `designation-fees`.
