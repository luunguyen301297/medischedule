# mobile (`medischedule_app`)

Ứng dụng di động Flutter dành riêng cho **Khách & Bệnh nhân** của hệ thống **MediSchedule** (theo định hướng **AI-first** đồng bộ với `/me/assistant` trên Web, tái sử dụng `100%` Backend hiện tại ở cổng `:8085`).

---

## 1. Quy ước Cổng (Port) toàn dự án

Để **Web (`web/`)** và **App Mobile (`mobile/`)** chạy song song không xung đột cổng:

| Thành phần | Cổng mặc định | Địa chỉ gọi Backend (`:8085`) |
|---|---|---|
| **Docker Postgres / Redis / MinIO** | `5435` / `6390` / `9010` (`9011`) | — |
| **Backend Spring Boot** | **`8085`** | `http://localhost:8085/api` (Swagger: `/swagger-ui.html`) |
| **Web React (`web/`)** | **`5175`** (`strictPort: true`) | Proxy `/api` → `http://localhost:8085` |
| **App Mobile Preview trên Chrome (`mobile/`)** | **`5176`** | `http://localhost:8085/api` (đã mở `CORS_ORIGINS`) |
| **App Mobile trên Android Emulator** | Không dùng cổng Web | Tự động trỏ `http://10.0.2.2:8085/api` |
| **App Mobile trên iOS Simulator / Desktop** | Không dùng cổng Web | Tự động trỏ `http://localhost:8085/api` |

---

## 2. Yêu cầu Cài đặt trên máy mới

1. **Docker Desktop** (chạy Postgres, Redis, MinIO).
2. **JDK 21** (chạy Backend Spring Boot qua `mvnw`).
3. **Flutter SDK** (`>= 3.47` / Dart `>= 3.13`), kèm **Google Chrome** (nếu chạy preview trên trình duyệt) hoặc **Android Studio / Android Emulator** (nếu chạy trên máy ảo Android).

---

## 3. Hướng dẫn Khởi chạy từng bước (từ lúc mới Clone)

### Bước 1: Tạo file cấu hình `.env` ở thư mục gốc
Sao chép `.env.example` thành `.env` (mặc định đã bật sẵn `CORS_ORIGINS=http://localhost:5175,http://localhost:5176`):
```powershell
Copy-Item .env.example .env
```

### Bước 2: Khởi động hạ tầng Docker
- Chế độ gọn nhẹ (không chạy AI local):
```powershell
docker compose up -d postgres redis minio minio-init
```
- Hoặc bật đầy đủ cả Ollama AI local (lần đầu tải model `~6,6 GB`):
```powershell
docker compose up -d
```

### Bước 3: Khởi động Backend (`:8085`) & Tự động sinh QA Seed Data
Từ thư mục gốc repo:
```powershell
powershell -File scripts\run-backend.ps1
```
- Script tự động nạp `.env`, chạy Flyway migration và gọi [scripts/seed-mobile-qa.ps1](../scripts/seed-mobile-qa.ps1) để làm mới dữ liệu test (theo ngày hôm nay và sinh mã lịch mới).
- Nếu muốn bỏ qua sinh dữ liệu QA: `powershell -File scripts\run-backend.ps1 -SkipQaSeed`.

### Bước 4: Cài gói & Chạy App Mobile (`mobile/`)
```powershell
cd mobile
flutter pub get
```

Chọn 1 trong các cách chạy sau:
- **Chạy trên Chrome (cổng chuẩn `5176` — không đụng Web `5175`):**
  ```powershell
  flutter run -d chrome --web-port 5176
  ```
  *(Hoặc chạy dạng web-server: `flutter run -d web-server --web-hostname localhost --web-port 5176` rồi mở `http://localhost:5176`).*
- **Chạy trên Android Emulator / iOS Simulator:**
  ```powershell
  flutter run
  ```
- **Chạy trên điện thoại thật cùng mạng Wi-Fi (thay `<IP-may-tinh>` bằng IP LAN):**
  ```powershell
  flutter run --dart-define=API_BASE_URL=http://<IP-may-tinh>:8085/api
  ```

---

## 4. Tài khoản Demo để Kiểm thử nhanh (Mật khẩu chung: `demo@123`)

| Tài khoản | SĐT | Mục đích kiểm thử |
|---|---|---|
| `benhnhan.qa@medischedule.local` | `0901234500` | Đủ dữ liệu Lô 2: lịch hẹn hôm nay (`CHECKED_IN`, `STT 5`, QR Check-in), lịch sắp tới đổi/hủy được, lịch đặt hộ người thân hết 2/2 lượt đổi, lịch sử `DONE`/`CANCELLED`, 3 thông báo chưa đọc & BHYT chờ xác nhận |
| `benhnhan.moi@medischedule.local` | `0901234501` | Tài khoản mới chưa có hồ sơ (`GET /api/patient/profiles/me` trả `204`) |

---

## 5. Kiến trúc, Thư viện & Kiểm thử

- **State Management:** `flutter_riverpod` (`Notifier` / `FutureProvider`)
- **Điều hướng:** `go_router` (`StatefulShellRoute.indexedStack` 4 Tab: `Trợ lý y tế`, `Lịch hẹn`, `Hồ sơ khám`, `Tài khoản`)
- **Mạng & Xác thực:** `dio` + `flutter_secure_storage` (lưu `JWT` an toàn vào Keychain/Keystore, tự xóa phiên khi gặp `401`, chặn tài khoản nhân viên `role != PATIENT`)
- **Design System:** `MsTheme` phẳng tuyệt đối (`elevation: 0`), một màu nhấn Cyan y tế `#0E7490`, phông chữ `Be Vietnam Pro`, vùng chạm tối thiểu `48dp` (khớp `web/src/shared/theme/theme.ts`).

```bash
# Kiểm tra phân tích tĩnh (lint & typecheck)
flutter analyze

# Chạy toàn bộ Unit Test & Widget Test
flutter test
```

## 6. Đã nghiệm thu

- **Lô 1 (`mobile-patient-foundation`):** Design System `MsTheme`, 8 Shared Core Widgets, `UI Kit Showcase`, tầng `Dio` + `SecureTokenStorage` và khung 4 Tab AI-first kết nối `GET /api/public/specialties`.
- **Lô 2 (`mobile-patient-booking-mvp`):** Đăng ký & Hồ sơ cá nhân, Tra cứu Chuyên khoa (lưới 2×2 kéo ngang + Xem tất cả) & Bác sĩ, Wizard Đặt lịch 3 bước (Khách / Bệnh nhân / Đặt hộ), Quản lý Lịch hẹn (lọc người thân, tự hủy, tự đổi tối đa 2 lần), Mã QR Phiếu hẹn (`qr`), Chuông Thông báo (chạm mở thẳng chi tiết lịch khám) và Nhắc đến giờ hẹn.
