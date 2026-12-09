# CODE REVIEW REPORT: Khu Bác sĩ — Lô 1 (D3, D1, D2, D5)

- **Verdict:** REQUEST CHANGES
- **Reviewer:** Code Reviewer (Independent Subagent)
- **Diff:** `main..working-tree` — Lô 1 (`V40`, `booking`, `emr`, `pharmacy`, `aftercare`, `system`, `web/src/features/doctor`)

## 1. Điểm tốt (What Works)

- Tuân thủ 100% ranh giới modular monolith: không gọi chéo repository, đồ thị phụ thuộc một chiều không vòng lặp (`emr → pharmacy → booking → clinic/patient/schedule → system`).
- Mọi service trả DTO record ngay trong `@Transactional` (`open-in-view: false` an toàn), `V40__doctor_core.sql` khớp 100% với 4 entity JPA.
- Giao diện `web/src/features/doctor` dùng 100% token `var(--ms-*)`, phẳng không `box-shadow`, toàn bộ kiểu TypeScript ở `doctor/api.ts` khớp 1-1 với DTO backend.

### Nghi ngờ đã loại trừ

| Nghi ngờ | Cách xác minh | Kết luận |
|---|---|---|
| `LazyInitializationException` ở `PrescriptionItem.drug` / `substituteDrug` | Đọc `PrescriptionRepository.findItems` & `findIssuedItemsForAppointments` | Đã `join fetch` đủ cả hai quan hệ trong `@Transactional` |
| Lộ file `private/lab/` qua endpoint công khai | Đọc `FileController.java:37-43` | Endpoint công khai khóa cứng prefix `site/` và chặn `..` |

## 2. Rủi ro & Điểm cần cải thiện (Real Risks & Improvements)

### ⚠️ Major 1 — `PrescriptionPanel.tsx:252` & `DoctorPrescriptionDtos.java:27`: Không thể xóa hết thuốc trong đơn nháp để hoàn tất khám không kê đơn
- **Hiện trạng:** `SavePrescriptionRequest.items` gắn `@NotEmpty` và nút "Lưu nháp đơn" bị disable khi `rows.length === 0`.
- **Rủi ro thực tế:** Một khi đã lưu nháp 1 thuốc rồi muốn bỏ hết thuốc để không kê đơn, bác sĩ bị kẹt vĩnh viễn ở lỗi `409 PRESCRIPTION_NOT_SIGNED` khi bấm "Hoàn tất & Ký bệnh án".
- **Impact:** Chặn luồng hoàn tất khám (AC-17).
- **Đề xuất:** Cho phép lưu danh sách thuốc rỗng (hoặc xóa đơn nháp `DRAFT`) ở cả BE và FE.

### ⚠️ Major 2 — `DoctorQueueService.java:305,345` & `V40__doctor_core.sql:7`: Ca `IN_PROGRESS` tồn đọng từ ngày trước gây kẹt `409 DOCTOR_BUSY` vĩnh viễn
- **Hiện trạng:** `ensureNotBusy` và unique index `uq_appointment_doctor_in_progress` kiểm toàn bảng không theo ngày, nhưng `board(today)` chỉ lấy ngày hôm nay và `lockOwnedToday` chặn thao tác trên ca ngày cũ (`400 NOT_TODAY`).
- **Rủi ro thực tế:** Quên đóng 1 ca cuối ngày hôm trước sẽ khiến ngày hôm sau bác sĩ không thấy ca đó trên bảng nhưng không thể gọi bất kỳ bệnh nhân mới nào.
- **Impact:** Khóa cứng toàn bộ hoạt động gọi khám ngày tiếp theo của bác sĩ.
- **Đề xuất:** Hiển thị kèm mọi ca `IN_PROGRESS` tồn đọng từ ngày cũ trên `DoctorQueueBoard` và cho phép bác sĩ hoàn tất ký bệnh án hoặc đánh dấu `NO_SHOW` cho ca `IN_PROGRESS` tồn đọng đó.

### ⚠️ Major 3 — `DoctorEmrController.java:101,120,130` & `DoctorEmrService.java:242,268,279`: Thiếu kiểm tra hồ sơ bác sĩ hoạt động, quyền xem file CLS ca chưa ký và thiếu `AuditLog` khi xem chi tiết bệnh án
- **Hiện trạng:** `labFile` và `recordDetail` không nhận `AuthUser`, không kiểm tra `requireDoctorStaff` (cho phép `DOCTOR` có `staff.active=false`), không chặn bác sĩ khác xem file CLS của ca `IN_PROGRESS` chưa ký, và `recordDetail` không ghi `AuditLog` `RECORD_VIEW`.
- **Rủi ro thực tế:** Lộ tệp xét nghiệm ca đang khám cho bác sĩ không phụ trách và bỏ sót nhật ký truy cập y tế (trái AC-02, AC-25).
- **Impact:** Lỗ hổng phân quyền ngang trên `/api/doctor/lab-orders/{id}/file` và thiếu dòng `audit_log` khi mở `GET /api/doctor/emr/records/{id}`.
- **Đề xuất:** Truyền `AuthUser` vào mọi endpoint EMR/file, kiểm `ADMIN` hoặc `requireDoctorStaff`, kiểm quyền phụ trách khi bệnh án chưa ký và ghi `AuditLog` `RECORD_VIEW` khi mở bệnh án/file đã ký.

### ⚠️ Major 4 — `DoctorQueueService.java:137,189,245`: Chuyển phòng / đánh dấu vắng mặt khi ca đã ký đơn thuốc (`SIGNED`/`DISPENSED`) và sót `designated = false`
- **Hiện trạng:** `transferDoctor` và `markNoShow` chưa chặn khi lượt khám đã có đơn thuốc `SIGNED`/`DISPENSED` hoặc bệnh án đã ký; khi chuyển phòng chưa đặt `a.setDesignated(false)`.
- **Rủi ro thực tế:** Chuyển phòng sau khi bác sĩ A đã ký đơn làm khóa đơn 1-1 ở bác sĩ B, sai tên bác sĩ kê đơn ở màn duyệt thay thế và giữ cờ "Chỉ định BS" sai ở phòng mới.
- **Impact:** Sai lệch dữ liệu đơn thuốc và cờ chỉ định giữa 2 bác sĩ.
- **Đề xuất:** Chặn `409` ở `transferDoctor`/`markNoShow` nếu lượt khám đã ký bệnh án hoặc đã ký/cấp đơn thuốc; đặt `a.setDesignated(false)` khi chuyển phòng; ẩn nút Chuyển phòng trên `VisitPage` khi đơn thuốc đã ký.

### ⚠️ Major 5 — `DoctorPrescriptionService.java:129`, `DoctorQueueService.java:174,268`, `V40__doctor_core.sql`: N+1 query ở `historyForCopy` / `transferOptions` và thiếu index `substitute_status`
- **Hiện trạng:** `historyForCopy` lặp `requireVisitContext` + `findItems` (`6 + 3N` SQL); `transferOptions` lặp gọi `slots` cho từng bác sĩ; `DoctorLayout` poll `/api/doctor/substitutions?status=PENDING` mỗi 30s không có index.
- **Impact:** 36 câu SQL cho 10 đơn cũ; quét bảng `prescription_item` mỗi 30s/tab bác sĩ.
- **Đề xuất:** Gom batch `visitContextsByIds` + `findIssuedItemsForAppointments` (`O(1)` SQL), gom batch `findTakenStartAtForDoctors` ở `transferOptions`, bỏ `findById` thừa ở `requireVisitContext`, và thêm partial index `idx_prescription_item_substitute_status` vào `V40`.

### ⚠️ Major 6 — `DoctorEmrService.java:122,147,364`, `DoctorPrescriptionService.java:83` & `VisitPage.tsx:204`: Lỗi sinh hiệu chưa trả theo từng trường, lọt `"NaN"`, và đua tạo 1-1 khi click đúp lưu nháp
- **Hiện trạng:** `Double.parseDouble("NaN")` lọt qua phép so `< min || > max`; lỗi sinh hiệu/ngày tái khám không trả `fields` chi tiết như AC-13; `saveRecordDraft`/`saveDraft`/`completeAndSign` chưa khóa `Appointment` trước khi insert 1-1.
- **Impact:** Click đúp lưu nháp lần đầu có thể nổ `500 DataIntegrityViolationException`; nhập `"NaN"` lưu thẳng vào JSONB `vital_signs`.
- **Đề xuất:** Khóa dòng `Appointment` (`lockById`) ngay đầu `saveRecordDraft`/`completeAndSign`/`saveDraft`/`signPrescription`; dùng `Double.isFinite`, gom toàn bộ lỗi theo từng trường vào `ApiException` (`fields`) và thêm rules/map `fieldErrors` trên `Form` của `VisitPage.tsx`.

### ⚠️ Major 7 — `PrescriptionPanel.tsx:76` & `DoctorEmrService.java:255`: Lệch điều kiện độ dài tên thuốc FE vs BE và `createCarePlan` chưa kiểm ca `IN_PROGRESS`
- **Hiện trạng:** FE thiếu điều kiện `nName.length >= 3` khi `tk.includes(nName)` và bỏ qua `prescription.warnings` từ BE; `POST /api/doctor/patients/{patientId}/care-plans` chưa kiểm bác sĩ đang có lượt khám `IN_PROGRESS` với bệnh nhân đó (AC-16).
- **Đề xuất:** Đồng bộ công thức cảnh báo FE với BE + hiển thị `prescription.warnings`, và kiểm bác sĩ đang khám `IN_PROGRESS` bệnh nhân khi lập `CarePlan`.

> **Nits — không block:**
> - `QueueDisplayPage.tsx:28`: đưa gọi `/public/specialties` vào `doctor/api.ts`.
> - `SubstitutionsPage.tsx:31` & `PrescriptionPanel.tsx:138`: invalidate thêm `['doctor', 'visit']` và reset `overrideReason` khi `prescription == null`.
> - `QueuePage.tsx:37` & `QueueEventHub.java:40`: tắt `refetchInterval` khi `DOCTOR_PROFILE_REQUIRED` và giới hạn kết nối SSE công khai theo IP.

## 3. Kết luận

Kiến trúc, phân tách module và UI rất sạch, nhưng cần xử lý 7 lỗi Major về khóa đồng thời, phân quyền xem file CLS, chống kẹt trạng thái qua ngày/đơn nháp, và tối ưu N+1 trước khi chuyển sang QA.
