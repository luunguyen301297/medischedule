# TECHNICAL DESIGN: Lô 1 — Khởi tạo Ứng dụng Di động Bệnh nhân, Design System `MsTheme` & Khung Điều hướng AI-first

- **Target Component/Layer:** Mobile (`mobile/` — Flutter `3.47.x` / Dart `3.13.x`), tái sử dụng 100% Backend hiện tại (`:8085`).
- **Database Schema Changes:** Không có (`needs_db_detail: false`). Không sửa đổi bất kỳ bảng hay migration `Flyway` nào.

---

## 1. Quyết định Kiến trúc (ADR)

| Hạng mục | Lựa chọn | Lý do & Đánh đổi |
|---|---|---|
| **Application ID / Package** | `--org vn.medischedule --project-name medischedule_app` | Khớp định nghĩa sẵn trong `mobile/README.md` và tên miền ngược chuẩn của dự án. |
| **State Management** | `flutter_riverpod` (`^2.6.1`) | Mô hình bất đồng bộ (`AsyncValue`: `loading` / `data` / `error`) tương đồng trực tiếp với `TanStack Query` trên `web/`, dễ inject mock repository khi chạy Widget Test mà không cần codegen phức tạp. |
| **Navigation** | `go_router` (`^14.8.1`) với `StatefulShellRoute.indexedStack` | Giữ nguyên trạng thái cuộn và ô nhập chat AI khi chuyển qua lại giữa 4 Tab (`US-02`), hỗ trợ sẵn deep-link cho các lô thông báo sau. |
| **HTTP Client** | `dio` (`^5.8.0+1`) | Hỗ trợ `InterceptorsWrapper` tập trung để gắn `Authorization: Bearer <token>`, chuẩn hóa lỗi `{code, message, fields}` từ Spring Boot và xử lý thu hồi phiên `401` tại một nơi duy nhất (tương đương `web/src/shared/api/http.ts`). |
| **Secure Storage** | `flutter_secure_storage` (`^9.2.4`) | Lưu `JWT` vào Android Keystore / iOS Keychain theo quy định bắt buộc của `.claude/stack-packs/mobile-flutter.md` và `.claude/PROJECT/auth.md` (cấm lưu `SharedPreferences`). Bọc qua interface `TokenStorage` để test độc lập phần cứng. |
| **Typography** | `google_fonts` (`Be Vietnam Pro`) + fallback hệ thống | Đồng bộ font `Be Vietnam Pro` với `web/src/shared/theme/theme.ts`; cấu hình tắt tải mạng runtime trong môi trường `flutter test` để test chạy offline nhanh và ổn định 100%. |

---

## 2. Cấu trúc Thư mục (`mobile/lib/`)

Tuân thủ kiến trúc chia theo feature tương đồng `web/src/` và thứ tự triển khai của `mobile-flutter.md`:

```text
mobile/
├── android/app/src/debug/AndroidManifest.xml   # Cho phép usesCleartextTraffic="true" CHỈ ở bản debug (gọi 10.0.2.2:8085)
├── lib/
│   ├── main.dart                               # Entrypoint bọc ProviderScope
│   ├── app/
│   │   ├── app.dart                            # MaterialApp.router gắn MsTheme.light
│   │   ├── router.dart                         # GoRouter + StatefulShellRoute.indexedStack (4 nhánh)
│   │   └── main_shell_screen.dart              # Khung Scaffold + NavigationBar phẳng 4 Tab
│   ├── core/
│   │   ├── config/app_config.dart              # Giải quyết API_BASE_URL theo nền tảng & --dart-define
│   │   ├── network/
│   │   │   ├── api_error.dart                  # MsApiError({code, message, fields, statusCode})
│   │   │   └── dio_client.dart                 # Dio instance + Auth/401 Interceptor
│   │   ├── storage/token_storage.dart          # TokenStorage interface + SecureTokenStorage
│   │   └── theme/
│   │       ├── ms_palette.dart                 # Hằng màu ánh xạ 1-1 từ web/src/shared/theme/theme.ts
│   │       ├── ms_status_tokens.dart           # ThemeExtension cho success/warning/error/primaryTint
│   │       └── ms_theme.dart                   # ThemeData Material 3 phẳng (elevation: 0, no surfaceTint)
│   ├── shared/
│   │   └── widgets/                            # 8 Shared Core Widgets
│   │       ├── ms_flat_card.dart
│   │       ├── ms_button.dart
│   │       ├── ms_text_field.dart
│   │       ├── ms_select_chip.dart
│   │       ├── ms_status_badge.dart
│   │       ├── ms_section_header.dart
│   │       ├── ms_skeleton.dart
│   │       └── ms_state_view.dart
│   └── features/
│       ├── auth/
│       │   ├── models/auth_models.dart         # UserModel, TokenResponseModel
│       │   ├── data/auth_repository.dart       # POST /auth/login, GET /auth/me
│       │   └── state/auth_session_notifier.dart # Trạng thái Guest / Patient, chặn role != PATIENT (AC-06, AC-07)
│       ├── assistant/                          # Tab 1 (Mặc định — AI-first)
│       │   ├── models/specialty_model.dart     # SpecialtyOption {id, name}
│       │   ├── data/catalog_repository.dart    # GET /public/specialties
│       │   ├── state/specialties_provider.dart # FutureProvider tải danh sách chuyên khoa
│       │   └── presentation/assistant_home_screen.dart
│       ├── appointments/
│       │   └── presentation/appointments_tab_screen.dart # Tab 2: Lịch hẹn (Guest prompt / Patient shell)
│       ├── records/
│       │   └── presentation/records_tab_screen.dart      # Tab 3: Hồ sơ khám (Guest prompt / Patient shell)
│       ├── account/
│       │   └── presentation/account_tab_screen.dart      # Tab 4: Tài khoản, Đăng nhập Bệnh nhân & lối vào Showcase (debug)
│       └── showcase/
│           └── presentation/ui_kit_showcase_screen.dart  # Màn hình nghiệm thu 8 Shared Widgets (chỉ mở ở debug/test)
└── test/
    ├── core/api_error_test.dart                # Unit test chuẩn hóa lỗi Backend & mạng
    ├── features/auth_session_test.dart         # Unit test giữ phiên PATIENT, thu hồi 401, chặn nhân viên (AC-06, AC-07)
    └── widget/mobile_foundation_ac_test.dart   # Widget test bao phủ AC-01..AC-05, AC-08 (elevation 0, >=48dp, textScaler 1.3)
```

---

## 3. Processing Flow / Sequence

### 3.1. Khởi động AI-first & Khôi phục phiên nền (`AC-01`, `AC-06`)
1. `main()` khởi chạy `ProviderScope(child: MediScheduleApp())`.
2. `GoRouter` mở ngay route gốc `/assistant` bên trong `MainShellScreen` (Tab 1 `Trợ lý y tế` sáng), **không chặn splash/login wall**.
3. Song song đó, `authSessionProvider` đọc `tokenStorage.readToken()`:
   - Nếu không có token → trạng thái `AuthSessionState.guest()`.
   - Nếu có token → gọi `GET /api/auth/me`:
     - Trả `200` với `role == 'PATIENT'` → `AuthSessionState.authenticated(user)`.
     - Trả `200` với `role != 'PATIENT'` → gọi `tokenStorage.clear()` và chuyển về `guest` kèm thông báo chặn nhân viên (`AC-07`).
     - Trả `401` → interceptor/notifier xóa token, về `guest` êm ái.

### 3.2. Tải Danh mục Chuyên khoa tại Tab 1 `Trợ lý y tế` (`AC-02`, `AC-03`, `AC-04`)
1. `AssistantHomeScreen` dùng `CustomScrollView` (bọc trong `RefreshIndicator`) hiển thị:
   - Khối chào mừng AI-first + thẻ **Trợ lý y tế AI** với các `MsSelectChip` gợi ý câu hỏi nhanh và nút chính `MsButton` **"Đặt lịch khám ngay"**.
   - Khu vực **"Chuyên khoa đang hoạt động"** lắng nghe `specialtiesProvider`:
     - `AsyncLoading` → hiển thị lưới `MsSkeleton` phẳng.
     - `AsyncData(list)` với `list.isEmpty` → hiển thị `MsStateView.empty` + nút `"Tải lại"`.
     - `AsyncData(list)` có dữ liệu → hiển thị danh sách thẻ/chip chuyên khoa phẳng từ Backend.
     - `AsyncError(err)` → chuyển qua `MsApiError.from(err)` lấy đúng `message` tiếng Việt từ Backend hoặc `"Không kết nối được máy chủ"` và hiển thị `MsStateView.error` kèm nút `"Thử lại"` (`ref.invalidate(specialtiesProvider)`).
   - Dưới đáy Tab 1 (trên thanh `NavigationBar`) ghim thanh nhập câu hỏi nhanh cho Trợ lý AI với vùng chạm `>= 48dp`.

### 3.3. Đăng nhập Bệnh nhân & Chặn tài khoản Nhân viên (`AC-06`, `AC-07`)
1. Tại Tab 4 (`Tài khoản`) — hoặc khi bấm nút `"Đăng nhập"` từ thẻ hướng dẫn Khách ở Tab 2 / Tab 3 — người dùng mở biểu mẫu đăng nhập gọn (`login` + `password`).
2. Gọi `POST /api/auth/login`:
   - Nếu response yêu cầu `2FA` / kích hoạt bác sĩ (không có `accessToken` hoặc `mfaRequired == true`) **hoặc** sau khi lưu tạm token gọi `GET /api/auth/me` phát hiện `role != 'PATIENT'`:
     - Xóa ngay token trong `TokenStorage`.
     - Hiển thị nguyên văn thông báo quy định tại `AC-07`: `"Ứng dụng di động này chỉ dành cho Khách và Bệnh nhân. Nhân viên phòng khám vui lòng sử dụng hệ thống trên trình duyệt Web."`.
   - Nếu `role == 'PATIENT'`: lưu token vào `SecureTokenStorage` và cập nhật toàn bộ 4 Tab sang chế độ Bệnh nhân.

---

## 4. API Contract Overview (Tái sử dụng 100% Backend hiện tại)

Không tạo mới hay sửa đổi bất kỳ endpoint nào (`needs_api_detail: false`):

| Method & Path | Quyền | Request Body | Response chính | Xử lý trên Mobile |
|---|---|---|---|---|
| `GET /api/public/specialties` | `PUBLIC` | — | `[{ "id": 1, "name": "Da liễu" }, ...]` | Hiển thị chuyên khoa đang hoạt động trên màn hình `Trợ lý y tế` (`AC-02`..`AC-04`). |
| `POST /api/auth/login` | `PUBLIC` | `{ "login": "...", "password": "..." }` | `TokenResponse` (`token` / `accessToken`, hoặc challenge 2FA bác sĩ) | Nhận JWT, kiểm tra tiếp `/api/auth/me` để xác thực đúng vai trò `PATIENT`. |
| `GET /api/auth/me` | Authenticated | Header `Authorization: Bearer <jwt>` | `{ "id", "email", "username", "fullName", "phone", "role" }` | Xác nhận phiên `PATIENT` (`AC-06`), từ chối mọi vai trò nhân viên (`AC-07`). |

**Chuẩn giải quyết `API_BASE_URL` (`app_config.dart` — theo `GĐ-02`):**
1. Nếu có `--dart-define=API_BASE_URL=...` → dùng giá trị được truyền.
2. Nếu không truyền: trên `TargetPlatform.android` (không phải Web) → `http://10.0.2.2:8085/api`; các nền tảng còn lại (iOS Simulator, Windows, macOS, Web dev) → `http://localhost:8085/api`.

---

## 5. Permission Model

- **Khách (`Guest`):** Truy cập tự do Tab 1 (`Trợ lý y tế`, xem chuyên khoa công khai) và Tab 4 (màn hình giới thiệu tài khoản / đăng nhập). Khi vào Tab 2 (`Lịch hẹn`) và Tab 3 (`Hồ sơ khám`), UI hiển thị thẻ hướng dẫn đăng nhập dành cho bệnh nhân (`AC-05`), tuyệt đối không tự gọi API `/api/patient/**` khi chưa có token để tránh bắn lỗi `401` thừa.
- **Bệnh nhân (`PATIENT`):** Có `JWT` hợp lệ trong `SecureTokenStorage`, xem được thông tin cá nhân ở Tab 4 và trạng thái sẵn sàng của Tab 2, Tab 3.
- **Nhân viên (`ADMIN`, `DOCTOR`, `RECEPTIONIST`, `PHARMACIST`, `SUPPORT`, `LAB_TECH`):** Bị chặn ngay tại tầng `AuthSessionNotifier` trên client, xóa sạch token khỏi thiết bị (`AC-07`). Phân quyền dữ liệu thực tế vẫn do Spring Security (`@PreAuthorize`) ở Backend bảo vệ.

---

## 6. Risks & Edge Cases

1. **Vỡ bố cục khi người lớn tuổi phóng to chữ (`textScaler = 1.3` — `AC-08`):**
   - *Giải pháp:* Không dùng `SizedBox(height: fixed)` khóa cứng thẻ có nhiều dòng chữ; dùng `ConstrainedBox(constraints: BoxConstraints(minHeight: 48))` kết hợp `Padding` linh hoạt; lưới chuyên khoa dùng `Wrap` hoặc danh sách thẻ co giãn theo chiều cao nội dung thay vì `SliverGrid` tỷ lệ `childAspectRatio` cố định dễ gây `RenderFlex overflowed`.
2. **Bóng đổ ngầm của Material 3 (`AC-08`):**
   - *Giải pháp:* Cấu hình tập trung trong `MsTheme`: `cardTheme`, `appBarTheme`, `navigationBarTheme`, `bottomSheetTheme`, `dialogTheme`, `filledButtonTheme`, `outlinedButtonTheme` đều đặt `elevation: 0`, `scrolledUnderElevation: 0`, `shadowColor: Colors.transparent`, `surfaceTintColor: Colors.transparent`.
3. **Cleartext HTTP trên Android Emulator & CORS trên Flutter Web preview:**
   - *Giải pháp:* Khai báo `android:usesCleartextTraffic="true"` chỉ trong `mobile/android/app/src/debug/AndroidManifest.xml` (bản `main`/release giữ mặc định HTTPS an toàn). Khi chạy kiểm thử trực quan trên Chrome Web, chạy cổng khớp `CORS_ORIGINS` (`5175` hoặc cấu hình env lúc chạy dev server).
4. **Sử dụng `BuildContext` sau `await` và cuộn lồng nhau:**
   - *Giải pháp:* Luôn kiểm tra `if (!context.mounted) return;` sau mọi thao tác bất đồng bộ; dùng `CustomScrollView` + slivers cho toàn bộ 4 tab, không lồng `ListView` vào `Column`/`SingleChildScrollView`.
