# TEST CASES: Nhắc tái khám (`follow-up-reminder`)

- **Verdict:** Test tự động PASSED (64/64 sau khi dọn dữ liệu sót của test cũ). Chạy thật không có lỗi mở nhưng **chưa kiểm được** chuông khi có thông báo (AC-22/23/24/28) và bấm "Đặt lịch" thật trong chuông (AC-25 chỉ mô phỏng) — xem §2e. Phiên task quyết PASSED hay chạy bổ sung.
- **Kịch bản:** phiên task DUYỆT 2026-11-30 (kèm diff); bổ sung TC-57..59 hồi quy diff landing
- **Reviewer:** QA Engineer (session QA, mô hình Phiên task)
- **Nguồn:** BA spec `docs/tasks/follow-up-reminder-ba-spec.md` (28 AC, GĐ-01..08), design
  `docs/design/follow-up-reminder-tech-design.md`, TL review `docs/reviews/design-review-follow-up-reminder.md` (AI-6).
- **Phạm vi:** chỉ chức năng mới + chỗ bị ảnh hưởng (menu/chặn trang lễ tân ở `AdminLayout`, header khu `/me/*`, đặt
  lịch không prefill). Không chạy cả bộ.

## 1. Chuẩn bị dữ liệu (dựng bằng các bước của luồng, không seed ngay trước lệnh gọi HTTP)

Fixture integration trên DB `qa_follow_up_reminder`; ngày tính tương đối từ "hôm nay" giờ `Asia/Ho_Chi_Minh` (T = hôm nay).

| Mã | Hồ sơ | Tài khoản | Bệnh án / lịch | Kỳ vọng trong khoảng [T, T+7] |
|---|---|---|---|---|
| P1 | An | U1 | ký, hẹn T+3 | có |
| P2 | Bình | U2 | ký, hẹn T+3 | có |
| P3 | Chi | không | ký, hẹn T | có, `hasAccount=false` |
| P4 | Dũng | U4 | bệnh án cũ ký hẹn T+2, bệnh án mới hơn ký **không** hẹn | không (AC-08) |
| P5 | Em | U5 | ký hẹn T+1, sau đó có lịch `BOOKED` ngày > ngày khám | không (AC-09) |
| P6 | Giang | U6 | ký hẹn T+1, lịch sau đó đã `CANCELLED` | có (AC-09) |
| P7 | Hà | U7 | bệnh án **chưa ký**, hẹn T+2 | không (AC-10) |
| P8 | Khánh | U8 | ký hẹn T+2, hồ sơ `merged_into_id` ≠ NULL | không (AC-10) |
| P9 | Lan | U9 | ký hẹn T−5 | chỉ có trong khoảng quá hạn (AC-06) |
| P10 | Minh | U10 | hai bệnh án ký cùng `visit_date`, id lớn hơn hẹn T+4 | có, dùng bệnh án id lớn hơn (tie-break) |

Mỗi tài khoản tối đa một hồ sơ (V26 bỏ `patient.relation` — spec sửa Q1). Tài khoản vai trò: `admin`, `letan` (RECEPTIONIST), `bacsi` (DOCTOR), `duocsi` (PHARMACIST), U1/U4… (PATIENT), ẩn danh.

## 2. Test Cases

### 2.1 Menu và phân quyền

| ID | Scenario | Expected |
|---|---|---|
| TC-01 | `admin` mở `/admin`, xem sidebar; bấm "Nhắc tái khám" | Mục "Nhắc tái khám" (icon chuông) ngay dưới "Lịch làm việc"; URL `/admin/follow-ups`, mục được tô sáng; các mục cũ (Lịch hẹn … Bảng giá) còn đủ |
| TC-02 | `letan` mở `/admin` | Sidebar đúng 3 mục theo thứ tự: Lịch hẹn, Lễ tân, Nhắc tái khám; mở được `/admin/follow-ups` |
| TC-03 | Hồi quy: `letan` gõ thẳng `/admin/staff`, `/admin/work-schedule`, `/admin/prices` | Vẫn bị chặn/đẩy về như trước task |
| TC-04 | HTTP: `letan` và `admin` gọi `GET /api/reception/follow-ups?from=T&to=T+7` | 200 |
| TC-05 | HTTP: `bacsi`, `duocsi`, bệnh nhân U1 gọi `GET /api/reception/follow-ups` và `POST /api/reception/follow-ups/remind` | 403; bảng `notification` không thêm dòng |
| TC-06 | HTTP: ẩn danh gọi 2 endpoint reception + 3 endpoint `/api/patient/notifications*` | 401; không tạo thông báo |
| TC-07 | HTTP: `letan`/`bacsi` gọi `GET /api/patient/notifications` | 403 (chỉ PATIENT) |

### 2.2 Danh sách đến hạn

| ID | Scenario | Expected |
|---|---|---|
| TC-08 | `GET ?from=T&to=T+7` trên fixture §1 | Đúng P3, P6, P1, P2, P10 — sắp `followUpDate` tăng dần, cùng ngày theo tên (P1 An trước P2 Bình); mỗi bệnh nhân một dòng |
| TC-09 | Biên khoảng: `from=to=T+3` | Có P1, P2 (tính cả hai đầu); `from=T+4,to=T+7` không có P1/P2 |
| TC-10 | Khoảng quá hạn `from=T−30,to=T−1` | Chỉ P9 |
| TC-11 | AC-08: P4 có bệnh án cũ hẹn T+2, bệnh án mới hơn không hẹn | P4 không có trong mọi khoảng |
| TC-12 | AC-09: P5 có lịch `BOOKED` sau ngày khám; P6 lịch sau đã `CANCELLED` | P5 ẩn, P6 hiện. (NO_SHOW coi như đã đặt — TL AI-8, chỉ ghi nhận) |
| TC-13 | AC-10: P7 chưa ký, P8 đã gộp | Cả hai không có |
| TC-14 | Tie-break P10: hai bệnh án ký cùng ngày | Dòng P10 lấy `recordId` lớn hơn, `followUpDate` = T+4 |
| TC-15 | Tìm `q`: "an" / "AN" (hoa thường), mã bệnh nhân P1, đầu SĐT P3, tên có dấu "Bình" và không dấu "binh" | Hoa thường, mã, SĐT, "Bình" lọc đúng; "binh" theo hành vi `ILIKE` như `ROW_FILTER` — chỉ ghi nhận kết quả, không bắt buộc khớp (phiên task chốt) |
| TC-16 | Khoảng không ai khớp (vd `from=T+100,to=T+101`) | `page.content` rỗng, `totalElements=0`, `withAccount=0`; UI: "Không có bệnh nhân đến hạn tái khám trong khoảng này", nút gửi vô hiệu |
| TC-17 | Phân trang `size=2` trên fixture | `totalElements=5`, 3 trang; `withAccount=4` (trừ P3) tính trên toàn bộ kết quả, không theo trang |
| TC-18 | Validation: thiếu `from`/`to`; `from > to`; khoảng 367 ngày; `size=101` | Thiếu ngày / `from > to` / 367 ngày → 400 `INVALID_RANGE`; `size=101` → **kẹp về 100** (không 400, theo code dev) |
| TC-19 | UI mở trang lần đầu | RangePicker = hôm nay → +7 ngày (giờ phòng khám); nút nhanh "Quá hạn (30 ngày qua)" đặt T−30 → T−1; "7 ngày tới" về mặc định; chọn được ngày quá khứ |

### 2.3 Thông tin dòng

| ID | Scenario | Expected |
|---|---|---|
| TC-20 | HTTP: dòng P2 | `patientName`, `patientCode`, `dateOfBirth`, `gender`, `phone` (SĐT hồ sơ), `hasAccount=true`, `accountEmail` của U2; không có `relation`/`ownerName`; `visitDate`, `doctorName`, `specialtyName`, `icd10Code`, `diagnosis`, `advice` của bệnh án gần nhất |
| TC-21 | HTTP: dòng P3 (không tài khoản) | P3 `hasAccount=false`, `accountEmail` null, `phone` = SĐT hồ sơ |
| TC-22 | UI: cột liên hệ / tái khám / buổi khám trước | Tuổi tính từ ngày sinh; liên hệ = SĐT hồ sơ + email tài khoản (P2); P3 nhãn "Không có tài khoản – liên hệ qua SĐT" và checkbox vô hiệu; P9 nhãn "Quá hạn 5 ngày"; P3 nhãn "Hôm nay"; lời dặn dài bị rút gọn, rê chuột / mở rộng dòng xem đủ |
| TC-23 | Trạng thái nhắc: chưa gửi / gửi 1 lần / gửi 2 lần | "Chưa nhắc" / "Đã nhắc HH:mm dd/MM/yyyy" / kèm "(2 lần)"; HTTP `remindCount`, `lastRemindedAt` khớp |

### 2.4 Gửi nhắc

| ID | Scenario | Expected |
|---|---|---|
| TC-24 | `POST remind {recordIds:[P1,P2], includeReminded:false}` | `sent=2, skipped=0`; 2 dòng `notification` `channel=IN_APP, type=FOLLOW_UP, status=SENT, sent_at≠null, read_at=null, ref_id=recordId`, `user_id` = U1 cho P1, U2 cho P2, `created_by_user_id=letan`; danh sách: P1, P2 `remindCount=1` |
| TC-25 | Nội dung (AC-18, GĐ-06) | Đúng mẫu "Nhắc tái khám: Bình có hẹn tái khám ngày dd/MM/yyyy theo chỉ định của BS … – …. Vui lòng đặt lịch…"; `payload` có `patientId, patientName, followUpDate` (chốt theo lớp dev khi có diff) |
| TC-26 | Gửi lại P1 với `includeReminded:false` | `sent=0`, P1 bị bỏ qua (đã nhắc) |
| TC-27 | Gửi lại P1 với `includeReminded:true` | `sent=1`; `remindCount=2`, `lastRemindedAt` mới hơn |
| TC-28 | `recordIds` có P3 (không tài khoản) | P3 không được gửi, tính vào `skipped`; không có dòng notification cho P3 |
| TC-29 | AC-20: chọn P6, sau đó P6 đặt lịch mới (`BOOKED`) trước khi gửi; chọn id P7 (không đủ điều kiện) và id không tồn tại | Cả lô không lỗi; `skipped` đếm đủ; chỉ dòng còn đủ điều kiện được gửi |
| TC-30 | AC-20: hồ sơ mất liên kết tài khoản (`owner_user_id=NULL`) giữa xem và gửi | Bỏ qua, `skipped` +1 |
| TC-31 | Chế độ chọn bỏ điều kiện khoảng ngày: gửi P9 (quá hạn) qua `recordIds` | Gửi được (chỉ cần còn trong diện tái khám) |
| TC-32 | Gửi tất cả `{filter:{from:T,to:T+7,q:''}, includeReminded:false}` sau TC-24 | Gửi cho P6, P10 (P1, P2 đã nhắc → bỏ qua; P3 không TK); `sent=2`; response list `remindedWithAccount=2` trước khi gửi |
| TC-33 | Gửi tất cả `includeReminded:true` | Gửi cho cả 4 hồ sơ có tài khoản |
| TC-34 | AC-19: P1 đã nhắc; tạo bệnh án mới ký cho P1 có hẹn khác | Dòng P1 dùng `recordId` mới, `remindCount=0` "Chưa nhắc" |
| TC-35 | Validation `RemindRequest`: cả `recordIds` và `filter` đều null / đều có; `recordIds=[]`; 201 id; chế độ tất cả > 1000 dòng (unit/mock) | 400 (`TOO_MANY` cho ca 1000), không 500, không tạo thông báo |
| TC-36 | UI chọn dòng: chưa chọn → "Gửi nhắc" vô hiệu; chọn 2 → "Gửi nhắc (2)" → xác nhận → toast "Đã gửi 2 thông báo"; dòng đổi "Đã nhắc …"; lựa chọn bị xoá |
| TC-37 | UI chọn có người đã nhắc → hộp "M bệnh nhân đã được nhắc trước đó, vẫn gửi lại?"; Huỷ → không gửi (không có request); Đồng ý → gửi tất cả dòng chọn |
| TC-38 | UI "Gửi tất cả" → modal hiện số có tài khoản trên toàn kết quả lọc + số đã nhắc; checkbox "Gửi lại cho cả người đã nhắc" mặc định tắt; xác nhận → toast "Đã gửi X thông báo, bỏ qua Y"; nút khoá khi đang gửi (bấm đúp không gửi 2 lần) |

### 2.5 Chuông khu bệnh nhân

| ID | Scenario | Expected |
|---|---|---|
| TC-39 | HTTP: U1 và U2 sau TC-24 gọi `unread-count` | U1 `{count:1}`, U2 `{count:1}` |
| TC-40 | HTTP: U1 `GET /api/patient/notifications` sau TC-24 + TC-27 | 2 mục (cùng P1) mới nhất trước, `read=false`, có `type=FOLLOW_UP`, `content`, `createdAt`, `payload` |
| TC-41 | HTTP: U1 `POST read {ids:[các id của U1]}` | 204; `unread-count` = 0; gọi lại không đổi `read_at` đã có |
| TC-42 | AC-26: U4 gọi list / unread-count | Không thấy thông báo của U1 (rỗng / 0) |
| TC-43 | AC-26: U4 `POST read {ids:[id thông báo của U1]}` | 204 không lộ tồn tại; `read_at` của U1 vẫn NULL |
| TC-44 | Validation `read`: `ids` > 100 / rỗng / thiếu | 101 id / thiếu `ids` → 400; `ids: []` → 204 không làm gì; inbox `size` kẹp về 50 |
| TC-45 | UI: U1 đăng nhập, ở `/me/appointments`, `/me/history`, `/me/records/:id` | Header có chuông cạnh menu người dùng; huy hiệu = số chưa đọc; 12 chưa đọc hiện "9+"; 0 thì không có huy hiệu |
| TC-46 | UI bấm chuông | Popover liệt kê mới nhất trước, nội dung + thời điểm + dấu chưa đọc; thông báo nhắc có nút "Đặt lịch"; sau khi mở huy hiệu giảm về 0 |
| TC-47 | UI tài khoản chưa có thông báo (U9 trước khi gửi) bấm chuông | "Chưa có thông báo" |
| TC-48 | UI AC-28: đang mở `/me/appointments`, `letan` gửi nhắc ở tab khác; U1 chuyển sang `/me/history` hoặc đổi tab trình duyệt rồi quay lại | Huy hiệu tăng mà không cần F5 |
| TC-49 | UI "Đặt lịch" trên thông báo P1 (hẹn tương lai) | Về `/`, cuộn tới `#dat-lich`, widget chính chọn sẵn ngày T+3; URL không chứa tên/SĐT |
| TC-51 | UI "Đặt lịch" trên thông báo có ngày hẹn đã qua (P9) | Không chọn sẵn ngày; bệnh nhân tự chọn |
| TC-52 | UI sau TC-49 bấm F5 | Không điền lại prefill (state đã xoá) |

### 2.6 Hồi quy chỗ bị ảnh hưởng

| ID | Scenario | Expected |
|---|---|---|
| TC-53 | Header `/me/*`: bấm "Đặt lịch khám", "Lịch hẹn của tôi", "Lịch sử khám", menu người dùng (đăng xuất) | Điều hướng như trước; tab đang mở vẫn tô sáng (kể cả `/me/records/:id` sáng "Lịch sử khám") |
| TC-54 | Đặt lịch không prefill: vào `/` trực tiếp và từ "Đặt lịch khám" ở `/me` → đặt cho mình + "Đặt lịch cho người khác" | Form trống như cũ, không ngày chọn sẵn, đặt lịch thành công như trước |
| TC-57 | Hồi quy diff landing: "Đặt lịch" từ thông báo có ngày hẹn ngoài dải 7 ngày của DateStrip (vd T+10) | Không chọn sẵn ngày (ghi chú review: prefill chỉ áp trong dải 7 ngày), vẫn cuộn tới `#dat-lich` |
| TC-58 | Hồi quy diff landing: mở `/#dat-lich` (nút "Đặt lịch khám" ở `/me`) và F5 ở `/` | `/#dat-lich` vẫn cuộn tới form; F5 ở `/` mở đầu trang như cũ |
| TC-59 | Hồi quy `DateStrip` (diff `BookingPickers`): hộp đổi lịch ở `/me/appointments` | Vẫn 7 ngày từ hôm nay, ngày lịch hiện tại viền đứt, chọn được như trước |
| TC-55 | Hồi quy backend đặt lịch / khu bệnh nhân | `WebBookingIntegrationTest`, `PatientAreaIntegrationTest` xanh |
| TC-56 | Migration: khởi động Spring trên `qa_*` | Flyway áp 2 migration mới (`notification_in_app`, `follow_up_reminder_mock`) không lỗi, `ddl-auto: validate` qua; chạy lại không nhân đôi mock (idempotent); CHECK `channel` nhận `IN_APP` và vẫn nhận PUSH/ZALO/SMS |

## 2b. Ánh xạ AC → tầng test (28/28 AC)

Lớp test (đã chốt theo diff; QA viết bổ sung vào chính lớp dev): IT-F = IT-N = `emr/FollowUpReminderIntegrationTest`
(dev gộp hộp thư vào cùng lớp, không có `PatientNotificationIntegrationTest`), UT-F = `emr/service/FollowUpReminderServiceTest`,
UT-N = `notification/service/NotificationServiceTest`. QA thêm 3 test vào IT-F: `listTieBreakBoundariesOverdueAndPaging`
(TC-04/09/10/14/16/17/18), `remindResendOutsideRangeUnknownIdAndUnlinkedOwner` (TC-24/26/27/29/30/31/33/35),
`inboxNewestFirstReadIsIdempotentAndValidated` (TC-06/07/39–44). Test dev đã phủ: TC-05/06, 08, 11–13, 15 (mã/SĐT),
20/21, 24/25 (payload), 28, 32, 34, 42/43, 56; UT dev phủ TC-25 (mẫu nội dung), TC-35 (> 200 id, > 1000 dòng).
IT gọi qua HTTP (`MockMvc`, không `@Transactional` bao test) với JWT thật của từng vai trò.

| AC | Tầng test | File spec | TC |
|---|---|---|---|
| AC-01 | Thủ công | `/admin` bằng `admin` | TC-01 |
| AC-02 | Integration + Thủ công | IT-F (letan 200) + `/admin` bằng `letan` | TC-02, TC-03, TC-04 |
| AC-03 | Integration | IT-F (DOCTOR/PHARMACIST/PATIENT 403, ẩn danh 401, không tạo notification) | TC-05, TC-06 |
| AC-04 | Integration | IT-F | TC-08 |
| AC-05 | Thủ công | Trang `/admin/follow-ups` (mặc định do web tính) | TC-19 |
| AC-06 | Integration + Thủ công | IT-F (biên 2 đầu, quá hạn) + nút nhanh UI | TC-09, TC-10, TC-19 |
| AC-07 | Integration | IT-F | TC-15 |
| AC-08 | Integration | IT-F (TL AI-6) | TC-11, TC-14 |
| AC-09 | Integration | IT-F (BOOKED ẩn, CANCELLED hiện — TL AI-6) | TC-12 |
| AC-10 | Integration | IT-F (chưa ký / đã gộp — TL AI-6) | TC-13 |
| AC-11 | Integration + Thủ công | IT-F (rỗng) + UI trạng thái trống | TC-16 |
| AC-12 | Integration | IT-F (phân trang, `withAccount` toàn kết quả) | TC-17, TC-18 |
| AC-13 | Integration + Thủ công | IT-F (đủ cột) + UI nhãn/tuổi/rút gọn | TC-20, TC-22, TC-23 |
| AC-14 | Integration + Thủ công | IT-F (`hasAccount=false`, remind bỏ qua) + UI checkbox vô hiệu | TC-21, TC-28, TC-22 |
| AC-15 | Integration + Thủ công | IT-F | TC-24, TC-36 |
| AC-16 | Integration + Thủ công | IT-F (chế độ filter, đếm đã nhắc) | TC-32, TC-33, TC-38 |
| AC-17 | Integration + Thủ công | IT-F (`includeReminded` true/false) + UI hộp xác nhận | TC-26, TC-27, TC-37 |
| AC-18 | Unit + Integration | UT-F (mẫu nội dung, định dạng ngày) + IT-F (mỗi bệnh nhân 1 thông báo tới tài khoản chủ hồ sơ) | TC-24, TC-25 |
| AC-19 | Integration | IT-F (TL AI-6) | TC-34 |
| AC-20 | Integration + Unit | IT-F (TL AI-6) + UT-F (validation, TOO_MANY) | TC-29, TC-30, TC-31, TC-35 |
| AC-21 | Thủ công | UI nút vô hiệu | TC-36 |
| AC-22 | Integration + Thủ công | IT-N (`unread-count`) + UI huy hiệu "9+" | TC-39, TC-45 |
| AC-23 | Integration + Thủ công | IT-N (thứ tự, trường) + UI popover | TC-40, TC-46 |
| AC-24 | Integration + Thủ công | IT-N (`read`) + UI huy hiệu giảm | TC-41, TC-46 |
| AC-25 | Thủ công | UI prefill đặt lịch (luôn đặt cho mình) | TC-49, TC-51, TC-52 |
| AC-26 | Integration | IT-N (TL AI-6) | TC-42, TC-43, TC-07 |
| AC-27 | Thủ công | UI | TC-47 |
| AC-28 | Thủ công | UI | TC-48 |

Ngoài AC (hồi quy, validation, migration): TC-18, TC-35, TC-44 (Unit/Integration), TC-53, TC-54, TC-57–TC-59 (Thủ công), TC-55
(chạy lại test có sẵn), TC-56 (khởi động Spring trên `qa_*`). Web không có test runner — `npm run typecheck` + Chạy thật.

## 2c. Tự chấm cổng kịch bản (qa-process.md)

| # | Mục | Kết quả |
|---|---|---|
| 1 | Mọi AC có đúng một dòng ánh xạ | Đạt — 28/28 |
| 2 | AC có logic BE / phân quyền / migration ánh xạ Integration/Unit | Đạt — AC-03..04, 06..20, 22..24, 26 có IT/UT; AC-05/21/25/27/28 thuần web (mặc định khoảng, nút vô hiệu, prefill, trạng thái trống, refetch) |
| 3 | AC Thủ công có steps + expected | Đạt — TC-01, 19, 36, 47, 48, 49, 51, 52 |
| 4 | Không còn AC mơ hồ | Đạt — AC-07 "không dấu": phiên task chốt chấp nhận `ILIKE` như `ROW_FILTER`, TC-15 chỉ ghi nhận. Spec sửa Q1 (bỏ hồ sơ người thân) đã áp vào fixture/TC-20..25, 39, 49 |
| 5 | Endpoint mới có IT gọi qua HTTP theo luồng thật | Đạt (dự kiến) — 5 endpoint đều qua `MockMvc`; thông báo trong IT-N tạo bằng `POST /api/reception/follow-ups/remind` (bước trước của luồng), không seed `notification` |

Chờ phiên task DUYỆT kèm diff → bổ sung ca hồi quy theo diff, chốt tên lớp test, rồi `set-phase qa-run`.

## 2d. Output thật của test runner

Lệnh (một lệnh cho cả unit + integration, DB `qa_follow_up_reminder`):

```
(set -a; . ./.env; set +a; export DB_URL="$(python .claude/scripts/qa_db.py url follow-up-reminder)"; cd backend && ./mvnw -q test -Dtest='FollowUpReminderIntegrationTest,FollowUpReminderServiceTest,NotificationServiceTest,WebBookingIntegrationTest,PatientAreaIntegrationTest')
```

```
DB_URL=jdbc:postgresql://localhost:5435/qa_follow_up_reminder
Successfully validated 36 migrations ... Current version of schema "public": 34
Successfully applied 1 migration to schema "public", now at version v35
-- lượt 1: 64 test, 1 đỏ = test mới của QA (đăng nhập "admin" 401: mật khẩu admin lấy từ .env) → sửa: tạo tài khoản ADMIN riêng trong test
-- chạy lại lớp đỏ:
Tests run: 7, Failures: 0, Errors: 0, Skipped: 0 -- in vn.medischedule.emr.FollowUpReminderIntegrationTest
-- lượt cuối cả danh sách:
Tests run: 7,  Failures: 0 -- FollowUpReminderIntegrationTest
Tests run: 16, Failures: 0 -- FollowUpReminderServiceTest
Tests run: 5,  Failures: 0 -- NotificationServiceTest
Tests run: 19, Failures: 0 -- PatientAreaIntegrationTest
Tests run: 17, Failures: 1 -- WebBookingIntegrationTest.pendingLimitIsPerVisitDateNotAcrossDays (expected 201 but was 409)
-- nguyên nhân: test cũ dùng SĐT 0977000555 nằm ngoài mẫu dọn PHONE_LIKE = "09770007__" → lượt thứ hai trên cùng DB vướng
--   3 lịch BOOKED sót từ lượt 1 (TOO_MANY_PENDING). Không liên quan diff (diff không đụng booking backend).
-- dọn 3 lịch + 1 hồ sơ sót trên qa_follow_up_reminder rồi chạy lại:
Tests run: 17, Failures: 0, Errors: 0, Skipped: 0 -- in vn.medischedule.booking.WebBookingIntegrationTest
> medischedule-web@0.1.0 typecheck -> tsc --noEmit (exit 0)
```

Ghi nhận cho phiên task: `WebBookingIntegrationTest` không tự dọn SĐT `0977000555` (lỗi cô lập test có sẵn, chạy 2 lần trên
cùng DB là đỏ). QA không sửa `KNOWN_FLAKY.txt` / test ngoài task — đề xuất thêm vào [đỏ sẵn] hoặc sửa `PHONE_LIKE`.

## 2e. Chạy thật

Backend `:8085` (DB dev `localhost:5435/medischedule`, đã kiểm `.env`) + web `:5175`, trình duyệt dựng sẵn. Giữa chừng
backend bị một phiên khác khởi động lại (POST remind lần đầu `ERR_CONNECTION_REFUSED`, UI báo "Không kết nối được máy
chủ" đúng cách); chờ backend lên rồi làm lại.

| TC / AC | Kết quả |
|---|---|
| TC-02, TC-03 (AC-02) | Đạt — `letan`: sidebar đúng 3 mục Lịch hẹn, Lễ tân, Nhắc tái khám; mục đang mở tô sáng; gõ `/admin/staff`, `/admin/work-schedule` bị đẩy về `/admin/bookings` |
| TC-01 (AC-01) | **Chưa kiểm UI bằng `admin`** (mật khẩu admin nằm trong `.env`, không dùng); thứ tự menu xác nhận qua diff `AdminLayout.tsx` (ngay sau "Lịch làm việc"); ADMIN gọi API 200 qua IT |
| TC-19 (AC-05, AC-06) | Đạt — mặc định 30/11/2026 → 07/12/2026; "Quá hạn (30 ngày qua)" → 31/10 → 29/11, ra "Nguyễn Văn Quá Hạn" nhãn "Quá hạn 5 ngày" |
| TC-22 (AC-13, AC-14) | Đạt — tuổi/giới, SĐT + email, ngày tái khám, buổi khám trước (ngày · mã lịch, BS · chuyên khoa, ICD-10 + chẩn đoán, lời dặn), "Chưa nhắc"; dòng không tài khoản có nhãn "Không có tài khoản – liên hệ qua SĐT", checkbox `disabled`. Nhãn "Hôm nay" **chưa thấy**: danh sách không có dòng tái khám hôm nay dù comment V37 nói mock có |
| TC-36 (AC-15, AC-21) | Đạt — chưa chọn "Gửi nhắc (0)" vô hiệu; chọn 1 → xác nhận → toast "Đã gửi 1 thông báo", dòng "Đã nhắc 17:25 30/11/2026", lựa chọn được xoá |
| TC-37 (AC-17) | Đạt — chọn lại dòng đã nhắc → "1 bệnh nhân đã được nhắc trước đó, vẫn gửi lại?"; Huỷ → không gửi (API `remindCount` vẫn 1) |
| TC-38 (AC-16) | Đạt — modal "1 bệnh nhân có tài khoản trong kết quả lọc (mọi trang), trong đó 1 người đã được nhắc", checkbox "Gửi lại cho cả người đã nhắc" mặc định tắt, "Mặc định chỉ gửi cho 0 người" (Huỷ, không gửi) |
| TC-15 (AC-07) | Ghi nhận — `q=HẸN` ra "Lê Văn Hẹn" (khác hoa thường, có dấu: khớp); `q=hen`, `q=binh` → 0 (không dấu không khớp; phiên task đã chấp nhận) |
| TC-45, TC-47 (AC-22, AC-27) | Đạt phần chưa có thông báo — `benhnhan`: chuông "Thông báo" cạnh menu người dùng ở `/me/appointments`, `/me/history`; 0 chưa đọc → không huy hiệu; bấm → "Chưa có thông báo" |
| TC-46, TC-48 (AC-23, AC-24, AC-28), huy hiệu "9+" | **Chưa kiểm UI** — không có tài khoản bệnh nhân đăng nhập được mà có thông báo: tài khoản mẫu V37 mật khẩu ngẫu nhiên, đặt lại mật khẩu trên DB dev bị chặn quyền; `benhnhan` không có bệnh án trong diện tái khám. Backend phần này có IT (TC-39..44) |
| TC-49, TC-51, TC-52, TC-57 (AC-25) | Đạt khi **mô phỏng** router state `bookingPrefill` (không bấm nút thật trong chuông): ngày 03/12 → chọn sẵn T5 03/12, cuộn tới `#dat-lich`, URL `/` không chứa dữ liệu, state bị xoá; F5 → về mặc định (ngày mai), đầu trang; ngày 10/12 (ngoài dải 7 ngày) và `date: null` (đã qua) → không chọn sẵn, vẫn cuộn tới form |
| TC-53 | Đạt — "Lịch sử khám" tô sáng đúng, chuông có ở mọi trang `/me/*`. Ghi nhận: ở bề rộng 1024px hàng tab header bị cắt ("Lịc…") — có sẵn trước diff (ẩn chuông vẫn tràn 368 < 544px), chuông làm hẹp thêm 48px; 1440px vừa đủ |
| TC-54, TC-58 | Đạt — "Đặt lịch khám" ở `/me` → `/#dat-lich` cuộn tới form, ngày mặc định ngày mai như trước diff (`initialValues` ở HEAD) |
| TC-59 | Đạt — hộp "Đổi lịch" ở `/me/appointments`: 7 ngày từ hôm nay, ngày lịch hiện tại `is-current` |

Dữ liệu tạo trên DB dev khi chạy thật: 1 thông báo FOLLOW_UP cho hồ sơ mẫu "Nguyễn Văn Quá Hạn" (`taikham.mau4`).
