import { UserOutlined } from '@ant-design/icons'

/** Chữ cái đầu của hai từ cuối trong tên ("Nguyễn Văn Lưu" → "VL"). */
const initials = (name: string) =>
  name.trim().split(/\s+/).slice(-2).map((w) => w[0]?.toUpperCase() ?? '').join('')

/** Ảnh đại diện tròn kiểu ứng dụng nhắn tin: bệnh nhân hiện chữ cái đầu, khách vãng lai hiện biểu tượng người. */
export default function Avatar({ name, visitor }: { name: string; visitor?: boolean }) {
  return (
    <span className={visitor ? 'sc-avatar is-visitor' : 'sc-avatar'} aria-hidden>
      {visitor ? <UserOutlined /> : initials(name)}
    </span>
  )
}
