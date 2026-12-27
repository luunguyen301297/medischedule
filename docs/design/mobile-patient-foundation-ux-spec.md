# UX/UI SPECIFICATION: Lô 1 — Hệ thống Giao diện Di động (`MsTheme`), Core UI Kit & Khung 4 Tab

## 1. Luồng Người dùng (User Flow & Interaction)

- **Bước 1 (Khởi động êm):** Người dùng mở `MediSchedule`. Ứng dụng đọc mã phiên từ vùng lưu trữ an toàn trong nền đồng thời hiển thị ngay khung giao diện chính 4 Tab (không chặn bằng màn hình chờ toàn trang hay tường đăng nhập).
- **Bước 2 (Khám phá tại Trợ lý y tế — Tab 1, định hướng AI-first đồng bộ Web):**
  - Đầu trang hiển thị thanh chào mừng gọn gàng (tên bệnh nhân nếu đã đăng nhập, hoặc lời chào Khách kèm nút nhỏ dẫn tới Đăng nhập).
  - Phần chính ở trạng thái mở đầu (**Smart Assistant Home**) hiển thị thẻ Trợ lý AI với các chip gợi ý hỏi nhanh (*"Tư vấn triệu chứng"*, *"Kiểm tra ảnh da"*, *"Gợi ý chuyên khoa"*), nút hành động chính **"Đặt lịch khám ngay"**, và **thanh nhập câu hỏi AI** ghim gọn ở vùng ngón cái.
  - Ngay bên dưới là khu vực **"Chuyên khoa đang hoạt động"** tải trực tiếp từ `GET /api/public/specialties` dạng chip/thẻ phẳng có viền `#D5E7EC`, hỗ trợ kéo xuống làm mới (`RefreshIndicator` màu `#0E7490`).
- **Bước 3 (Chuyển đổi giữa 4 Tab dưới đáy):**
  - `Tab 1 — Trợ lý y tế`: Giao diện AI-first trung tâm + lối tắt đặt lịch & danh mục chuyên khoa.
  - `Tab 2 — Lịch hẹn`: Nơi quản lý lịch sắp tới & theo dõi số thứ tự phòng khám (ở Lô 1 hiển thị khung chuẩn + trạng thái hướng dẫn Khách/Bệnh nhân sẵn sàng cho Lô 2–3).
  - `Tab 3 — Hồ sơ khám`: Nơi tra cứu bệnh án, kết quả cận lâm sàng, đơn thuốc và hồ sơ người thân.
  - `Tab 4 — Tài khoản`: Trạng thái phiên người dùng, lối tắt Hỗ trợ CSKH và nút mở **UI Kit Showcase** (chỉ hiển thị khi `kDebugMode == true`).
- **Bước 4 (Nghiệm thu trên UI Kit Showcase):** Hiển thị trực quan toàn bộ bảng màu, thang chữ `Be Vietnam Pro` và 8 thành phần dùng chung ở đầy đủ các trạng thái (`Default`, `Selected`, `Disabled`, `Loading`, `Empty`, `Error`).

## 2. Cấu trúc Hệ thống Giao diện & Lựa chọn Component (Flutter Material 3 Phẳng)

### 2.1. Bảng Token Màu Bắt buộc (`MsPalette` — khớp 100% `web/src/shared/theme/theme.ts`)

| Token | Hex | Áp dụng trên Flutter |
|---|---|---|
| `primary` | `#0E7490` | Nút chính (`MsButton.primary`), icon/nhãn tab đang chọn, đường viền ô nhập đang focus |
| `primaryHover` / `primaryActive` | `#155E75` / `#164E63` | Nền nút chính khi nhấn giữ (`pressed`) |
| `primarySoft` | `#ECFEFF` | Nền chip đang chọn, thẻ thông tin nhấn nhẹ, nền icon chuyên khoa |
| `primaryTint` | `#E9F6F9` | Nền chỉ báo (`indicatorColor`) của `NavigationBar` và dòng đang chọn |
| `surface` | `#FFFFFF` | Nền `Scaffold`, `AppBar`, `Card`, `BottomSheet`, `NavigationBar` |
| `border` | `#D5E7EC` | Viền `1dp` cho mọi thẻ, ô nhập, nút phụ và vạch ngăn cách đỉnh `NavigationBar` |
| `ink` | `#0F2A33` | Chữ tiêu đề và nội dung chính |
| `inkSoft` | `#3D5A64` | Chữ mô tả phụ, nhãn tab chưa chọn (tương phản `> 7:1` trên nền trắng) |
| `success` / `warning` / `error` | `#059669` / `#D97706` / `#DC2626` | Nhãn ngữ nghĩa (`MsStatusBadge`) và thông báo lỗi biểu mẫu |

### 2.2. Bộ 8 Thành phần Giao diện Dùng chung (`mobile/lib/shared/widgets/`)

1. **`MsFlatCard`**: Thẻ nền trắng `#FFFFFF`, viền `1dp` `#D5E7EC`, bo góc `8dp`, `elevation: 0`; khi có `onTap` dùng `InkWell` bo khớp góc `8dp` với màu gợn nhạt `primaryTint`.
2. **`MsButton`**: Hỗ trợ 3 biến thể (`primary`, `secondary` viền `border`, `danger`), chiều cao tối thiểu `48dp`, chữ `SemiBold 15sp`, có trạng thái `isLoading` (khóa bấm đúp + vòng xoay mảnh `18dp`) và `onPressed == null` (`Disabled`).
3. **`MsTextField`**: Ô nhập biểu mẫu có nhãn rõ phía trên (không dùng floating label cắt viền dễ rối với người lớn tuổi), chiều cao vùng chạm `>= 48dp`, viền mặc định `#D5E7EC`, viền focus `#0E7490` (`1.5dp`), viền lỗi `#DC2626` kèm dòng lỗi tiếng Việt bên dưới.
4. **`MsSelectChip`**: Chip chọn khung giờ / chuyên khoa / hồ sơ người khám (`minHeight: 48dp` hoặc vùng chạm `48dp`), trạng thái chưa chọn nền trắng viền `#D5E7EC`, trạng thái đã chọn nền `#ECFEFF` viền `#0E7490` kèm icon dấu tích `#0E7490`.
5. **`MsStatusBadge`**: Nhãn trạng thái phẳng kết hợp **Icon + Chữ** cho 4 mức (`info`/`primary`, `success`, `warning`, `error`), không bao giờ chỉ hiển thị màu đơn lẻ.
6. **`MsSectionHeader`**: Tiêu đề khu vực (`16sp SemiBold`, màu `ink`) kèm mô tả phụ tùy chọn (`inkSoft`) và nút hành động phụ bên phải.
7. **`MsSkeleton`**: Khối xương tải dữ liệu phẳng (màu `#E9F6F9` chuyển sắc dịu sang `#F4FAFC`), dùng khi đang tải danh sách chuyên khoa/lịch hẹn thay cho hộp thoại xoay chặn màn hình.
8. **`MsStateView`**: Khối trạng thái hợp nhất cho `Empty` (danh sách rỗng) và `Error` (mất mạng / lỗi máy chủ), gồm icon phẳng trong khung tròn `primarySoft`, tiêu đề chính, mô tả tiếng Việt (`inkSoft`) và nút `MsButton` hành động (ví dụ: `"Thử lại"`).

### 2.3. Bố cục Khung Chính (`MainShellScreen`)

- **Thanh đầu trang (`AppBar`):** Nền `#FFFFFF`, không đổ bóng (`elevation: 0`, `scrolledUnderElevation: 0`), đường kẻ mảnh `1dp` màu `#D5E7EC` ở đáy, tiêu đề trái rõ ràng.
- **Vùng nội dung:** Bọc trong `SafeArea`, cuộn bằng `CustomScrollView` + `SliverPadding(16dp)` + `SliverList`/`SliverGrid` (tránh tuyệt đối lỗi cuộn lồng nhau).
- **Thanh điều hướng đáy (`NavigationBar`):** Nền `#FFFFFF`, vạch kẻ đỉnh `1dp` `#D5E7EC`, `elevation: 0`, `indicatorColor: #E9F6F9`, chiều cao chuẩn `68dp`, 4 mục có nhãn tiếng Việt ngắn gọn dưới icon.

## 3. Trạng thái Giao diện (Feedback States)

| State | Pattern trên Flutter (`MsTheme` & Shared Widgets) |
|-------|---------------------------------------------------|
| Default | Nền `#FFFFFF`, viền `#D5E7EC`, chữ `#0F2A33`, chữ phụ `#3D5A64`, không bóng đổ |
| Pressed / Ripple | `InkWell` màu `primaryTint` (`#E9F6F9`), nút chính chuyển màu `#164E63` |
| Focus | Viền `#0E7490` dày `1.5dp`, hỗ trợ điều hướng bàn phím & trình đọc màn hình (`Semantics`) |
| Disabled | Nút và ô nhập giảm tương phản có kiểm soát, khóa tương tác (`onPressed: null`) |
| Loading | Danh sách hiển thị `MsSkeleton`; nút hành động hiển thị `isLoading: true` khóa chạm lặp |
| Empty | `MsStateView.empty` kèm lời giải thích rõ ràng và nút gợi ý thao tác tiếp theo |
| Error | `MsStateView.error` hiển thị nguyên văn `message` tiếng Việt từ `ApiException` + nút `"Thử lại"` |
| Success | Cập nhật dữ liệu tức thì hoặc `SnackBar` phẳng viền `#059669` ngắn gọn ở đáy màn hình |

## 4. Anti-slop check

- [x] Không bịa số liệu ảo (ví dụ: không ghi giả `"10.000+ bệnh nhân tin dùng"` hay điểm sao giả)
- [x] Không nhồi nhét badge, thẻ thống kê trang trí thừa thãi hoặc gradient lòe loẹt
- [x] Không vẽ khung điện thoại giả bên trong giao diện
- [x] Độ tương phản chữ chính (`#0F2A33`) và chữ mô tả (`#3D5A64`) trên nền trắng đều vượt chuẩn WCAG AAA (`> 7:1`)
- [x] Tuân thủ tuyệt đối quy ước UI MediSchedule: bảng màu từ `theme.ts`, `elevation: 0` toàn cục, duy nhất một màu nhấn `#0E7490`
- [x] Không dùng chữ in nghiêng cho tiêu đề; phân cấp bằng độ đậm (`w400` / `w600`) của `Be Vietnam Pro`
- [x] Thích ứng màn hình nhỏ (`360dp`) tới máy tính bảng và co giãn an toàn khi `textScaler = 1.3`

## 5. Self-critique

- **Philosophy (5/5):** Giữ trọn tinh thần phòng khám hiện đại, sạch, phẳng, tối ưu giảm lo âu cho người bệnh.
- **Hierarchy (5/5):** Mỗi màn hình có điểm nhìn rõ từ tiêu đề → hành động chính → danh sách chuyên khoa phân tách bằng đường viền tinh tế.
- **Execution (5/5):** Triệt tiêu hoàn toàn bóng đổ và `surfaceTintColor` mặc định của Material 3 để khớp tuyệt đối với Ant Design theme trên Web.
- **Specificity (5/5):** Gắn trực tiếp từng mã màu, kích thước `dp`/`sp`, tên widget và endpoint `GET /api/public/specialties`.
- **Restraint (5/5):** Chỉ 4 tab cốt lõi và 8 widget nền tảng thật sự dùng lại xuyên suốt các lô sau.
- **Variety (4/5):** Cân bằng giữa lưới thẻ chuyên khoa, thẻ hành động, chip chọn và khối trạng thái rỗng/lỗi.
