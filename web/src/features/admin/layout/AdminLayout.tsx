import { ApartmentOutlined, BellOutlined, DollarOutlined, CalendarOutlined, ClockCircleOutlined, ExperimentOutlined, LayoutOutlined, LogoutOutlined, MedicineBoxOutlined, MenuOutlined, MessageOutlined, SafetyCertificateOutlined, ScheduleOutlined, SettingOutlined, SolutionOutlined, TeamOutlined, UserOutlined } from '@ant-design/icons'
import { useQuery } from '@tanstack/react-query'
import { Badge, Button, Menu, Spin, Tooltip } from 'antd'
import { Suspense, useEffect, useState, type ReactNode } from 'react'
import { Navigate, Outlet, useLocation, useNavigate } from 'react-router'
import { authApi, ROLE_LABEL } from '@/features/auth'
import { contentApi } from '@/features/landing'
import { StaffChatWidget, useStaffUnread, useSupportStream } from '@/features/support'
import { tokenStore } from '@/shared/api/http'
import '../admin.css'

type MenuItem = { key: string; icon: JSX.Element; label: ReactNode; children?: MenuItem[] }

const BOOKINGS = '/admin/bookings'
const RECEPTION = '/admin/reception'
const FOLLOW_UPS = '/admin/follow-ups'
const SUPPORT = '/admin/support'
/** Trang lễ tân được vào; các trang khác của khu quản trị chỉ ADMIN */
const RECEPTIONIST_PAGES = [BOOKINGS, RECEPTION, FOLLOW_UPS]
/** Vai trò dùng chat CSKH (AC-24, AC-26); CSKH chỉ có trang Chat CSKH (GĐ-07) */
const CHAT_ROLES = ['ADMIN', 'SUPPORT']

const MENU: MenuItem[] = [
  { key: BOOKINGS, icon: <ScheduleOutlined />, label: 'Lịch hẹn' },
  { key: RECEPTION, icon: <SolutionOutlined />, label: 'Lễ tân' },
  { key: '/admin/doctor', icon: <MedicineBoxOutlined />, label: 'Bác sĩ' },
  { key: '/admin/pharmacy', icon: <ExperimentOutlined />, label: 'Dược sĩ' },
  { key: '/admin/work-schedule', icon: <CalendarOutlined />, label: 'Lịch làm việc' },
  { key: FOLLOW_UPS, icon: <BellOutlined />, label: 'Nhắc tái khám' },
  { key: SUPPORT, icon: <MessageOutlined />, label: 'Chat CSKH' },
  {
    key: 'accounts',
    icon: <SafetyCertificateOutlined />,
    label: 'Quản trị',
    children: [
      { key: '/admin/staff', icon: <TeamOutlined />, label: 'Nhân viên' },
      { key: '/admin/patients', icon: <UserOutlined />, label: 'Bệnh nhân' },
    ],
  },
  {
    key: 'settings',
    icon: <SettingOutlined />,
    label: 'Cài đặt',
    children: [
      { key: '/admin/homepage', icon: <LayoutOutlined />, label: 'Trang chủ' },
      { key: '/admin/specialties', icon: <ApartmentOutlined />, label: 'Chuyên khoa' },
      { key: '/admin/work-shifts', icon: <ClockCircleOutlined />, label: 'Ca làm việc' },
      { key: '/admin/prices', icon: <DollarOutlined />, label: 'Bảng giá' },
    ],
  },
]

/** Lễ tân chỉ thấy Lịch hẹn, Lễ tân, Nhắc tái khám; CSKH chỉ thấy Chat CSKH; quản trị viên thấy đủ. Mục Chat CSKH kèm số hội thoại chưa đọc. */
function menuFor(role: string, unread: number): MenuItem[] {
  const items = role === 'RECEPTIONIST' ? MENU.filter((m) => RECEPTIONIST_PAGES.includes(m.key))
    : role === 'SUPPORT' ? MENU.filter((m) => m.key === SUPPORT)
    : MENU
  return items.map((m) => (m.key === SUPPORT && unread > 0
    ? { ...m, label: <span className="admin-menu-badge">{m.label}<Badge count={unread} size="small" /></span> }
    : m))
}

/** Mục lá đang khớp đường dẫn, kèm key menu cha (nếu có) để mở sẵn. */
function findActive(pathname: string) {
  for (const m of MENU) {
    if (!m.children) {
      if (pathname.startsWith(m.key)) return { key: m.key, parent: undefined }
      continue
    }
    const child = m.children.find((c) => pathname.startsWith(c.key))
    if (child) return { key: child.key, parent: m.key }
  }
  return { key: '', parent: undefined }
}

/** Khung khu quản trị: ADMIN vào đủ; RECEPTIONIST chỉ vào Lịch hẹn, Lễ tân, Nhắc tái khám; SUPPORT chỉ vào Chat CSKH. */
export default function AdminLayout() {
  const navigate = useNavigate()
  const { pathname } = useLocation()
  const { data: me, isLoading } = useQuery({ queryKey: ['me'], queryFn: authApi.me })
  // Cùng key với trang Thiết lập trang chủ: lưu tên mới là header đổi ngay
  const { data: homepage } = useQuery({ queryKey: ['homepage'], queryFn: contentApi.homepage })
  const active = findActive(pathname)
  const [openKeys, setOpenKeys] = useState<string[]>([])
  // Sidebar mặc định thu thành cột icon; chọn trang xong tự thu lại, nút 3 gạch để mở / thu
  const [collapsed, setCollapsed] = useState(true)
  // Menu cha mặc định đóng; đổi trang thì chỉ mở menu cha chứa trang đang active
  useEffect(() => setOpenKeys(active.parent ? [active.parent] : []), [active.parent])
  // Một kết nối SSE cho cả khu quản trị, dùng chung cho trang Chat CSKH và ô chat nổi
  const canChat = !!me && CHAT_ROLES.includes(me.role)
  useSupportStream(canChat)
  const unread = useStaffUnread(canChat)

  if (isLoading) return <Spin fullscreen />
  if (!me) return <Navigate to="/login" replace />
  if (me.role !== 'ADMIN' && me.role !== 'RECEPTIONIST' && me.role !== 'SUPPORT') return <Navigate to="/" replace />
  if (me.role === 'RECEPTIONIST' && !RECEPTIONIST_PAGES.some((p) => pathname.startsWith(p))) {
    return <Navigate to={BOOKINGS} replace />
  }
  if (me.role === 'SUPPORT' && !pathname.startsWith(SUPPORT)) return <Navigate to={SUPPORT} replace />

  const logout = () => {
    tokenStore.clear()
    navigate('/login', { replace: true })
  }

  return (
    <div className={collapsed ? 'admin-shell is-collapsed' : 'admin-shell'}>
      <aside className="admin-side">
        <div className="admin-side-head">
          {!collapsed && (
            <div className="brand-logo">
              <span className="brand-mark" aria-hidden="true">
                <svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor"><path d="M9 2h6v7h7v6h-7v7H9v-7H2V9h7z" /></svg>
              </span>
              {homepage?.intro.brandName}
            </div>
          )}
          <Button
            type="text"
            icon={<MenuOutlined />}
            className="admin-toggle"
            onClick={() => setCollapsed((c) => !c)}
            aria-label={collapsed ? 'Mở menu' : 'Thu gọn menu'}
            aria-expanded={!collapsed}
          />
        </div>
        <Menu
          theme="dark"
          mode="inline"
          inlineCollapsed={collapsed}
          selectedKeys={[active.key]}
          // Thu gọn thì menu con hiện dạng popup, không ép openKeys để popup tự đóng
          {...(collapsed ? {} : { openKeys, onOpenChange: setOpenKeys })}
          items={menuFor(me.role, unread)}
          onClick={(e) => {
            navigate(e.key)
            setCollapsed(true)
          }}
        />
        <div className="admin-user">
          {!collapsed && (
            <div>
              <b>{me.fullName}</b>
              <div className="admin-user-sub">
                {me.role === 'ADMIN' ? (me.username ?? me.email) : `${ROLE_LABEL[me.role]} · ${me.username ?? me.email}`}
              </div>
            </div>
          )}
          <Tooltip title={collapsed ? `Đăng xuất (${me.fullName})` : undefined} placement="right">
            <Button ghost className="admin-logout" icon={<LogoutOutlined />} onClick={logout} block aria-label="Đăng xuất">
              {!collapsed && 'Đăng xuất'}
            </Button>
          </Tooltip>
        </div>
      </aside>
      <main className="admin-main">
        <Outlet />
      </main>
      {/* Ô chat nổi chỉ cho ADMIN (người đi lại giữa nhiều trang); CSKH đã ở sẵn trang Chat CSKH (GĐ-07) */}
      {me.role === 'ADMIN' && (
        <Suspense fallback={null}>
          <StaffChatWidget />
        </Suspense>
      )}
    </div>
  )
}
