# TECH REVIEW REPORT: Chat chăm sóc khách hàng (CSKH)

- **Verdict:** APPROVED
- **Reviewer:** Tech Lead
- **Revision Round:** 1

## 1. Đánh giá chi tiết

- **Khớp BA spec ↔ design:** Đạt — 27 AC đều có ánh xạ (design §7); các giả định GĐ-01…GĐ-10 được theo đúng; không có phần thừa scope.
- **Kiến trúc & Pattern:** Đạt — module mới đúng khuôn `domain/repository/service/web/dto`, gọi `AuthService` thay vì repository chéo module, cấu hình qua `AppProperties`.
- **Dữ liệu & API Contract:** Đạt — schema 2 bảng + 1 dòng `roles`, index đủ cho danh sách và phân trang tin; contract trong design đủ chi tiết, không cần phase `contract`.
- **Bảo mật & Phân quyền:** Đạt có lưu ý — endpoint khách không nhận id hội thoại (không IDOR), mã vãng lai lưu hash; còn hai điểm cần chốt ở Action Items 1 và 3.

## 2. Danh sách hành động (Action Items)

1. **JWT hết hạn trên endpoint khách (bảo mật / đúng người):** `/api/public/support/**` là permitAll nên JWT hết hạn bị `JwtAuthFilter` bỏ qua, bệnh nhân sẽ âm thầm thành khách vãng lai. Controller khách: có header `Authorization` mà không tạo được `AuthUser` → 401 `UNAUTHORIZED` (để `http.ts` đưa về đăng nhập). FE luôn gửi `X-Visitor-Token` khi **không** có JWT.
2. **Bộ đếm chưa đọc phải cập nhật nguyên tử:** `staff_unread`, `customer_unread`, `last_message_*`, `status` bị ghi đồng thời (khách + nhiều nhân viên). Không load-sửa-save entity cho các cột này; dùng `@Modifying` UPDATE (`staff_unread = staff_unread + 1` …) hoặc `@Version` có retry. Có test hai luồng gửi song song.
3. **Không mở SSE cho mọi người xem trang chủ:** widget khách chỉ mở stream khi khách **đã có hội thoại** (đã gửi ít nhất 1 tin, hoặc `GET /conversation` trả hội thoại) hoặc đang mở bảng chat; đóng stream khi đăng xuất / unmount. Tránh giữ một kết nối Tomcat cho mỗi khách vãng lai chỉ xem trang.
4. **Security ASYNC dispatch (R3):** thêm `dispatcherTypeMatchers(DispatcherType.ASYNC, DispatcherType.ERROR).permitAll()` và có test tích hợp mở `/api/support/stream` bằng tài khoản SUPPORT nhận được event sau khi khách gửi tin; vai trò DOCTOR nhận 403.
5. **Số migration:** đặt lúc commit = version cao nhất trên `origin/main` + 1 (sau `git fetch`).
