### 🚨 HOTFIX REPORT

* **[PROBLEM]:** Trang chủ sau đăng nhập (`HomePage` → `LandingLayout` → `TopDoctors`) trắng trang với lỗi
  `RangeError: Invalid array length` tại `TopDoctors.tsx` (`Array.from({ length: pages })`).
* **[CAUSE]:** `measure()` tính `pages = ceil(scrollWidth / clientWidth)`. Khi dải bác sĩ đang ẩn hoặc chưa có kích
  thước (`clientWidth = 0`, `scrollWidth > 0`), phép chia ra `Infinity` → `pages = Infinity` → `Array.from` ném lỗi.
* **[FIX]:** `web/src/features/landing/components/TopDoctors.tsx` — trong `measure()` bỏ qua lần đo khi
  `el.clientWidth === 0`; `ResizeObserver` đo lại khi dải có kích thước.

Kiểm tra: `npm run typecheck` (web) sạch; trên trình duyệt ẩn `.doctor-track` (`display:none`), phát sự kiện `scroll`,
hiện lại → không crash, vẫn 3 chấm trang. Web chưa có bộ test tự động cho component này.
