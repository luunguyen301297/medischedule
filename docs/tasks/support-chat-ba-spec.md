# BA SPEC: Chat chăm sóc khách hàng (CSKH)

- **Trạng thái:** Đã phê duyệt
- **Độ phức tạp:** Lớn
- **Domain:** Chăm sóc khách hàng (support)

## 1. Tổng quan & Mục tiêu

Khách đang xem trang chủ hoặc đang đặt lịch thường có câu hỏi (giá, bác sĩ, giờ trống, cách chuẩn bị trước khi khám)
nhưng hiện chỉ có cách gọi điện. Tính năng thêm một ô chat để khách nhắn trực tiếp cho nhân viên CSKH và nhận trả lời
ngay trên trang, giúp giữ khách ở lại và tăng tỉ lệ đặt lịch.

Phạm vi:

- **Phía khách:** ô chat nổi ở góc màn hình trên trang chủ (khách vãng lai, chưa đăng nhập) và trên trang chủ kèm đặt lịch
  của bệnh nhân đã đăng nhập.
- **Phía nhân viên:** vai trò mới **CSKH**; khu quản trị có menu "Chat CSKH" (trang làm việc chính) và ô chat nổi trên
  mọi trang quản trị để trả lời nhanh.
- **Ngoài phạm vi:** chatbot/AI tự trả lời, gửi ảnh/tệp, chat trên app mobile, đánh giá chất lượng hội thoại, báo cáo
  thống kê CSKH, thông báo email/SMS khi có tin nhắn.

Quyết định từ GATE 1:

| Câu hỏi | Quyết định |
|---|---|
| Ai trả lời chat | Thêm vai trò mới **CSKH**; Quản trị viên cũng xem và trả lời được |
| Khách vãng lai cần nhập gì | Không hỏi gì, chat ngay |
| Dạng ô chat ở màn quản trị | Cả hai: trang "Chat CSKH" và ô chat nổi |
| Chia hội thoại | Hàng chung; người trả lời đầu tiên được gán phụ trách, người khác vẫn xem và trả lời được |

## 2. Danh sách User Stories

- **US-01:** Với vai trò là khách vãng lai trên trang chủ, tôi muốn mở ô chat và nhắn ngay không cần đăng nhập hay điền
  thông tin, để hỏi nhanh trước khi quyết định đặt lịch.
- **US-02:** Với vai trò là bệnh nhân đã đăng nhập, tôi muốn chat với CSKH ngay trên trang đặt lịch, và nhân viên biết
  tôi là ai, để được hỗ trợ đúng với tài khoản và lịch hẹn của mình.
- **US-03:** Với vai trò là khách (vãng lai hoặc đã đăng nhập), tôi muốn thấy tin trả lời xuất hiện ngay không phải tải
  lại trang, và xem lại tin cũ khi mở lại ô chat, để cuộc trò chuyện liền mạch.
- **US-04:** Với vai trò là nhân viên CSKH, tôi muốn thấy danh sách hội thoại (mới, đang xử lý, đã đóng) với số tin chưa
  đọc, để không bỏ sót khách nào.
- **US-05:** Với vai trò là nhân viên CSKH, tôi muốn trả lời khách từ trang "Chat CSKH" hoặc từ ô chat nổi khi đang ở
  trang quản trị khác, để vừa làm việc khác vừa trả lời nhanh.
- **US-06:** Với vai trò là nhân viên CSKH, tôi muốn biết hội thoại nào đã có người phụ trách, để không hai người cùng
  trả lời một khách mà không biết nhau.
- **US-07:** Với vai trò là nhân viên CSKH, tôi muốn đóng hội thoại đã xong, để danh sách việc đang chờ gọn lại.
- **US-08:** Với vai trò là quản trị viên, tôi muốn tạo tài khoản nhân viên với vai trò CSKH và tự xem/trả lời chat, để
  vận hành và giám sát kênh chat.

## 3. Tiêu chí nghiệm thu (BDD)

### Ô chat phía khách

- **AC-01 (Luồng chính):** Với điều kiện khách chưa đăng nhập đang ở trang chủ, khi bấm nút chat ở góc màn hình, thì ô
  chat mở ra với lời chào và ô nhập tin; khách gõ và gửi được ngay, không bị hỏi tên, số điện thoại hay yêu cầu đăng nhập.
- **AC-02 (Luồng chính):** Với điều kiện bệnh nhân đã đăng nhập đang ở trang chủ kèm đặt lịch, khi mở ô chat và gửi tin,
  thì hội thoại gắn với tài khoản đó; nhân viên thấy họ tên, số điện thoại và email của bệnh nhân.
- **AC-03 (Luồng chính):** Với điều kiện khách đang mở ô chat, khi nhân viên gửi trả lời, thì tin hiện trong ô chat của
  khách trong vòng vài giây mà khách không phải tải lại trang.
- **AC-04 (Luồng chính):** Với điều kiện khách đang thu nhỏ ô chat, khi có tin trả lời mới, thì nút chat hiện dấu số tin
  chưa đọc; mở ô chat ra thì dấu biến mất.
- **AC-05 (Luồng chính):** Với điều kiện khách vãng lai đã chat, khi tải lại trang hoặc quay lại sau trên cùng trình
  duyệt, thì ô chat hiện lại hội thoại cũ và tiếp tục được (xem GĐ-01).
- **AC-06 (Luồng chính):** Với điều kiện bệnh nhân đã đăng nhập đã chat, khi đăng nhập trên thiết bị hoặc trình duyệt
  khác, thì vẫn thấy hội thoại cũ của tài khoản.
- **AC-07 (Trường hợp biên):** Với điều kiện khách vãng lai đã chat rồi mới đăng nhập trên cùng trình duyệt, khi mở ô
  chat sau đăng nhập, thì thấy hội thoại của tài khoản (nếu có) chứ không thấy hội thoại vãng lai trước đó; hội thoại vãng
  lai vẫn nằm trong danh sách của nhân viên (xem GĐ-02).
- **AC-08 (Trường hợp biên):** Với điều kiện khách gửi tin rỗng hoặc chỉ có khoảng trắng, khi bấm gửi, thì không gửi được.
  Tin dài hơn 2.000 ký tự thì không gửi được và báo rõ giới hạn (xem GĐ-05).
- **AC-09 (Trường hợp biên):** Với điều kiện mất kết nối mạng hoặc máy chủ, khi khách gửi tin, thì tin hiện trạng thái
  gửi lỗi kèm nút gửi lại, không âm thầm mất tin.
- **AC-10 (Trường hợp biên):** Với điều kiện hội thoại của khách đã bị nhân viên đóng, khi khách gửi tin mới, thì hội
  thoại được mở lại (trạng thái về "Mới" trong hàng chờ, giữ lịch sử cũ) và nhân viên thấy như hội thoại cần xử lý.
- **AC-11 (Trường hợp biên):** Với điều kiện không có nhân viên CSKH nào đang trực, khi khách gửi tin, thì tin vẫn được
  lưu và khách thấy dòng nhắc "Nhân viên sẽ trả lời sớm nhất có thể" (xem GĐ-03).
- **AC-12 (Quyền):** Với điều kiện người đăng nhập là bác sĩ, dược sĩ hoặc lễ tân, khi vào trang chủ, thì không có ô chat
  khách (các vai trò này không chat với CSKH qua kênh này).
- **AC-13 (Quyền):** Với điều kiện có một khách bất kỳ, khi khách đó cố đọc hoặc gửi tin vào hội thoại không phải của
  mình, thì bị từ chối.

### Phía nhân viên CSKH (khu quản trị)

- **AC-14 (Luồng chính):** Với điều kiện nhân viên có vai trò CSKH đăng nhập, khi vào hệ thống, thì được đưa thẳng tới
  khu quản trị trang "Chat CSKH"; menu chỉ hiện "Chat CSKH" (vai trò CSKH không vào các trang quản trị khác).
- **AC-15 (Luồng chính):** Với điều kiện có hội thoại, khi mở trang "Chat CSKH", thì thấy danh sách bên trái gồm tên khách
  (khách vãng lai hiện "Khách #<mã ngắn>"), dòng tin cuối, thời gian tin cuối, số tin chưa đọc, người phụ trách; sắp xếp
  hội thoại có tin mới nhất lên đầu; lọc được theo trạng thái Mới / Đang xử lý / Đã đóng và theo "Của tôi".
- **AC-16 (Luồng chính):** Với điều kiện nhân viên chọn một hội thoại, khi khung chat bên phải mở, thì thấy toàn bộ lịch
  sử tin, thông tin khách (bệnh nhân: họ tên, SĐT, email; khách vãng lai: chỉ là khách vãng lai), và số tin chưa đọc của
  hội thoại đó về 0.
- **AC-17 (Luồng chính):** Với điều kiện hội thoại đang ở trạng thái "Mới" (chưa ai phụ trách), khi một nhân viên gửi tin
  trả lời đầu tiên, thì hội thoại chuyển sang "Đang xử lý" và gán nhân viên đó phụ trách; mọi nhân viên khác thấy ngay tên
  người phụ trách.
- **AC-18 (Trường hợp biên):** Với điều kiện hai nhân viên cùng trả lời một hội thoại "Mới" gần như cùng lúc, khi cả hai
  gửi, thì cả hai tin đều được lưu và hiện đúng thứ tự, nhưng chỉ người gửi trước được gán phụ trách.
- **AC-19 (Luồng chính):** Với điều kiện hội thoại đã có người phụ trách, khi một nhân viên khác gửi tin, thì tin được
  gửi bình thường, người phụ trách không đổi; mỗi tin của nhân viên ghi rõ ai gửi (nhân viên thấy tên, khách chỉ thấy
  "CSKH MediSchedule" — xem GĐ-04).
- **AC-20 (Luồng chính):** Với điều kiện khách gửi tin mới, khi nhân viên đang ở bất kỳ trang quản trị nào, thì trong vài
  giây: danh sách hội thoại cập nhật, menu "Chat CSKH" và nút ô chat nổi hiện tổng số hội thoại có tin chưa đọc.
- **AC-21 (Luồng chính):** Với điều kiện người có quyền chat đang ở một trang quản trị khác trang "Chat CSKH" (thực tế là
  ADMIN, vì CSKH chỉ có trang này — GĐ-07), khi bấm nút chat nổi, thì mở
  khung nhỏ có danh sách hội thoại rút gọn, chọn một hội thoại để đọc và trả lời ngay; trạng thái đọc/chưa đọc đồng bộ với
  trang "Chat CSKH".
- **AC-22 (Luồng chính):** Với điều kiện hội thoại đang mở, khi nhân viên bấm "Đóng hội thoại", thì trạng thái thành "Đã
  đóng", hội thoại rời bộ lọc mặc định; khách không bị báo gì và vẫn nhắn tiếp được (AC-10).
- **AC-23 (Trường hợp biên):** Với điều kiện nhân viên đang mở hội thoại thì mất kết nối, khi kết nối lại, thì danh sách
  và khung chat tự cập nhật các tin bị lỡ, không cần tải lại trang.
- **AC-24 (Quyền):** Với điều kiện người đăng nhập là bác sĩ, dược sĩ, lễ tân hoặc bệnh nhân, khi gọi tới chức năng xem
  danh sách hội thoại hoặc trả lời với tư cách nhân viên, thì bị từ chối.

### Quản lý vai trò CSKH

- **AC-25 (Luồng chính):** Với điều kiện quản trị viên ở trang "Nhân viên", khi tạo hoặc sửa nhân viên, thì chọn được vai
  trò "CSKH"; danh sách nhân viên hiện nhãn vai trò "CSKH".
- **AC-26 (Luồng chính):** Với điều kiện người đăng nhập là quản trị viên, khi vào khu quản trị, thì thấy menu "Chat CSKH"
  và ô chat nổi, làm được mọi việc như nhân viên CSKH (AC-15 → AC-22).
- **AC-27 (Trường hợp biên):** Với điều kiện nhân viên CSKH bị khoá tài khoản, khi hội thoại đang do người đó phụ trách,
  thì hội thoại vẫn hiện người phụ trách cũ và nhân viên khác vẫn trả lời được (không cần chuyển giao).

## 4. Ảnh hưởng liên Capability

Full Pipeline, tính năng mới; chưa có KB domain. Điểm chạm vào phần sẵn có (cho SA và QA hồi quy):

- **auth / vai trò:** thêm vai trò CSKH vào danh sách vai trò, chuyển hướng sau đăng nhập (`HomePage`), nhãn vai trò
  (`ROLE_LABEL`), danh sách vai trò khi tạo nhân viên (`STAFF_ROLES`).
- **Khu quản trị:** `AdminLayout` (cho vai trò CSKH vào, lọc menu, thêm menu và ô chat nổi).
- **Trang chủ:** `LandingLayout` dùng chung cho khách vãng lai (`LoginPage`) và bệnh nhân (`HomePage`) — ô chat gắn ở đây.
- **Hồi quy đề xuất cho QA:** đăng nhập và chuyển hướng theo từng vai trò; quyền vào khu quản trị của ADMIN/RECEPTIONIST
  không đổi; tạo/sửa nhân viên; trang chủ và đặt lịch vẫn dùng được khi ô chat đang mở (không che nút đặt lịch trên màn
  hình hẹp).

## 5. Giả định

- **GĐ-01:** Khách vãng lai được nhận diện theo trình duyệt; xoá dữ liệu trình duyệt hoặc đổi máy thì mất đường vào hội
  thoại cũ (nhân viên vẫn thấy). — áp dụng AC-05. Nếu sai (cần khôi phục trên máy khác) thì phải hỏi SĐT/email khách, trái
  quyết định "chat ngay".
- **GĐ-02:** Không gộp hội thoại vãng lai vào tài khoản khi khách đăng nhập sau đó. — áp dụng AC-07. Nếu sai thì thêm
  bước gộp hội thoại khi đăng nhập.
- **GĐ-03:** Không có lịch trực / giờ làm việc của CSKH; dòng nhắc ở AC-11 luôn hiện dưới tin đầu tiên của khách cho tới
  khi có nhân viên trả lời. — áp dụng AC-11. Nếu cần giờ làm việc thì thêm cấu hình giờ trực và tin tự động ngoài giờ.
- **GĐ-04:** Khách chỉ thấy tên chung "CSKH MediSchedule", không thấy tên nhân viên. — áp dụng AC-19. Nếu muốn hiện tên
  thì chỉ đổi hiển thị.
- **GĐ-05:** Chỉ gửi văn bản thuần, tối đa 2.000 ký tự/tin; không ảnh, tệp, emoji picker (emoji gõ từ bàn phím vẫn được).
  — áp dụng AC-08. Nếu cần gửi ảnh thì thêm phạm vi lưu tệp.
- **GĐ-06:** Mỗi khách (một trình duyệt vãng lai hoặc một tài khoản bệnh nhân) chỉ có **một** hội thoại liên tục; đóng
  rồi nhắn lại là mở lại hội thoại đó (AC-10), không tạo hội thoại mới. — áp dụng AC-05, AC-06, AC-10, AC-22.
- **GĐ-07:** Vai trò CSKH chỉ dùng trang "Chat CSKH", không vào Lịch hẹn/Lễ tân; ô chat nổi chỉ cần cho người đi lại giữa
  nhiều trang (ADMIN). — áp dụng AC-14, AC-21. Nếu CSKH cần đặt hộ lịch cho khách thì mở thêm quyền menu Lịch hẹn.
- **GĐ-08:** Lễ tân không trả lời chat. — áp dụng AC-12, AC-24. Nếu lễ tân kiêm CSKH thì cấp tài khoản CSKH riêng hoặc
  mở quyền cho lễ tân.
- **GĐ-09:** Chống spam ở mức cơ bản: giới hạn số tin mỗi phút của một khách vãng lai (ngưỡng do SA chọn); vượt ngưỡng
  thì báo khách chờ một lát. — áp dụng AC-01, AC-08.
- **GĐ-10:** Tin nhắn lưu vô thời hạn, không có chức năng xoá/sửa tin. — áp dụng toàn bộ. Nếu có chính sách lưu trữ thì
  thêm việc dọn dữ liệu định kỳ.
