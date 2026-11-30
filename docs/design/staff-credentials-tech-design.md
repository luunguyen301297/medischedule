# TECHNICAL DESIGN: Giấy tờ chuyên môn của nhân viên và dialog hồ sơ nhân viên mới

Spec: `docs/tasks/staff-credentials-ba-spec.md` (đã duyệt).

- **Target Component/Layer:** Fullstack. Backend module `clinic` (hồ sơ nhân viên) gọi `storage` (MinIO); web
  `features/admin/staff`.

## 1. Database Schema Changes

Migration mới `V27__staff_document.sql`. V26 đang được task `remove-patient-relatives` dùng ở máy này (chưa lên
`origin/main`). Trước khi merge phải `git fetch` lại và đổi số nếu cần (AGENTS §Phối hợp).

```
staff_document
  id            BIGINT GENERATED ALWAYS AS IDENTITY PK
  staff_id      BIGINT       NOT NULL REFERENCES staff(id) ON DELETE CASCADE
  type          VARCHAR(20)  NOT NULL CHECK (type IN ('LICENSE','DEGREE','OTHER'))
  name          VARCHAR(150) NOT NULL
  object_key    VARCHAR(255) NOT NULL UNIQUE      -- khoá MinIO, không bao giờ trả ra client
  content_type  VARCHAR(100) NOT NULL
  size_bytes    BIGINT       NOT NULL
  uploaded_by   BIGINT       REFERENCES users(id)
  uploaded_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
INDEX ix_staff_document_staff (staff_id, uploaded_at)
```

- Gắn với `staff.id` (không phải `users.id`) vì giấy tờ thuộc hồ sơ nhân viên. Chưa có hồ sơ thì không có giấy tờ (AC-08).
- Entity `clinic/domain/StaffDocument` (`@ManyToOne(fetch = LAZY) Staff staff`, enum `StaffDocumentType`), repository
  `StaffDocumentRepository` (`findByStaffIdOrderByUploadedAtDesc`, `countByStaffId`).
- Không seed dữ liệu mẫu: giấy tờ là file thật trên MinIO, một dòng DB trỏ tới object không tồn tại sẽ hỏng ảnh khi
  test. Người test tự tải file lên.

## 2. Lưu file (module `storage`)

Thêm vào `StorageService` (không đổi `uploadPublicImage` / `read`):

- `uploadPrivate(MultipartFile file, String folder, Map<String,String> allowedTypes, long maxBytes, String typeError, String sizeError)`
  → trả key `private/{folder}/{uuid}.{ext}`. Kiểm content-type theo whitelist và kích thước, giống `uploadPublicImage`.
- `delete(String key)` → `removeObject`. Lỗi MinIO chỉ ghi log WARN, không ném ra (dòng DB đã xoá thì coi như xong).
- `read(key)` dùng lại cho file riêng tư.

Vì sao an toàn: endpoint công khai `GET /api/public/files/site/**` chỉ phục vụ tiền tố `site/`, nên key `private/...`
không lộ qua đường công khai. File riêng tư chỉ đọc qua endpoint admin ở mục 4.

Giới hạn: whitelist `image/jpeg`, `image/png`, `image/webp`, `application/pdf`; tối đa 10 MB. Đổi
`spring.servlet.multipart.max-file-size` thành `10MB` và `max-request-size` thành `11MB` trong `application.yml`.
Ảnh trang chủ vẫn giới hạn 5 MB vì `uploadPublicImage` tự kiểm.

## 3. Processing Flow

**Thêm (AC-01..03, AC-07, AC-08):** web gửi multipart (`file`, `type`, `name`) lên
`ClinicCatalogService.addStaffDocument(userId, type, name, file, me)`, trong `@Transactional`:

1. Tìm `staff` theo `userId`; không có thì 404 `STAFF_PROFILE_NOT_FOUND` (mã đang dùng).
2. Kiểm `name` (trim, 1–150 ký tự, nếu sai thì 400 kèm `fields.name`) và `type` (enum, nếu sai thì 400).
3. Nếu `countByStaffId >= 20` thì 409 `DOCUMENT_LIMIT_REACHED` ("Mỗi nhân viên tối đa 20 giấy tờ").
4. `storage.uploadPrivate(...)` trả key (lỗi file → 400 `INVALID_DOCUMENT_FILE` / `DOCUMENT_TOO_LARGE`).
5. Lưu `StaffDocument`. Nếu lưu DB lỗi sau khi đã upload thì gọi `storage.delete(key)` trong catch rồi ném lại, để
   không còn file mồ côi.

Kiểm 1–3 xong mới upload, để không tốn upload cho request sẽ bị từ chối.

**Xem danh sách (AC-04, AC-06):** `listStaffDocuments(userId)`. Chưa có hồ sơ thì trả `[]`; web tự biết chưa có hồ sơ
qua lỗi `STAFF_PROFILE_NOT_FOUND` của API hồ sơ đang có.

**Xem file:** `readStaffDocument(docId)` trả `StoredObject` + tên. Controller trả bytes với `Content-Type` đã lưu,
`Content-Disposition: inline`, `Cache-Control: private, no-store`.

**Xoá (AC-05):** `deleteStaffDocument(docId)` xoá dòng DB, rồi `storage.delete(key)` sau commit
(`TransactionSynchronization.afterCommit`, hoặc đơn giản gọi sau `repository.delete` + `flush`). Đường dẫn cũ trả 404
vì endpoint đọc tra theo `docId` trong DB.

**Web:** ảnh riêng tư cần header JWT nên không dùng `<img src>` trực tiếp. Hook `useDocumentBlob(docId)` gọi
`http.get(..., { responseType: 'blob' })` qua React Query (`staleTime: Infinity`), tạo `URL.createObjectURL` và
`revokeObjectURL` khi unmount. Ảnh hiện bằng `Image` + `Image.PreviewGroup` của Ant Design (lướt qua lại giữa các ảnh).
PDF: bấm thì tải blob rồi `window.open(objectUrl)`.

## 4. API Contract Overview

Đặt trong controller mới `clinic/web/AdminStaffDocumentController`, `@PreAuthorize("hasRole('ADMIN')")` ở mức class.

| Method | Path | Body / Response |
|---|---|---|
| GET | `/api/admin/staff-profiles/{userId}/documents` | `StaffDocumentResponse[]` mới nhất trước |
| POST | `/api/admin/staff-profiles/{userId}/documents` | multipart `file`, `type` (`LICENSE`\|`DEGREE`\|`OTHER`), `name` → 201 `StaffDocumentResponse` |
| GET | `/api/admin/staff-documents/{id}/file` | bytes (inline, no-store) |
| DELETE | `/api/admin/staff-documents/{id}` | 204 |

`StaffDocumentResponse(id, type, name, contentType, sizeBytes, uploadedAt)` là record trong `ClinicDtos`; không có
`objectKey`.

Mã lỗi mới: `INVALID_DOCUMENT_FILE` ("Chỉ nhận ảnh JPG, PNG, WEBP hoặc PDF"), `DOCUMENT_TOO_LARGE` ("File tối đa
10 MB"), `DOCUMENT_LIMIT_REACHED`, `DOCUMENT_NOT_FOUND`. File vượt giới hạn multipart của Spring
(`MaxUploadSizeExceededException`) phải ra cùng body `{code: DOCUMENT_TOO_LARGE}`: hiện chưa có handler nào
(đã grep), thêm một handler vào exception handler chung của `common`.

Web (`features/admin/staff/api.ts`): `documentsApi.list/add/fileBlob/remove`, type `StaffDocument`,
`StaffDocumentType`, `DOCUMENT_TYPE_LABEL` (Chứng chỉ hành nghề / Bằng cấp / Khác).

## 5. Thiết kế lại dialog (AC-11..14)

Viết lại phần thân `StaffProfileDialog.tsx`, giữ `ProfileModal` (nút Sửa/Hủy/Lưu ở chân, thân cuộn) và logic
lưu hồ sơ hiện có (`profileValues`, `toRequest`, `applyError`). Tách thành các component trong cùng thư mục:

- **`StaffProfileHeader`**: dải đầu viền mảnh, nền `var(--ms-*)` nhạt. Trái là ảnh đại diện 72 px (khi Sửa thì thay
  bằng `AvatarField`). Phải là họ tên (đậm), dòng `Tag` vai trò (`ROLE_LABEL`) + tình trạng (Đang làm việc xanh / Đã
  nghỉ việc xám; khi Sửa thì thành `Switch`), và chuyên khoa nếu là bác sĩ.
- **Nhóm "Chuyên môn"** (chỉ bác sĩ): tiêu đề nhóm dạng chữ nhỏ in đậm + `Descriptions` 2 cột (`column={{ xs: 1, sm: 2 }}`)
  cho chuyên khoa, học hàm/học vị, số CCHN, nhận chỉ định đích danh. Khi Sửa thì giá trị thành control qua `cell(...)`
  như hiện nay.
- **Nhóm "Chứng chỉ & bằng cấp"** (`StaffDocumentsSection`, mọi vai trò): tiêu đề nhóm, bên phải có nút "Thêm giấy tờ".
  Lưới `repeat(auto-fill, minmax(150px, 1fr))`, mỗi thẻ có ô xem trước tỉ lệ 4:3 (ảnh `object-fit: cover`; PDF là icon
  `FilePdfOutlined` trên nền nhạt), dưới là `Tag` loại + tên (cắt 2 dòng) + ngày tải. Nút xoá hiện khi hover,
  `Popconfirm` "Xoá giấy tờ này?". Khi trống thì `Empty` + nút thêm (AC-06). Chưa có hồ sơ thì một dòng chữ "Lưu hồ sơ
  nhân viên trước để thêm giấy tờ" và ẩn nút thêm (AC-08). Mục này hoạt động độc lập với chế độ Sửa (GĐ-01).
- **`AddDocumentModal`**: modal nhỏ có form `Select` loại, `Input` tên (max 150), `Upload.Dragger` một file
  (`beforeUpload` trả `false`, `accept="image/jpeg,image/png,image/webp,application/pdf"`, kiểm nhanh 10 MB phía client).
  Lỗi backend gắn vào ô qua `applyError`. Thêm xong thì invalidate `['admin-staff-documents', userId]`.
- CSS đặt trong `admin.css` theo tiền tố `.staff-profile-*`. Chỉ dùng `var(--ms-*)`, không box-shadow, viền
  `1px solid var(--ms-border)`; nền nhạt dùng `var(--ms-primary-tint)`. Màn hình hẹp thì phần đầu xếp dọc.
- Dialog rộng 720 px (từ 600) để lưới giấy tờ có 3–4 cột.

## 6. Permission Model

- Mọi endpoint giấy tờ chỉ cho `ADMIN` (`@PreAuthorize` ở class). Nhân viên khác, bệnh nhân, khách nhận 403/401
  (AC-09).
- Endpoint file tra `docId` trong DB, không nhận key MinIO từ client, nên không đọc được object tuỳ ý (không có path
  traversal).
- Hai endpoint theo `docId` không cần kiểm "thuộc nhân viên nào" vì chỉ admin gọi, và admin xem được mọi nhân viên.

## 7. Risks & Edge Cases

| Rủi ro | Xử lý |
|---|---|
| Trùng số migration với task khác | Dùng V27; fetch và đổi số trước khi merge |
| File mồ côi trên MinIO | Upload sau khi kiểm xong; DB lỗi thì xoá object; xoá dòng thì xoá object (lỗi chỉ log) |
| File > 10 MB bị Spring chặn trước khi tới service | Handler `MaxUploadSizeExceededException` → `DOCUMENT_TOO_LARGE` |
| Content-type giả (đổi đuôi) | Chỉ kiểm header như ảnh trang chủ; file chỉ admin xem, trả kèm content-type đã lưu. Chấp nhận |
| 20 ảnh 10 MB tải blob cùng lúc | React Query chỉ tải khi thẻ hiển thị; cache trong phiên. Chấp nhận với quy mô phòng khám |
| Xoá nhân viên/hồ sơ | `ON DELETE CASCADE` xoá dòng; object MinIO còn lại (hiện chưa có chức năng xoá staff, ghi nhận) |
| Sửa hồ sơ cũ bị hỏng khi viết lại dialog | Giữ nguyên `profileValues`/`toRequest`/mã lỗi `LICENSE_EXISTS`, `SPECIALTY_NOT_FOUND`; QA hồi quy theo mục 4 spec |

## 8. Test

- Unit `ClinicCatalogServiceTest` (hoặc test mới cho phần giấy tờ): chưa có hồ sơ → 404; quá 20 → 409; tên rỗng → 400;
  lưu DB lỗi → gọi `storage.delete`; xoá → xoá dòng + gọi `storage.delete`.
- Integration trên DB `qa_*`: phân quyền 403 cho DOCTOR/PATIENT ở cả 4 endpoint; luồng thêm → list → đọc file → xoá →
  đọc lại 404 (MinIO thật của docker compose).
- Web: chạy thật trên trình duyệt: thêm ảnh và PDF, xem phóng to, xoá, file sai loại/quá cỡ, dialog bác sĩ và lễ tân.
