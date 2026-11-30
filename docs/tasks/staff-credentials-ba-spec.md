# BA SPEC: Giấy tờ chuyên môn của nhân viên và dialog hồ sơ nhân viên mới

- **Trạng thái:** Đã phê duyệt
Status: Approved
- **Độ phức tạp:** Trung bình
- **Domain:** Quản trị nhân sự phòng khám (hồ sơ nhân viên)

## 1. Tổng quan & Mục tiêu

Phòng khám cần lưu bản scan/ảnh chứng chỉ hành nghề và bằng cấp của nhân viên để đối chiếu khi thanh tra, gia hạn hoặc
xếp chuyên môn. Hiện hồ sơ nhân viên chỉ có số chứng chỉ dạng chữ, không có bản gốc. Gần đây dialog hồ sơ đã bỏ bảng
Tài khoản, nhưng phần còn lại vẫn là một bảng hai cột khô cứng. Task này làm hai việc:

1. Admin thêm, xem và xoá giấy tờ chuyên môn (ảnh hoặc PDF) cho từng nhân viên. Giấy tờ chỉ admin xem được.
2. Thiết kế lại dialog hồ sơ nhân viên: thông tin chính nhìn được ngay, các nhóm thông tin tách bạch, giấy tờ xem dạng
   lưới ảnh thu nhỏ.

## 2. Danh sách User Stories

- **US-01:** Với vai trò là admin, tôi muốn tải lên ảnh hoặc PDF chứng chỉ hành nghề, bằng cấp của một nhân viên kèm
  loại và tên giấy tờ, để phòng khám có bản lưu đối chiếu.
- **US-02:** Với vai trò là admin, tôi muốn xem nhanh danh sách giấy tờ của nhân viên và mở to từng giấy tờ, để kiểm
  tra nội dung mà không phải tải file về.
- **US-03:** Với vai trò là admin, tôi muốn xoá giấy tờ tải nhầm hoặc đã thay bằng bản mới, để hồ sơ chỉ còn giấy tờ đúng.
- **US-04:** Với vai trò là admin, tôi muốn dialog hồ sơ nhân viên hiện rõ ai, vai trò gì, đang làm hay đã nghỉ, và
  chia thông tin thành từng nhóm, để đọc và sửa hồ sơ nhanh.
- **US-05:** Với vai trò là phòng khám, tôi muốn giấy tờ của nhân viên không xem được từ bên ngoài, để bảo vệ thông tin
  cá nhân trên giấy tờ (số CCCD, ngày sinh, ảnh chân dung).

## 3. Tiêu chí nghiệm thu (BDD)

### Giấy tờ chuyên môn

- **AC-01 (Luồng chính — thêm):** Với điều kiện admin đang mở hồ sơ một nhân viên đã có hồ sơ, khi chọn loại giấy tờ
  (Chứng chỉ hành nghề / Bằng cấp / Khác), nhập tên giấy tờ và chọn một file JPG, PNG, WEBP hoặc PDF không quá 10 MB, thì
  giấy tờ được lưu và hiện ngay trong mục "Chứng chỉ & bằng cấp" của dialog, kèm loại, tên và ngày tải lên.
- **AC-02 (Trường hợp biên — file sai):** Với điều kiện admin đang thêm giấy tờ, khi chọn file không thuộc JPG, PNG,
  WEBP, PDF hoặc lớn hơn 10 MB, thì hệ thống từ chối, báo rõ lý do bằng tiếng Việt và không lưu gì.
- **AC-03 (Trường hợp biên — thiếu thông tin):** Với điều kiện admin đang thêm giấy tờ, khi chưa chọn loại, chưa nhập
  tên (hoặc tên quá 150 ký tự) hoặc chưa chọn file, thì không lưu được và ô thiếu được báo lỗi tại chỗ.
- **AC-04 (Luồng chính — xem):** Với điều kiện nhân viên có giấy tờ, khi admin mở dialog hồ sơ, thì mục giấy tờ hiện
  dạng lưới thẻ: ảnh hiện ảnh thu nhỏ, PDF hiện biểu tượng PDF; mỗi thẻ có loại và tên. Bấm vào ảnh thì mở xem phóng to
  (lướt qua lại được giữa các ảnh), bấm vào PDF thì mở PDF ở tab mới.
- **AC-05 (Luồng chính — xoá):** Với điều kiện nhân viên có giấy tờ, khi admin bấm xoá một giấy tờ và xác nhận, thì giấy
  tờ biến mất khỏi danh sách và không mở lại được bằng đường dẫn cũ.
- **AC-06 (Trường hợp biên — trống):** Với điều kiện nhân viên chưa có giấy tờ nào, khi admin mở dialog, thì mục giấy tờ
  hiện trạng thái trống kèm nút "Thêm giấy tờ".
- **AC-07 (Trường hợp biên — giới hạn số lượng):** Với điều kiện nhân viên đã có 20 giấy tờ, khi admin thêm giấy tờ thứ
  21, thì hệ thống từ chối và báo đã đạt tối đa 20 giấy tờ.
- **AC-08 (Trường hợp biên — chưa có hồ sơ):** Với điều kiện tài khoản nhân viên chưa có hồ sơ nhân viên, khi admin mở
  dialog, thì mục giấy tờ báo cần lưu hồ sơ trước và không cho thêm giấy tờ.
- **AC-09 (Phân quyền):** Với điều kiện người dùng không phải admin (kể cả chính nhân viên đó) hoặc chưa đăng nhập, khi
  mở đường dẫn file hoặc gọi lấy danh sách, thêm, xoá giấy tờ, thì hệ thống từ chối và không trả nội dung file.
- **AC-10 (Mọi vai trò):** Với điều kiện nhân viên là bác sĩ, dược sĩ, lễ tân hoặc admin, khi mở hồ sơ, thì đều có mục
  giấy tờ và thao tác giống nhau.

### Dialog hồ sơ nhân viên mới

- **AC-11 (Phần đầu):** Với điều kiện admin mở hồ sơ nhân viên, thì phần đầu dialog hiện ảnh đại diện lớn, họ tên, vai
  trò, tình trạng (Đang làm việc / Đã nghỉ việc) và chuyên khoa nếu là bác sĩ; tiêu đề dialog vẫn là "Hồ sơ nhân viên ·
  <họ tên>".
- **AC-12 (Chia nhóm):** Với điều kiện admin đang xem hồ sơ, thì thông tin chia hai nhóm có tiêu đề: "Chuyên môn"
  (chuyên khoa, học hàm/học vị, số chứng chỉ hành nghề, nhận chỉ định đích danh — chỉ với bác sĩ; nhóm này ẩn với vai
  trò khác) và "Chứng chỉ & bằng cấp".
- **AC-13 (Sửa):** Với điều kiện admin bấm Sửa, thì các trường của phần đầu và nhóm Chuyên môn thành ô nhập ngay tại
  chỗ (ảnh đại diện, tình trạng, các trường chuyên môn); Hủy trả về giá trị cũ, Lưu lưu như hiện nay. Mọi trường và quy
  tắc kiểm tra đang có được giữ nguyên.
- **AC-14 (Giao diện):** Với điều kiện dialog hiển thị, thì dùng màu theo bảng màu chung (một màu xanh chủ đạo, không
  đổ bóng), chữ và nhãn dễ đọc, dialog cuộn được khi nội dung dài và nút ở chân luôn nhìn thấy.

## 4. Ảnh hưởng liên Capability

Không áp dụng (Full Pipeline, tính năng mới; domain chưa có KB). Ghi chú cho QA: kiểm hồi quy việc sửa hồ sơ nhân viên
(ảnh đại diện, chuyên khoa, số chứng chỉ trùng, tình trạng) và ảnh đại diện bác sĩ ở trang chủ.

## 5. Giả định

- **GĐ-01:** Thêm và xoá giấy tờ có hiệu lực ngay, không phụ thuộc nút Sửa/Lưu của dialog — áp dụng AC-01, AC-05. Nếu
  sai thì giấy tờ phải gom vào chế độ Sửa và chỉ lưu khi bấm Lưu.
- **GĐ-02:** Giấy tờ không sửa được loại/tên sau khi tải lên; muốn đổi thì xoá rồi thêm lại — áp dụng AC-01, AC-05.
  Nếu sai thì cần thêm thao tác sửa thông tin giấy tờ.
- **GĐ-03:** Tối đa 20 giấy tờ mỗi nhân viên, tên tối đa 150 ký tự — áp dụng AC-03, AC-07. Nếu sai thì đổi con số.
- **GĐ-04:** Xoá giấy tờ là xoá hẳn (không thùng rác, không lịch sử) — áp dụng AC-05. Nếu sai thì cần lưu vết xoá.
- **GĐ-05:** Nhân viên tự xem giấy tờ của mình (trang của bác sĩ, dược sĩ) nằm ngoài phạm vi task này — áp dụng AC-09.
- **GĐ-06:** Bố cục dialog mới theo AC-11 đến AC-14; chi tiết hình ảnh do phase thiết kế quyết định theo quy ước UI của
  dự án.
