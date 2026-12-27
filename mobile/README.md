# mobile (`medischedule_app`)

Ứng dụng di động Flutter dành riêng cho **Khách & Bệnh nhân** của hệ thống **MediSchedule** (theo định hướng **AI-first** đồng bộ với `/me/assistant` trên Web, tái sử dụng 100% Backend hiện tại ở cổng `:8085`).

## Kiến trúc & Thư viện

- **SDK:** Flutter `3.47.x` / Dart `3.13.x`
- **State Management:** `flutter_riverpod` (`Notifier` / `FutureProvider`)
- **Điều hướng:** `go_router` (`StatefulShellRoute.indexedStack` 4 Tab: `Trợ lý y tế`, `Lịch hẹn`, `Hồ sơ khám`, `Tài khoản`)
- **Mạng & Xác thực:** `dio` + `flutter_secure_storage` (lưu `JWT` an toàn vào Keychain/Keystore, tự xóa phiên khi gặp `401`, chặn tài khoản nhân viên `role != PATIENT`)
- **Design System:** `MsTheme` phẳng tuyệt đối (`elevation: 0`), một màu nhấn Cyan y tế `#0E7490`, phông chữ `Be Vietnam Pro`, vùng chạm tối thiểu `48dp` (khớp `web/src/shared/theme/theme.ts`).

## Lệnh phát triển & kiểm thử

```bash
# Kiểm tra phân tích tĩnh (lint & typecheck)
flutter analyze

# Chạy toàn bộ Unit Test & Widget Test
flutter test

# Chạy ứng dụng nối Backend local (:8085)
# - Máy ảo Android tự trỏ http://10.0.2.2:8085/api
# - iOS Simulator / Desktop / Web tự trỏ http://localhost:8085/api
flutter run

# Chỉ định rõ địa chỉ Backend khác (nếu cần)
flutter run --dart-define=API_BASE_URL=http://192.168.1.10:8085/api
```

## Đã verify

- **Lô 1 (`mobile-patient-foundation`):** Design System `MsTheme`, 8 Shared Core Widgets (`MsFlatCard`, `MsButton`, `MsTextField`, `MsSelectChip`, `MsStatusBadge`, `MsSectionHeader`, `MsSkeleton`, `MsStateView`), `UI Kit Showcase`, tầng `Dio` + `SecureTokenStorage` và khung 4 Tab AI-first tải danh mục chuyên khoa thực tế từ `GET /api/public/specialties`.
