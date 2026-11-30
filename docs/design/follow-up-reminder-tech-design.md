# TECHNICAL DESIGN: Nhắc tái khám

> **Sửa sau duyệt (Q1):** V26 đã bỏ `patient.relation`, một tài khoản tối đa một hồ sơ. Bỏ `relation`/`ownerName` khỏi
> `FollowUpRow` và `payload`; prefill đặt lịch luôn là widget chính đặt cho mình + ngày (không còn nhánh `forOther`).
> Query read-model đặt ở repository mới `emr/repository/FollowUpQueryRepository` (không sửa `MedicalRecordRepository`,
> file đang thuộc task `patient-medical-profile`).

- **Spec:** `docs/tasks/follow-up-reminder-ba-spec.md` (Đã phê duyệt)
- **Target Component/Layer:** Fullstack — backend module `emr` (read-model + gửi nhắc), module `notification` (lưu/đọc
  thông báo trong ứng dụng); web khu `admin` (trang mới) và khu `patient` (chuông), chỉnh nhỏ `landing` (chọn sẵn khi
  đặt lịch).

## 1. Yêu cầu cốt lõi → đánh đổi → quyết định

| Yêu cầu | Đánh đổi | Quyết định |
|---|---|---|
| Lễ tân + admin cùng dùng (AC-02/03) | `/api/admin/**` bị SecurityConfig khoá cho ADMIN | Đặt API dưới `/api/reception/follow-ups`, `@PreAuthorize("hasAnyRole('ADMIN','RECEPTIONIST')")` — đúng tiền lệ `ReceptionAppointmentController` |
| Danh sách lọc/tìm/phân trang trên dữ liệu của 5 module | Gọi service từng module rồi ghép trong RAM → không phân trang/tìm được | Một native query read-model trong `MedicalRecordRepository`, chỉ ĐỌC, join `patient/users/appointment/staff/specialty/notification` — ngoại lệ có chủ đích đã dùng ở `AppointmentRepository` (ghi chú y hệt). Mọi thao tác ghi đi qua service module sở hữu |
| Lưu "đã nhắc" theo từng lần hẹn (AC-19) | Bảng riêng `follow_up_reminder` vs tái dùng `notification` | Tái dùng `notification`: thêm `type` + `ref_id` (= `medical_record.appointment_id`). Bệnh án đã ký thì khoá sửa → mỗi lần hẹn tái khám ứng đúng một `ref_id`; bệnh án mới = `ref_id` mới ⇒ trạng thái nhắc tự reset. Không thêm bảng |
| Bệnh nhân nhận trong ứng dụng (GĐ-05) | Bảng hiện chỉ có kênh PUSH/ZALO/SMS, không có cờ đã đọc | Thêm kênh `IN_APP`, cột `read_at`, `payload`; thông báo IN_APP ghi thẳng `status='SENT'`, `sent_at=now()` (không qua hàng đợi) |
| "Đặt lịch" chọn sẵn hồ sơ (AC-25) | BookingWidget không có khái niệm "hồ sơ": chỉ có *đặt cho mình* hoặc *đặt cho người khác* (tên + SĐT) | Hồ sơ `SELF` → widget chính, chọn sẵn ngày. Hồ sơ người thân → mở "Đặt lịch cho người khác" điền sẵn họ tên + SĐT hồ sơ (backend khớp hồ sơ theo SĐT như hiện tại) + ngày. Truyền qua `navigate('/', { state })`, **không** đưa tên/SĐT lên URL |

## 2. Database Schema Changes

Migration mới (dev `git fetch` rồi lấy số kế tiếp trên `origin/main`; hiện cao nhất là V31 — task
`patient-medical-profile` đang chạy song song có thể chiếm V32, kiểm lại lúc commit):

**`V{n}__notification_in_app.sql`** — chỉ sửa bảng `notification` (chưa có code nào ghi/đọc, an toàn):

| Thay đổi | Chi tiết |
|---|---|
| CHECK `channel` | thêm `'IN_APP'` (drop + add constraint; cột `VARCHAR(5)` → `VARCHAR(8)`) |
| `type VARCHAR(20)` | NULL được (bản ghi cũ), giá trị đầu tiên `FOLLOW_UP`; CHECK `type IN ('FOLLOW_UP')` để mở rộng sau |
| `ref_id BIGINT` | id đối tượng gốc; với `FOLLOW_UP` = `medical_record.appointment_id`. Không FK (đa hình) |
| `payload JSONB` | dữ liệu dựng nút hành động: `{patientId, patientName, patientPhone, relation, followUpDate}` |
| `read_at TIMESTAMPTZ` | NULL = chưa đọc |
| `created_by_user_id BIGINT REFERENCES users(id)` | người gửi (audit, không hiện UI — GĐ-04) |
| Index | `idx_notification_inbox (user_id, created_at DESC) WHERE channel = 'IN_APP'`; `idx_notification_ref (type, ref_id)` |

Entity `Notification`: thêm `Channel.IN_APP`, các field trên (`payload` map JSONB như `MedicalRecord.vitalSigns`).

Index phục vụ danh sách: `CREATE INDEX idx_medical_record_follow_up ON medical_record (follow_up_date) WHERE signed_at
IS NOT NULL AND follow_up_date IS NOT NULL` (cùng migration).

**`V{n+1}__follow_up_reminder_mock.sql`** (memory "mock data vào Flyway", idempotent): vài bệnh án đã ký có
`follow_up_date` = hôm nay, +3, +6 ngày, −5 ngày (quá hạn), một hồ sơ không tài khoản, một hồ sơ người thân, một bệnh nhân
đã đặt lịch sau đó (phải bị ẩn). Dùng ngày tương đối `CURRENT_DATE + n` để dữ liệu còn đúng khi chạy muộn.

## 3. Processing Flow / Sequence

### 3.1 Danh sách (AC-04..AC-14)

`FollowUpPage` → `GET /api/reception/follow-ups?from&to&q&page&size` → `FollowUpReminderService.list` (emr) →
`MedicalRecordRepository.searchFollowUps` + `countFollowUps` + `countFollowUpSummary`.

Điều kiện đủ (một CTE dùng chung cho list / count / gửi):

```
mr.signed_at IS NOT NULL AND mr.follow_up_date BETWEEN :from AND :to           -- AC-06, AC-10
AND p.merged_into_id IS NULL                                                     -- AC-10
AND NOT EXISTS (bệnh án đã ký khác của cùng patient có a2.visit_date > a.visit_date
                 hoặc cùng ngày mà appointment_id lớn hơn)                       -- AC-08: chỉ bệnh án gần nhất
AND NOT EXISTS (appointment b WHERE b.patient_id = a.patient_id
                 AND b.visit_date > a.visit_date AND b.status <> 'CANCELLED')   -- AC-09, GĐ-01
AND (:q = '' OR p.full_name ILIKE :qLike OR p.phone LIKE :qPrefix OR p.patient_code = :qCode)  -- AC-07, cùng kiểu ROW_FILTER
ORDER BY mr.follow_up_date, p.full_name, p.id                                     -- AC-04
```

Cột trả về (`FollowUpRow` record): `recordId` (= appointment_id bệnh án), `patientId`, `patientCode`, `patientName`,
`dateOfBirth`, `gender`, `phone`, `relation`, `hasAccount`, `accountEmail`, `ownerName` (khi relation ≠ SELF),
`followUpDate`, `visitDate`, `bookingCode`, `doctorName`, `specialtyName`, `icd10Code`, `diagnosis`, `advice`,
`remindCount`, `lastRemindedAt` (subquery `notification WHERE type='FOLLOW_UP' AND ref_id = mr.appointment_id`). Nhãn
"Quá hạn N ngày"/"Hôm nay" và tuổi tính ở web từ `followUpDate`/`dateOfBirth` so với ngày phòng khám.

Response: `FollowUpList(Page<FollowUpRow> page, long withAccount, long remindedWithAccount)` — hai số đếm trên **toàn bộ
kết quả lọc** (AC-12, AC-16). `from`/`to` mặc định ở web (hôm nay → +7, theo `Asia/Ho_Chi_Minh`); backend bắt buộc cả hai,
`from > to` hoặc khoảng > 366 ngày → `ApiException` 400 `INVALID_RANGE`.

### 3.2 Gửi nhắc (AC-15..AC-21)

`POST /api/reception/follow-ups/remind`, body `RemindRequest`:

```
{ recordIds: [..] | null,            // chế độ chọn (AC-15/17); tối đa 200
  filter: { from, to, q } | null,    // chế độ "Gửi tất cả" (AC-16); đúng một trong hai
  includeReminded: boolean }         // false = bỏ qua người đã nhắc lần hẹn này
```

`FollowUpReminderService.remind(me, req)` — `@Transactional`:

1. Lấy lại các dòng đủ điều kiện **tại thời điểm gửi** bằng CTE ở 3.1: chế độ chọn → lọc `mr.appointment_id IN
   (:ids)` và **bỏ điều kiện khoảng ngày** (chỉ cần còn trong diện tái khám); chế độ tất cả → theo `filter`. Giới hạn 1000
   dòng; vượt → 400 `TOO_MANY` "Thu hẹp bộ lọc".
2. Bỏ dòng `hasAccount = false`, và dòng đã nhắc nếu `includeReminded = false`. id được chọn mà không có trong kết quả
   bước 1 → đếm `skipped` (AC-20).
3. Với mỗi dòng: dựng nội dung theo mẫu cố định (GĐ-06)
   `"Nhắc tái khám: {patientName} có hẹn tái khám ngày {dd/MM/yyyy} theo chỉ định của BS {doctorName} – {specialtyName}. Vui lòng đặt lịch để được khám đúng hẹn."`
   rồi gọi `NotificationService.sendInApp(userId=owner_user_id, type=FOLLOW_UP, refId=recordId, content, payload, createdBy=me.id())`
   — service module `notification`, không gọi repository chéo. Một hồ sơ một thông báo (AC-18).
4. Trả `RemindResult(sent, skipped)`.

Web: chế độ chọn — nếu trong dòng chọn có `remindCount > 0` thì `Modal.confirm` "M bệnh nhân đã được nhắc trước đó, vẫn
gửi lại?" → gửi `includeReminded=true`; không có thì xác nhận thường. Chế độ tất cả — modal hiện `withAccount`,
`remindedWithAccount`, checkbox "Gửi lại cho cả người đã nhắc" (mặc định tắt). Xong: `message.success("Đã gửi X thông
báo" + (skipped ? ", bỏ qua Y" : ""))`, invalidate query danh sách, xoá lựa chọn. Nút khoá khi đang gửi (chống bấm đúp).

### 3.3 Chuông khu bệnh nhân (AC-22..AC-28)

Module `notification`, controller `PatientNotificationController` `/api/patient/notifications`,
`@PreAuthorize("hasRole('PATIENT')")`, mọi truy vấn lọc `user_id = me.id() AND channel = 'IN_APP'` (AC-26):

| Endpoint | Mô tả |
|---|---|
| `GET /api/patient/notifications?page&size=20` | `Page<NotificationItem(id, type, content, createdAt, read, payload)>` mới nhất trước |
| `GET /api/patient/notifications/unread-count` | `{count}` |
| `POST /api/patient/notifications/read` body `{ids:[..]}` | set `read_at = now()` cho id thuộc `me` và đang NULL; id không thuộc `me` bị lờ đi (không lộ tồn tại) |

Web: `NotificationBell` (`features/patient/components`) đặt trong `right` của `SiteNav` cạnh `UserMenu` trong
`PatientLayout`. `useQuery(['notifications','unread'])` với `refetchOnWindowFocus` và refetch khi `pathname` đổi (AC-28);
huy hiệu Ant `Badge` `overflowCount={9}` (AC-22). Bấm → `Popover` tải trang đầu; khi tải xong gọi `read` với id chưa đọc
đang hiện rồi invalidate `unread` (AC-24, GĐ-07). Trống → "Chưa có thông báo" (AC-27). Thông báo `FOLLOW_UP` có nút "Đặt
lịch":

```
navigate('/', { state: { bookingPrefill: { date: followUpDate >= today ? followUpDate : null,
                                           forOther: relation !== 'SELF', name, phone } } })
```

`LandingLayout` đọc `location.state.bookingPrefill`, cuộn tới `#dat-lich`, truyền `prefill` vào `BookingWidget`
(widget chính khi `forOther=false`; mở hộp "Đặt lịch cho người khác" điền sẵn khi `forOther=true`), rồi
`navigate(pathname, { replace: true, state: null })` để F5 không điền lại. Không có prefill → hành vi cũ giữ nguyên.

### 3.4 Web khu admin

- `features/admin/followup/FollowUpPage.tsx` + `api.ts` + type; route `follow-ups` trong `AdminRoutes.tsx` (lazy như
  các trang khác).
- `AdminLayout.tsx`: mục `{ key: '/admin/follow-ups', icon: <BellOutlined />, label: 'Nhắc tái khám' }` ngay sau "Lịch
  làm việc"; thêm `FOLLOW_UPS` vào `RECEPTIONIST_PAGES` (AC-01/02).
- Bảng Ant `Table` `rowSelection` với `getCheckboxProps: r => ({ disabled: !r.hasAccount })` (AC-14); bộ lọc
  `RangePicker` + nút nhanh "7 ngày tới", "Quá hạn (30 ngày qua)" + ô tìm; đầu bảng "Tổng N · Có tài khoản M" (AC-12); cột
  lời dặn rút gọn + `expandable` xem đủ (AC-13). Màu chỉ dùng `var(--ms-*)`.

## 4. API Contract Overview

| Method | Path | Role | Request | Response |
|---|---|---|---|---|
| GET | `/api/reception/follow-ups` | ADMIN, RECEPTIONIST | `from`, `to` (ISO date, bắt buộc), `q`, `page`, `size` (≤100) | `FollowUpList` |
| POST | `/api/reception/follow-ups/remind` | ADMIN, RECEPTIONIST | `RemindRequest` | `RemindResult{sent, skipped}` |
| GET | `/api/patient/notifications` | PATIENT | `page`, `size` | `Page<NotificationItem>` |
| GET | `/api/patient/notifications/unread-count` | PATIENT | — | `{count}` |
| POST | `/api/patient/notifications/read` | PATIENT | `{ids: Long[]}` (≤100) | 204 |

Lỗi theo chuẩn `{code, message, fields}`: `INVALID_RANGE`, `TOO_MANY`, validation (`recordIds` và `filter` đều null/đều có).

## 5. Permission Model

| Ai | Được |
|---|---|
| ADMIN, RECEPTIONIST | Xem danh sách tái khám, gửi nhắc (mức controller + menu web) |
| DOCTOR, PHARMACIST, PATIENT | 403 ở hai endpoint reception (AC-03); không thấy menu |
| PATIENT | Xem/đánh dấu đọc **chỉ** thông báo `user_id = me.id()` |
| Chưa đăng nhập | 401 mọi endpoint trên |

## 6. Risks & Edge Cases

| Rủi ro | Xử lý |
|---|---|
| Danh sách lệch lúc gửi (AC-20) | Bước 1 của 3.2 tính lại điều kiện trong transaction; id mất điều kiện → `skipped` |
| Hai người gửi cùng lúc → bệnh nhân nhận trùng | Chấp nhận (gửi lại được phép theo GĐ-04); UI khoá nút khi đang gửi. Không khoá DB |
| Lịch `NO_SHOW` sau buổi khám vẫn tính là "đã đặt" (spec AC-09 chỉ loại `CANCELLED`) | Làm đúng spec; ghi để TL/BA cân nhắc — bệnh nhân bỏ lịch sẽ biến khỏi danh sách |
| Hai bệnh án đã ký cùng ngày cho một bệnh nhân | Tie-break `appointment_id` lớn hơn là gần nhất |
| Tài khoản đổi chủ / gỡ liên kết hồ sơ sau khi gửi | Thông báo đã gửi giữ nguyên `user_id` cũ; lần gửi sau dùng `owner_user_id` hiện tại |
| Lộ dữ liệu cá nhân qua URL | Prefill đặt lịch qua router state, không query string |
| Truy vấn chậm khi `medical_record` lớn | Index partial `follow_up_date`; NOT EXISTS dùng `idx_appointment_patient` sẵn có. Khoảng ngày giới hạn 366 ngày |
| Trùng số version migration với task song song | Dev `git fetch` và đặt số ngay trước commit; CI báo trùng |
| Bản ghi `notification` cũ (nếu có) không có `type` | Cột NULL được; inbox chỉ đọc `channel='IN_APP'` |

## 7. Truy vết AC → thiết kế

| AC | Ở đâu |
|---|---|
| 01, 02 | 3.4 menu + `RECEPTIONIST_PAGES` |
| 03 | 4/5 `@PreAuthorize` |
| 04–12 | 3.1 CTE, count, response |
| 13, 14 | 3.1 cột + 3.4 bảng |
| 15–21 | 3.2 |
| 22–28 | 3.3 |

## 8. Phạm vi file dự kiến

Backend: migration ×2; `notification/{domain/Notification, repository/NotificationRepository, service/NotificationService,
dto/NotificationDtos, web/PatientNotificationController}`; `emr/{repository/MedicalRecordRepository,
service/FollowUpReminderService, dto/FollowUpDtos, web/ReceptionFollowUpController}`; test service + integration.
Web: `admin/{layout/AdminLayout, AdminRoutes, followup/*}`; `patient/{layout/PatientLayout, components/NotificationBell,
api}`; `landing/{LandingLayout, components/BookingWidget}`.
