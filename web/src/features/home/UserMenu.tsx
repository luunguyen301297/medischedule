import { CalendarOutlined, FileTextOutlined, LogoutOutlined } from '@ant-design/icons'
import { Avatar, Divider, Dropdown, theme } from 'antd'
import type { MenuProps } from 'antd'
import { useNavigate } from 'react-router'
import type { UserResponse } from '@/features/auth'

/** Chữ cái đầu của tên (từ cuối, kiểu tên Việt) làm avatar. */
const initial = (name: string) => name.trim().split(/\s+/).pop()?.charAt(0).toUpperCase() ?? '?'

/** Lối vào khu bệnh nhân (AC-01): key là đường dẫn. */
const PATIENT_ITEMS: NonNullable<MenuProps['items']> = [
  { key: '/me/appointments', icon: <CalendarOutlined />, label: 'Lịch hẹn của tôi' },
  { key: '/me/history', icon: <FileTextOutlined />, label: 'Lịch sử khám' },
  { type: 'divider' },
]

/** Avatar góc phải thanh điều hướng; bấm mở thông tin tài khoản, lối vào khu bệnh nhân (vai trò Bệnh nhân) + đăng xuất. */
export default function UserMenu({ me, onLogout }: { me: UserResponse; onLogout: () => void }) {
  const { token } = theme.useToken()
  const navigate = useNavigate()
  const items: MenuProps['items'] = [
    ...(me.role === 'PATIENT' ? PATIENT_ITEMS : []),
    { key: 'logout', icon: <LogoutOutlined />, label: 'Đăng xuất', danger: true },
  ]
  return (
    <Dropdown
      trigger={['click']}
      placement="bottomRight"
      menu={{ items, onClick: ({ key }) => (key === 'logout' ? onLogout() : navigate(key)) }}
      dropdownRender={(menu) => (
        <div style={{ background: token.colorBgElevated, borderRadius: token.borderRadiusLG, border: `1px solid ${token.colorBorderSecondary}` }}>
          <div className="user-card">
            <b>{me.fullName}</b>
            <span>{me.email}</span>
            {me.phone && <span>{me.phone}</span>}
          </div>
          <Divider style={{ margin: 0 }} />
          {menu}
        </div>
      )}
    >
      <button type="button" className="nav-user" aria-label="Tài khoản">
        <Avatar size={34}>{initial(me.fullName)}</Avatar>
        <span className="nav-user-name">{me.fullName}</span>
      </button>
    </Dropdown>
  )
}
