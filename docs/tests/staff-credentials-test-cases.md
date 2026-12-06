# KỊCH BẢN TEST: Giấy tờ chuyên môn của nhân viên + dialog hồ sơ nhân viên mới

- **Task:** staff-credentials
- **BA spec:** [`docs/tasks/staff-credentials-ba-spec.md`](../tasks/staff-credentials-ba-spec.md) (14 AC)
- **Design:** [`docs/design/staff-credentials-tech-design.md`](../design/staff-credentials-tech-design.md)
- **Trạng thái:** kịch bản duyệt 2026-11-30; DUYỆT diff `git diff bfdc78d` cùng ngày. Backend đã chạy: 30/30 + hồi quy `ClinicCatalogIntegrationTest` 32/32. Chạy thật: lượt 1 FAILED (L-01), lượt 2 sau khi sửa L-01 đạt. **Verdict: PASSED**.

## 1. Phạm vi và quy ước

- **Chỉ test phần đã sửa và chỗ bị ảnh hưởng:** module `clinic` (giấy tờ nhân viên, hồ sơ nhân viên), `storage`
  (`uploadPrivate`, `delete`, giới hạn multipart), handler `MaxUploadSizeExceededException` ở `common`, migration
  `V27__staff_document.sql`, dialog hồ sơ nhân viên ở `/admin/staff`. Không chạy hồi quy toàn bộ.
- **Hồi quy bắt buộc** (spec §4 + design §2): lưu hồ sơ nhân viên (ảnh đại diện, chuyên khoa, số CCHN trùng
  `LICENSE_EXISTS`, tình trạng), upload ảnh trang chủ vẫn giới hạn 5 MB khi giới hạn multipart nâng lên 10 MB, endpoint
  công khai `/api/public/files/site/**` không đọc được key `private/...`. Repo hiện **chưa có** test HTTP nào cho
  `/api/admin/staff-profiles` và `/api/admin/files` (đã grep), nên các ca hồi quy này là test mới.
- **Unit:** dùng test dev viết theo design §8 (`clinic/service/ClinicCatalogServiceTest` hoặc lớp dev tạo cho phần giấy
  tờ). Sau khi nhận diff, QA đối chiếu và chỉ bổ sung nhánh dev chưa phủ vào chính file đó. `StorageService` mới thêm
  `uploadPrivate`/`delete`: nếu dev chưa có test thì QA viết `storage/service/StorageServiceTest.java` (mock `MinioClient`).
- **Integration:** dev có file tích hợp cho giấy tờ thì viết thêm vào đó; không thì
  `backend/src/test/java/vn/medischedule/clinic/StaffDocumentIntegrationTest.java`, cùng khung với
  `ClinicCatalogIntegrationTest` (`@SpringBootTest` + `@AutoConfigureMockMvc`, token lấy từ `POST /api/auth/login`, chốt
  `DB_URL` phải là `qa_*` trước khi nạp context, không `@Transactional` trên lớp). MinIO thật của docker compose
  (`:9010`). DB `qa_staff-credentials` qua `qa_db.py url staff-credentials`.
- **Luồng dữ liệu thật:** hồ sơ nhân viên tạo bằng `PUT /api/admin/staff-profiles/{userId}`, giấy tờ bằng `POST` multipart,
  rồi mới list / đọc file / xoá — không chèn `staff_document` bằng SQL (cổng §5). Tài khoản nhân viên chưa có API tạo
  thì chèn `users` bằng `JdbcTemplate` như test clinic hiện có. Riêng ca 20 giấy tờ (TC-09) tạo 20 lần bằng API với file
  nhỏ.
- **Dọn:** `@AfterEach` xoá giấy tờ còn lại qua API (để object MinIO cũng bị xoá), rồi xoá dòng test.
- Mỗi lỗi nghiệp vụ kiểm đủ: HTTP status, `code`, thông báo (khi spec/design nêu), **và dữ liệu không đổi** (số dòng
  `staff_document`, không có object mới trên MinIO với tiền tố `private/staff-documents/` — đếm bằng `MinioClient.listObjects`).
- File test: ảnh PNG/JPG/WEBP vài trăm byte, PDF tối thiểu (`%PDF-1.4…`), `text/plain`, file 10 MB đúng biên và
  10 MB + 1 byte, file 11 MB (vượt `max-file-size` của Spring).

## 2. Test Cases

### 2.1 Thêm giấy tờ (AC-01, AC-02, AC-03, AC-07, AC-08, AC-10)

| ID | Kịch bản | Kết quả mong đợi |
|---|---|---|
| TC-01 | Admin `POST /api/admin/staff-profiles/{userId}/documents` multipart `type=LICENSE`, `name="  CCHN 2024  "`, file PNG; lặp với JPG (`DEGREE`), WEBP (`OTHER`), PDF (`LICENSE`) | 201; body có `id`, `type`, `name` đã trim, `contentType` đúng, `sizeBytes` đúng, `uploadedAt` ~ now; **không** có trường `objectKey` (hay key MinIO trong JSON); DB có dòng với `object_key` dạng `private/…/{uuid}.{ext}`, `uploaded_by` = id admin; object tồn tại trên MinIO |
| TC-02 | Thêm cho nhân viên vai trò DOCTOR, PHARMACIST, RECEPTIONIST, ADMIN (mỗi người đã có hồ sơ) | Cả 4: 201, list của từng người chỉ chứa giấy tờ của người đó (AC-10) |
| TC-03 | File `text/plain`, `application/msword`, file không có content-type | 400 `INVALID_DOCUMENT_FILE` "Chỉ nhận ảnh JPG, PNG, WEBP hoặc PDF"; không thêm dòng, không có object mới |
| TC-04 | File PDF đúng 10 MB (10 485 760 byte) | 201 (biên trên được nhận) |
| TC-05 | File PDF 10 MB + 1 byte (dưới giới hạn request 11 MB) | 400 `DOCUMENT_TOO_LARGE` "File tối đa 10 MB"; không lưu |
| TC-06 | Qua Tomcat thật: file 10,5 MB (vượt `max-file-size`, dưới `max-request-size`; Spring chặn `MaxUploadSizeExceededException` trước controller) | 400 kèm body lỗi chuẩn `{code: "DOCUMENT_TOO_LARGE", message, …}` (cùng status với TC-05, phiên task chốt 2026-11-30), **không 500**; không lưu |
| TC-07 | Thiếu `name`, `name="   "`, `name` 151 ký tự; biên đúng 150 ký tự | Ba ca đầu: 400 `VALIDATION_ERROR` (qua `@Valid`), `fields.name` có thông báo, không lưu, không có object mới (kiểm trước khi upload — design §3). 150 ký tự: 201 |
| TC-08 | Thiếu `type`; `type="PASSPORT"`; thiếu phần `file` | Thiếu/sai `type`: 400 `VALIDATION_ERROR` + `fields.type`; thiếu file: 400 `INVALID_DOCUMENT_FILE`; không lưu, không có object mới |
| TC-09 | Nhân viên đã có 20 giấy tờ (tạo bằng API) → thêm cái thứ 21 | 409 `DOCUMENT_LIMIT_REACHED` "Mỗi nhân viên tối đa 20 giấy tờ"; vẫn 20 dòng; không có object mới. Xoá 1 rồi thêm lại: 201 |
| TC-10 | `userId` là tài khoản nhân viên **chưa có** hồ sơ `staff`; `userId` không tồn tại | 404 `STAFF_PROFILE_NOT_FOUND`; không lưu, không có object mới. `GET …/documents` của tài khoản chưa có hồ sơ: 200 `[]` |
| TC-11 | (Unit) Lưu DB lỗi sau khi upload (mock repository ném lỗi) | `storage.delete(key)` được gọi đúng key vừa upload, lỗi được ném lại |
| TC-12 | (Unit) Thứ tự kiểm: chưa có hồ sơ / tên sai / đủ 20 | `storage.uploadPrivate` **không** được gọi |

### 2.2 Xem (AC-04, AC-06)

| ID | Kịch bản | Kết quả mong đợi |
|---|---|---|
| TC-13 | Thêm 3 giấy tờ lần lượt → `GET /api/admin/staff-profiles/{userId}/documents` | 200; đủ 3, mới nhất trước; đúng `type`, `name`, `contentType`, `sizeBytes`; không 500 do lazy-load `Staff` |
| TC-14 | `GET /api/admin/staff-documents/{id}/file` với ảnh PNG và PDF vừa tải | 200; bytes trùng file gốc; `Content-Type` = loại đã lưu; `Content-Disposition` bắt đầu `inline`; `Cache-Control` chứa `no-store` và `private` |
| TC-15 | `GET …/file` với `id` không tồn tại | 404 `DOCUMENT_NOT_FOUND`, không 500 |
| TC-16 | Nhân viên có hồ sơ nhưng 0 giấy tờ → list | 200 `[]` |

### 2.3 Xoá (AC-05)

| ID | Kịch bản | Kết quả mong đợi |
|---|---|---|
| TC-17 | Thêm → đọc file (200) → `DELETE /api/admin/staff-documents/{id}` → list → đọc lại file cũ | DELETE 204; list không còn; đọc lại 404 `DOCUMENT_NOT_FOUND`; dòng DB mất; object MinIO đã bị xoá (`statObject` báo không có) |
| TC-18 | `DELETE` id không tồn tại; `DELETE` lần hai cùng id | 404 `DOCUMENT_NOT_FOUND`, không 500 |
| TC-19 | (Unit) MinIO lỗi khi xoá object | Không ném lỗi ra ngoài (chỉ log WARN); dòng DB vẫn bị xoá |

### 2.4 Phân quyền và an toàn file (AC-09, US-05)

| ID | Kịch bản | Kết quả mong đợi |
|---|---|---|
| TC-20 | Không token gọi cả 4 endpoint (list, add, file, delete) với id có thật | 401; không trả bytes; số dòng và object không đổi |
| TC-21 | Token DOCTOR, PHARMACIST, RECEPTIONIST, PATIENT gọi cả 4 endpoint — gồm **chính nhân viên đó** gọi trên giấy tờ của mình | 403; không trả bytes; không thêm/xoá |
| TC-22 | Lấy `object_key` của giấy tờ từ DB → `GET /api/public/files/{object_key}` và `GET /api/public/files/site/../{object_key}` | Không trả bytes (404 hoặc 4xx), không 500 |

### 2.5 Hồi quy

| ID | Kịch bản | Kết quả mong đợi |
|---|---|---|
| TC-23 | Admin `POST /api/admin/files` ảnh PNG 5 MB + 1 byte và ảnh 6 MB (nay dưới giới hạn multipart 10 MB) | 400 `IMAGE_TOO_LARGE` "Ảnh tối đa 5 MB"; ảnh ≤ 5 MB vẫn 200 kèm `url` `/api/public/files/site/…` và đọc lại công khai được |
| TC-24 | `POST /api/admin/files` với PDF | 400 `INVALID_IMAGE` (whitelist ảnh trang chủ không bị nới theo giấy tờ) |
| TC-25 | `PUT /api/admin/staff-profiles/{userId}` cho bác sĩ: đổi ảnh đại diện, chuyên khoa, học hàm, số CCHN, nhận chỉ định, tình trạng → `GET` lại | 200; mọi trường lưu đúng; giấy tờ đã có không đổi |
| TC-26 | `PUT` số CCHN trùng của bác sĩ khác; chuyên khoa không tồn tại | 409 `LICENSE_EXISTS` "Số chứng chỉ hành nghề đã tồn tại"; 404/400 `SPECIALTY_NOT_FOUND`; hồ sơ không đổi |
| TC-27 | `PUT` hồ sơ lễ tân (không chuyên môn): đổi ảnh đại diện + tình trạng nghỉ việc | 200, lưu đúng; giấy tờ của lễ tân vẫn list được |
| TC-28 | Migration V27 trên DB `qa_*` sạch | Bảng `staff_document` có đủ cột, `CHECK type`, `UNIQUE object_key`, FK `ON DELETE CASCADE`; xoá `staff` thì dòng giấy tờ mất theo |

### 2.6 Giao diện (Thủ công — chạy thật trên app dev, AC-04/06/08/11..14 và luồng UI của AC-01..05)

| ID | Steps | Expected |
|---|---|---|
| TC-29 | Đăng nhập admin → `/admin/staff` → mở hồ sơ một **bác sĩ** đã có hồ sơ | Tiêu đề "Hồ sơ nhân viên · <họ tên>"; phần đầu có ảnh đại diện lớn, họ tên đậm, tag vai trò, tag "Đang làm việc"/"Đã nghỉ việc", chuyên khoa; có nhóm "Chuyên môn" (chuyên khoa, học hàm/học vị, số CCHN, nhận chỉ định đích danh) và nhóm "Chứng chỉ & bằng cấp" (AC-11, AC-12) |
| TC-30 | Mở hồ sơ **lễ tân** (và dược sĩ) | Không có nhóm "Chuyên môn"; có nhóm "Chứng chỉ & bằng cấp" với thao tác như bác sĩ (AC-10, AC-12) |
| TC-31 | Nhân viên 0 giấy tờ | Trạng thái trống + nút "Thêm giấy tờ" (AC-06) |
| TC-32 | Tài khoản nhân viên chưa có hồ sơ | Mục giấy tờ hiện "Lưu hồ sơ nhân viên trước để thêm giấy tờ", không có nút thêm (AC-08) |
| TC-33 | Bấm "Thêm giấy tờ" → bấm Lưu khi trống; nhập tên 151 ký tự | Lỗi tại chỗ ở ô loại, tên, file; tên không cho vượt 150 (AC-03) |
| TC-34 | Thêm 1 ảnh PNG (Chứng chỉ hành nghề) và 1 PDF (Bằng cấp) | Modal đóng; hai thẻ hiện ngay, mới nhất trước: ảnh có thumbnail, PDF có icon PDF; mỗi thẻ có tag loại, tên, ngày tải; không cần bấm Sửa/Lưu dialog (AC-01, AC-04, GĐ-01) |
| TC-35 | Chọn file `.txt`; chọn file > 10 MB | Báo lỗi tiếng Việt rõ lý do, không thêm thẻ (AC-02) |
| TC-36 | Thêm ≥ 2 ảnh → bấm một ảnh | Mở xem phóng to, lướt qua lại giữa các ảnh được; bấm PDF → mở PDF ở tab mới (AC-04) |
| TC-37 | Hover thẻ → bấm xoá → Popconfirm "Xoá giấy tờ này?" → Hủy, rồi làm lại và xác nhận | Hủy: thẻ còn. Xác nhận: thẻ biến mất; mở lại đường dẫn file cũ (devtools/network) bị 404 (AC-05) |
| TC-38 | Bấm Sửa → đổi ảnh đại diện, tình trạng (Switch), chuyên khoa, số CCHN → Hủy; Sửa lại → đổi → Lưu; Sửa → nhập số CCHN trùng → Lưu | Hủy trả giá trị cũ; Lưu lưu đúng và hiện ở chế độ xem; trùng số CCHN báo lỗi tại ô (AC-13) |
| TC-39 | Thêm nhiều giấy tờ cho nội dung dài; thu hẹp cửa sổ (≤ 576 px) | Thân dialog cuộn, nút chân luôn thấy; màu theo `--ms-*`, một màu xanh, không đổ bóng; phần đầu xếp dọc khi hẹp; console không lỗi (AC-14) |
| TC-40 | Hồi quy trang chủ: mở trang chủ khách | Ảnh đại diện bác sĩ vừa đổi ở TC-38 hiện đúng (spec §4) |

## 2b. Ánh xạ AC → tầng test

Integration = `clinic/StaffDocumentIntegrationTest` (QA viết, mới). Unit = `clinic/service/StaffDocumentServiceTest`,
`storage/service/StorageServiceTest` (dev viết, QA đối chiếu: đã phủ TC-11, TC-12, TC-19 nên không viết lại).

| AC | Tầng | File::test | TC |
|---|---|---|---|
| AC-01 Thêm | Integration + Unit + Thủ công | `StaffDocumentIntegrationTest::addsImageAndPdfAndHidesObjectKey`, `StaffDocumentServiceTest::addSavesTrimmedNameTypeAndFileInfo` | TC-01, TC-34 |
| AC-02 File sai | Integration + Unit + Thủ công | `::rejectsWrongTypeAndOversizedFiles`, `::fileOverMultipartLimitGivesSameErrorOverRealHttp`, `StorageServiceTest::privateFileRejectsWrongTypeMissingTypeAndOversize` | TC-03..06, TC-35 |
| AC-03 Thiếu thông tin | Integration + Unit + Thủ công | `::validatesNameTypeAndFile`, `StaffDocumentServiceTest::invalidNameTypeOrMissingFileRejectedBeforeUpload`, `::nameOf150CharsIsAccepted` | TC-07, TC-08, TC-12, TC-33 |
| AC-04 Xem | Integration + Unit + Thủ công | `::listsNewestFirstAndServesFileInlineNoStore`, `StaffDocumentServiceTest::readUsesStoredKeyAndStoredContentType` | TC-13..15, TC-36 |
| AC-05 Xoá | Integration + Unit + Thủ công | `::deleteRemovesRowObjectAndOldLink`, `StaffDocumentServiceTest::deleteRemovesRowAndDeletesObjectOnlyAfterCommit`, `StorageServiceTest::deleteSwallowsMinioErrors` | TC-17..19, TC-37 |
| AC-06 Trống | Integration + Thủ công | `::emptyListForProfileWithoutDocuments` | TC-16, TC-31 |
| AC-07 Tối đa 20 | Integration + Unit | `::rejectsTwentyFirstDocument`, `StaffDocumentServiceTest::twentyFirstDocumentIsRejectedWithConflict` | TC-09, TC-12 |
| AC-08 Chưa có hồ sơ | Integration + Unit + Thủ công | `::profileMustExistBeforeAdding`, `StaffDocumentServiceTest::noStaffProfileIsNotFoundAndNothingUploaded` | TC-10, TC-32 |
| AC-09 Phân quyền | Integration | `::onlyAdminReachesDocumentEndpoints`, `::privateKeyNotServedPublicly` | TC-20..22 |
| AC-10 Mọi vai trò | Integration + Thủ công | `::everyStaffRoleHasDocuments` | TC-02, TC-30 |
| AC-11 Phần đầu | Thủ công | Chạy thật | TC-29 |
| AC-12 Chia nhóm | Thủ công | Chạy thật | TC-29, TC-30 |
| AC-13 Sửa | Integration (hồi quy lưu hồ sơ) + Thủ công | `::staffProfileSaveStillWorks` | TC-25..27, TC-38 |
| AC-14 Giao diện | Thủ công | Chạy thật | TC-39 |
| Hồi quy 5 MB / migration / clinic | Integration + Unit | `::homepageImageStillLimitedToFiveMb`, `::migrationCreatesStaffDocumentTableWithCascade`, `StorageServiceTest::publicImageStillLimitedTo5MbAfterMultipartRaisedTo10Mb`, cả `ClinicCatalogIntegrationTest` (xoá `staff` khi có FK mới) | TC-23, TC-24, TC-28, TC-40 |

TC-22 thêm theo phiên task: `/api/public/files/site/../private/x` (và biến thể `%2e%2e`) không trả bytes, không 500.

## 3. Tự chấm cổng kịch bản (§3.4)

| # | Mục | Đạt | Bằng chứng |
|---|---|---|---|
| 1 | Mọi AC có đúng một dòng ánh xạ | ✅ | Bảng 2b: AC-01..AC-14, mỗi AC một dòng |
| 2 | AC có logic backend / phân quyền / migration không chỉ Thủ công | ✅ | AC-01..10 và AC-13 có Integration (AC-02/03/05/07/08 thêm Unit); migration TC-28. AC-11, 12, 14 là hiển thị thuần |
| 3 | AC Thủ công có steps + expected | ✅ | TC-29..40 |
| 4 | Không còn AC mơ hồ | ✅ | Status TC-06 đã được phiên task chốt: 400 + `DOCUMENT_TOO_LARGE` |
| 5 | Endpoint mới có integration qua HTTP theo luồng thật | ✅ | Cả 4 endpoint gọi qua MockMvc; giấy tờ tạo bằng `POST` của chính luồng, hồ sơ tạo bằng `PUT staff-profiles`, không seed `staff_document` |

Chưa tự duyệt/đổi phase: dev còn đang code; chờ phiên task DUYỆT kèm diff, rồi bổ sung ca hồi quy theo diff và cập
nhật tên test trong bảng 2b.

## 4. Kết quả chạy

Lệnh (gom một lệnh; DB `qa_staff-credentials` trên `localhost:5435`, test tự chặn nếu không phải `qa_*`):

```bash
(set -a; . ./.env; set +a; export DB_URL="$(python .claude/scripts/qa_db.py url staff-credentials)"; cd backend && ./mvnw test -Dtest='StaffDocumentIntegrationTest,StaffDocumentServiceTest,StorageServiceTest')
(set -a; . ./.env; set +a; export DB_URL="$(python .claude/scripts/qa_db.py url staff-credentials)"; cd backend && ./mvnw test -Dtest='ClinicCatalogIntegrationTest')
```

```
Tests run: 10, Failures: 0, Errors: 0 -- in vn.medischedule.clinic.service.StaffDocumentServiceTest
Tests run: 15, Failures: 0, Errors: 0, Time elapsed: 41.08 s -- in vn.medischedule.clinic.StaffDocumentIntegrationTest
Tests run: 5, Failures: 0, Errors: 0 -- in vn.medischedule.storage.service.StorageServiceTest
Tests run: 30, Failures: 0, Errors: 0, Skipped: 0 — BUILD SUCCESS
Tests run: 32, Failures: 0, Errors: 0 -- in vn.medischedule.clinic.ClinicCatalogIntegrationTest — BUILD SUCCESS
```

Lượt 1 có 2 đỏ, đều do test (đã sửa, không phải lỗi code): `privateKeyNotServedPublicly` gọi `doesNotContain` trên
content-type null; `fileOverMultipartLimit…` gửi body 11 MB → xem ghi chú dưới.

**Ghi chú (không chặn, báo phiên task quyết):** request multipart **lớn hơn `max-request-size` (11 MB)** qua Tomcat thật
bị cắt kết nối (`IOException: chunked transfer encoding`), client không nhận được JSON `DOCUMENT_TOO_LARGE`: Spring từ
chối theo Content-Length trước khi đọc body, phần chưa đọc vượt `server.tomcat.max-swallow-size` (mặc định 2 MB). File
10–11 MB thì nhận đúng 400 `DOCUMENT_TOO_LARGE` (TC-06 đã kiểm). Web kiểm 10 MB phía client nên người dùng thường không
gặp; **phiên task đã chấp nhận (2026-11-30): giữ mặc định**, không đặt `-1` (tránh server nuốt body dài tuỳ ý).

**Lượt 2 (sau 4 nit của dev, thêm `FileControllerTest`):** 64/64 xanh — `ClinicCatalogIntegrationTest` 32,
`StaffDocumentServiceTest` 10, `StaffDocumentIntegrationTest` 15 (gồm TC-22 trên FileController mới), `StorageServiceTest`
5, `FileControllerTest` 2.

**Baseline `ClinicCatalogIntegrationTest` (dev báo đỏ 32 ở `clean()`):** chạy trên worktree `main` sạch (`bfdc78d`, không
có diff task) với DB mới `qa_staff_credentials_base` (đã xoá sau khi chạy) → **đỏ 32/32**, cùng lỗi `DELETE FROM shift`
vướng FK `appointment_shift_id_doctor_id_fkey` (lịch hẹn mock của `V24__patient_history_mock.sql`). Kết luận: **lỗi có
sẵn, không do task**; chỉ lộ trên DB `qa_*` tạo mới (DB `qa_staff_credentials` đang dùng không còn lịch hẹn mock nên
xanh). Đề nghị ghi vào `backend/src/test/KNOWN_FLAKY.txt` mục [đỏ sẵn] (ngoài phạm vi ghi của QA task này).
`StaffDocumentIntegrationTest` không dùng `clean()` kiểu đó: chỉ xoá giấy tờ qua API và tài khoản `qa-sd-%` do chính nó tạo.

## 5. Chạy thật

Môi trường riêng của QA để không đụng app dev chung (backend :8085 đang chạy code cũ, DB dev chưa có V27): backend
`:8096` trỏ DB `qa_staff_credentials` (+ MinIO docker), web Vite `:5185` proxy `/api` → `:8096`, code cây làm việc sau 4
nit. Trình duyệt Playwright, đăng nhập `qaadmin` (tài khoản của test tích hợp). Ảnh chụp trong scratchpad của phiên QA:
`C:\Users\Admin\AppData\Local\Temp\claude\c6fb7ee7416511eb\031c0eab-bd2c-41c1-a1e3-f3288b0292ad\scratchpad\shots\`
(`sc-dialog-doctor.png`, `sc-dialog-doctor-saved.png`, `sc-preview.png`, `sc-narrow.png`).

| TC | Kết quả | Ghi chú |
|---|---|---|
| TC-29 Bác sĩ | Đạt (xem L-01) | Tiêu đề "Hồ sơ nhân viên · BS. Trần Minh Khoa"; phần đầu ảnh lớn, họ tên, tag Bác sĩ + Đang làm việc, "Chuyên khoa Cơ xương khớp" sau khi lưu; có nhóm Chuyên môn và Chứng chỉ & bằng cấp |
| TC-30 Lễ tân | Đạt | Không có nhóm Chuyên môn; thêm ảnh "Chứng nhận lễ tân" thì thẻ hiện ngay |
| TC-31 Trống | Đạt | "Chưa có giấy tờ nào" + nút Thêm giấy tờ |
| TC-32 Chưa có hồ sơ (BS. Lê Thu Hà) | Đạt | Tag "Chưa có hồ sơ"; "Lưu hồ sơ nhân viên trước để thêm giấy tờ.", không có nút thêm |
| TC-33 Thiếu thông tin | Đạt | Lưu khi trống: "Chọn loại giấy tờ", "Nhập tên giấy tờ", "Chọn file giấy tờ" tại ô; bộ đếm 0/150 |
| TC-34 Thêm PNG + PDF | Đạt | Thẻ hiện ngay, mới nhất trước; ảnh có thumbnail, PDF có icon "PDF"; tag loại, tên, "Tải lên 30/11/2026"; không cần Sửa/Lưu |
| TC-35 File sai | Đạt | `.txt`: "Chỉ nhận ảnh JPG, PNG, WEBP hoặc PDF"; PDF 11 MB: "File tối đa 10 MB" (chặn phía client) |
| TC-36 Xem | Đạt (nit N-01) | Ảnh mở xem phóng to (blob), lướt trái/phải giữa 2 ảnh, Esc đóng preview mà không đóng dialog; PDF mở tab mới (blob) |
| TC-37 Xoá | Đạt | Popconfirm "Xoá giấy tờ này?"; Hủy thì thẻ còn; Xoá thì thẻ mất; gọi lại `/api/admin/staff-documents/128/file` → 404 `DOCUMENT_NOT_FOUND`; file còn lại 200 `image/png`, `Cache-Control: no-store, private`; không token → 401 |
| TC-38 Sửa | Đạt | Hủy trả giá trị cũ; Lưu chuyên khoa / học vị / số CCHN / ảnh đại diện → hiện đúng ở chế độ xem; số CCHN trùng → "Số chứng chỉ hành nghề đã tồn tại" tại ô, vẫn ở chế độ sửa |
| TC-39 Giao diện | Đạt (xem L-01) | Rộng 480 px: thân cuộn (735 > 560 px, `overflow-y: auto`), nút chân trong khung nhìn; không phần tử nào có box-shadow. Console: chỉ lỗi mạng mong đợi (401/404/409 do ca thử), không lỗi React |
| TC-40 Trang chủ | Đạt (mức API) | `/api/public/doctors` trả `avatarUrl` mới của bác sĩ vừa sửa; ảnh `/api/public/files/site/…png` → 200 `image/png` |

**Lỗi mở**

- **L-01 (nhỏ, giao diện — AC-14 / design §5):** nhóm "Chuyên môn" ở dialog rộng 720 px hiện **3 cặp nhãn–giá trị mỗi
  hàng** thay vì 2 cột như design; giá trị bị bẻ dòng khó đọc ("Cơ xương khớp" thành 3 dòng, "QA-CCHN-001" bẻ ở dấu
  gạch). Nguyên nhân: `StaffProfileDialog.tsx:136` `column={{ xs: 1, sm: 2 }}`; `Descriptions` của Ant Design không có giá
  trị cho `md`/`lg`/`xl`/`xxl` nên lấy mặc định 3. Sửa: khai đủ breakpoint (vd `{ xs: 1, sm: 2, md: 2, lg: 2, xl: 2, xxl: 2 }`).
  Ảnh: `sc-dialog-doctor-saved.png`.

**Nit (không chặn)**

- **N-01:** thứ tự lướt ảnh trong preview theo thứ tự thẻ được tạo trong phiên, không theo lưới: bấm thẻ đầu (mới nhất)
  hiện "2 / 2". Lướt vẫn đủ ảnh.
- **N-02:** ô "Học hàm / học vị" và "Số chứng chỉ hành nghề" ở chế độ sửa không có tên truy cập (label/aria-label).

Lượt 1 chạy thật: FAILED vì L-01.

**Lượt 2 (2026-11-30, sau khi phiên task sửa L-01 + N-02; N-01 được chấp nhận, không sửa):** kiểm lại trên cùng môi
trường QA.
- TC-29: dialog rộng 720 px, nhóm "Chuyên môn" còn 2 cặp nhãn–giá trị mỗi hàng; "Cơ xương khớp", "QA-CCHN-001" nằm
  trên một dòng. Ảnh: `sc-l01-fixed.png`. **Đạt** — L-01 đóng.
- TC-39: rộng 480 px thì mỗi hàng 1 cặp, thân cuộn (735 > 560 px), nút chân trong khung nhìn, 0 phần tử có box-shadow.
  **Đạt**.
- N-02: chế độ Sửa có `input[aria-label="Học hàm / học vị"]` và `input[aria-label="Số chứng chỉ hành nghề"]`. Đóng.

**Verdict: PASSED** — test tự động xanh (64/64), mọi AC ánh xạ tới test, chạy thật không còn lỗi mở. Đã chấp nhận:
N-01 (thứ tự lướt ảnh), request > 11 MB bị Tomcat cắt kết nối (giữ `max-swallow-size` mặc định). Baseline đỏ của
`ClinicCatalogIntegrationTest` trên DB `qa_*` mới là lỗi có sẵn, phiên task ghi vào `KNOWN_FLAKY.txt`.
