# Bản đồ module

Module nào nằm ở đâu, giữ bảng nào và phục vụ use case nào. Cập nhật file này khi thêm module, bảng hoặc khu web mới.

- Use case: [sơ đồ use case bản 2](https://claude.ai/artifact/1Dh4EEN2xN14GKx4vt8pcV). Mã use case theo vai trò:
  `G`/`P` khách & bệnh nhân, `D` bác sĩ, `R` lễ tân, `DS` dược sĩ, `A` quản trị.
- Bảng và cột: [thiết kế CSDL](https://claude.ai/artifact/MyPagR729Fb9aD5ZvVPP2g) (29 bảng), migration
  `backend/src/main/resources/db/migration`, ý nghĩa từng cột ở Javadoc của entity.

## Backend (`backend/src/main/java/vn/medischedule/<module>`)

Mỗi module là một package có `domain` (entity) / `repository` / `service` / `web` (controller) / `dto` (record); phạm
vi ghi ở `package-info.java`. Module khác chỉ gọi qua service, không dùng repository của nhau (`AGENTS.md`).

| Module | Bảng (entity trong `<module>/domain`) | Use case | Hiện trạng |
|---|---|---|---|
| `auth` | `roles` (Role), `users` (User), `trusted_device` (TrustedDevice), `doctor_recovery_request` (DoctorRecoveryRequest) | P0-A, P0-B, D0-A, D0-B, A0, A1a, A1b (tài khoản) | Có code: đăng nhập (hỗ trợ Mã bác sĩ / 2FA TOTP / ghi nhớ thiết bị 30 ngày), kích hoạt bác sĩ lần đầu + cam kết bảo mật, khôi phục 2FA, đăng ký, JWT, quản lý tài khoản |
| `cms` | `site_content` (SiteContent) | Trang chủ, trang đăng nhập | Có code |
| `storage` | Không có bảng (file ở MinIO, bucket `medical-files`) | Upload, đọc file | Có code |
| `clinic` | `specialty`, `room`, `staff` | A1b, A2 | Có code: danh mục chuyên khoa, phòng khám (admin + API public) |
| `patient` | `patient` | G1, P0-A, P1, R1, A1a | Có code: hồ sơ bệnh nhân, tìm theo SĐT, cập nhật nhanh CCCD/BHYT/dị ứng tại quầy, kiểm sở hữu hồ sơ (`isOwnedBy` / `requireOwned`), `/api/patient/profiles` |
| `schedule` | `shift`, `shift_request`, `work_shift`, `work_assignment` | A3, D4, R3 | Có code: ca làm việc, phân ca nhân viên, sinh lười ca khám, lịch trực bác sĩ, đăng ký đổi ca (`SWAP` → Admin duyệt tự động đổi phân ca) và báo bận đột xuất (`UNAVAILABLE` → Lễ tân điều phối `R3`) |
| `booking` | `appointment`, `doctor_request`, `voucher` | G1, P1, P2, P4, R1, R3, R4, D3 | Có code: lịch hẹn, đặt hộ, check-in cấp STT, vãng lai, hàng đợi lễ tân & bác sĩ (D3: gọi số, nhắc loa, vắng mặt sau 3 lần gọi, chuyển phòng, màn hình gọi số SSE), đổi bác sĩ, yêu cầu bác sĩ; "Lịch hẹn của tôi" + bệnh nhân tự hủy, tự đổi lịch tối đa 2 lần |
| `emr` | `medical_record`, `lab_order` | D1, D5, P3 | Có code: khám lâm sàng, lưu nháp/ký bệnh án, chỉ định & kết quả/file cận lâm sàng (D1), tra cứu EMR & xuất trích sao ghi AuditLog (D5), Lịch sử khám & Hồ sơ khám bệnh nhân (`/api/patient/records`), nhắc tái khám |
| `pharmacy` | `drug`, `drug_batch`, `prescription`, `prescription_item` | D2, DS1–DS3, A2 | Có code: quầy dược cấp phát FEFO/kho/kiểm kê/bán lẻ (`/api/pharmacy/**`), bác sĩ kê đơn điện tử, kiểm tra dị ứng/trùng hoạt chất, sao chép đơn cũ, ký số & duyệt thuốc thay thế (`/api/doctor/**`) |
| `billing` | `service` (MedicalService), `invoice`, `invoice_item` | R2, A2, DS3 | Có code: bảng giá dịch vụ, phí khám/chỉ định theo khoa, hóa đơn bán thuốc lẻ |
| `aftercare` | `feedback`, `care_plan`, `health_measurement` | P5, P6, D1, D6, A6 | Có code: đánh giá lượt khám, lập kế hoạch theo dõi mạn tính (`CarePlanService`), giám sát bệnh nhân mạn tính & xử lý cảnh báo vượt ngưỡng (`DoctorChronicService`, `/api/doctor/chronic/**`) |
| `support` | `support_conversations`, `support_messages` | Chat CSKH (task support-chat) | Có code: chat khách vãng lai / bệnh nhân với vai trò SUPPORT + ADMIN, SSE (`/api/public/support/**`, `/api/support/**`) |
| `commission` | `commission_policy`, `doctor_commission` | A5, D7 | Có code: xem thu nhập, hoa hồng & thưởng theo tháng của chính bác sĩ, chi tiết lượt khám, gửi yêu cầu đối soát (`DoctorIncomeService`, `/api/doctor/income/**`) |
| `notification` | `notification` | P1, P4, R3 (gửi Push / Zalo / SMS) | Mới có entity |
| `system` | `system_setting`, `audit_log` | A4, D3, D5 | Có code: tham số hệ thống (`SystemSettingService`), ghi nhật ký thao tác/truy cập EMR (`AuditLogService`) |
| `ai` | `ai_analysis` | Luồng AI: trợ lý chat triệu chứng & ảnh da trang chủ | Có code: trợ lý AI SSE qua Ollama (`/api/public/ai/**`) |
| `common` | Không có bảng | `config` (AppProperties, MinIO, OpenAPI), `exception` (ApiException) | Có code |

## Web (`web/src`)

Chia theo vai trò, mỗi khu một thư mục `features/<khu>` export route từ `index.ts`, gắn vào `app/router.tsx` bằng
`lazy()`. Dùng chung ở `shared/` (api, theme, ui).

| Vai trò (tab use case) | Khu web | Gọi module backend | Hiện trạng |
|---|---|---|---|
| Khách (chưa đăng nhập) | `features/landing` | cms, booking, clinic | Có code: trang giới thiệu, BookingWidget |
| Mọi vai trò | `features/auth`, `features/home` | auth | Có code: đăng nhập, đăng ký, trang sau đăng nhập |
| Khách & Bệnh nhân | `features/patient` (`/me/*`) | patient, booking, emr, aftercare, ai, notification | Có code: Lịch hẹn của tôi (xem, tự hủy), Lịch sử khám (kèm đánh giá lượt khám), Hồ sơ khám (chỉ đọc) |
| Bác sĩ | `features/doctor` (`/doctor/*`, `/queue-display`) | auth, schedule, booking, emr, pharmacy, aftercare, patient, billing, storage, system | Có code (Lô 1 + Lô 2): Đăng nhập 2FA TOTP & kích hoạt lần đầu (`D0-A`, `D0-B`), Hàng đợi & gọi số (`D3`), Khám bệnh & CLS & kế hoạch mạn tính (`D1`), Kê đơn điện tử & duyệt thay thế (`D2`), Lịch trực & đổi ca/báo bận (`D4`), Tra cứu EMR & trích sao (`D5`) |
| Lễ tân | `features/admin/booking`, `features/admin/reception`, `features/admin/followup` | booking, patient, schedule, clinic, emr | Có code: Lịch hẹn (`/admin/bookings`), Tiếp đón & hàng đợi (`/admin/reception`), Nhắc tái khám (`/admin/follow-ups`) |
| CSKH | `features/support` (ô chat khách ở trang chủ; `/admin/support` + ô chat nổi khu quản trị) | support, ai | Có code: chat CSKH & trợ lý AI |
| Dược sĩ | `features/admin/pharmacy` (`/admin/pharmacy`) | pharmacy, billing | Có code: cấp phát đơn, tồn kho/lô, kiểm kê, đề xuất thay thế, bán thuốc lẻ |
| Quản trị | `features/admin` (`/admin/*`) | auth, cms, clinic, schedule, booking, patient, billing, commission, aftercare, system | Có code: layout, tài khoản (`staff`), trang chủ (`homepage`), chuyên khoa (`specialty`), ca & lịch làm việc (`workshift`), lịch hẹn (`booking`), lễ tân (`reception`) |

## Ngoài backend và web

| Thư mục | Nội dung | Hiện trạng |
|---|---|---|
| `mobile/` | App Flutter cho bệnh nhân | Chưa khởi tạo |
| `ai-service/` | Python FastAPI: Image AI, Data AI, LLM | Chưa khởi tạo |
| `infra/` | Script khởi tạo Postgres | Có |
| `backend/src/main/resources/db/migration` | Flyway `V*`: V1–V4 tài khoản và trang chủ, V5 users (Google, quên mật khẩu), V6 26 bảng nghiệp vụ | Có |
