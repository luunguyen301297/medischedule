# TECH REVIEW REPORT: Giấy tờ chuyên môn của nhân viên và dialog hồ sơ nhân viên mới

- **Verdict:** APPROVED
- **Reviewer:** Tech Lead
- **Revision Round:** 1

## 1. Đánh giá chi tiết

- **Khớp BA spec ↔ design:** Đạt. AC-01..10 có ở mục 2–4 và 6, AC-11..14 ở mục 5; GĐ-01 (giấy tờ độc lập chế độ Sửa)
  và GĐ-02/03/04 được theo đúng. Không có phần design ngoài scope.
- **Kiến trúc & Pattern:** Đạt. `clinic` gọi `StorageService` (service của module khác, không gọi repository chéo);
  controller mới theo mẫu `AdminSpecialtyController` (`/api/admin`, ADMIN ở class).
- **Dữ liệu & API Contract:** Đạt. Một bảng, index `(staff_id, uploaded_at)` đủ cho truy vấn theo nhân viên; response
  không lộ `object_key`. Không cần phase `contract`.
- **Bảo mật & Phân quyền:** Đạt. File riêng tư nằm dưới `private/`, đường công khai chỉ phục vụ `site/`; đọc file theo
  `docId` trong DB nên không chọn được key tuỳ ý.

## 2. Danh sách hành động (Action Items)

1. **Xoá file sau commit, chốt một cách:** dùng `TransactionSynchronizationManager.registerSynchronization(... afterCommit
   → storage.delete(key))` trong `deleteStaffDocument`. Không gọi xoá MinIO trước khi commit (rollback sẽ mất file mà
   dòng DB còn).
2. **Tải ảnh thu nhỏ:** bỏ ý "chỉ tải khi thẻ hiển thị" (React Query không tự làm); tải blob của mọi thẻ ảnh khi mở
   dialog (tối đa 20) là đủ. PDF không tải blob cho tới khi bấm mở.
3. **Blob URL:** cache `Blob` trong React Query (key `['admin-staff-document-file', id]`), còn `createObjectURL` /
   `revokeObjectURL` làm trong component bằng `useEffect`. Không cache chuỗi object URL (revoke rồi thì URL trong cache
   chết).
4. **Đếm 20 giấy tờ:** chấp nhận race hai upload đồng thời vượt lên 21 (chỉ admin thao tác). Không khoá bảng.
5. **Multipart 10 MB:** đổi `application.yml` xong thì kiểm `uploadPublicImage` vẫn chặn ảnh trang chủ ở 5 MB (test
   hiện có hoặc thêm một test).
6. **Migration:** `V27__staff_document.sql`; trước khi push, `git fetch` rồi xác nhận V26/V27 trên `origin/main` chưa
   bị dùng.
7. **Hồi quy dialog:** giữ test và hành vi lưu hồ sơ hiện có (`LICENSE_EXISTS`, `SPECIALTY_NOT_FOUND`, không tạo hồ sơ
   rỗng khi chưa đổi gì).
