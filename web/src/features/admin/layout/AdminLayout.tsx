import { ApartmentOutlined, BellOutlined, CalendarOutlined, ClockCircleOutlined, DesktopOutlined, DollarOutlined, ExperimentOutlined, IdcardOutlined, LayoutOutlined, LogoutOutlined, MedicineBoxOutlined, MenuOutlined, MessageOutlined, SafetyCertificateOutlined, ScheduleOutlined, SettingOutlined, SolutionOutlined, TeamOutlined, UserOutlined } from '@ant-design/icons'
import { useQuery } from '@tanstack/react-query'
import { Badge, Button, Menu, Spin, Tooltip } from 'antd'
import { Suspense, useEffect, useState, type ReactNode } from 'react'
import { Navigate, Outlet, useLocation, useNavigate } from 'react-router'
import { authApi, ROLE_LABEL } from '@/features/auth'
import { contentApi } from '@/features/landing'
import { StaffChatWidget, useStaffUnread, useSupportStream } from '@/features/support'
import { tokenStore } from '@/shared/api/http'
import StaffNotificationBell from '@/shared/ui/StaffNotificationBell'
import '../admin.css'

type MenuItem = { key: string; icon: JSX.Element; label: ReactNode; children?: MenuItem[] }

const BOOKINGS = '/admin/bookings'
const RECEPTION = '/admin/reception'
const RECEPTION_PATIENTS = '/admin/reception-patients'
const PHARMACY = '/admin/pharmacy'
const LAB = '/admin/lab'
const FOLLOW_UPS = '/admin/follow-ups'
const SUPPORT = '/admin/support'
/** Trang lễ tân được vào; trang dược sĩ, xét nghiệm, support chỉ ADMIN + vai trò tương ứng. */
const RECEPTIONIST_PAGES = [BOOKINGS, RECEPTION, RECEPTION_PATIENTS, FOLLOW_UPS]
const PHARMACIST_PAGES = [PHARMACY]
const LAB_TECH_PAGES = [LAB]
const CHAT_ROLES = ['ADMIN', 'SUPPORT']

const pathMatches = (pathname: string, key: string) => pathname === key || pathname.startsWith(`${key}/`)

const MENU: MenuItem[] = [
  { key: BOOKINGS, icon: <ScheduleOutlined />, label: 'Lịch hẹn' },
  { key: RECEPTION, icon: <SolutionOutlined />, label: 'Lễ tân' },
  { key: RECEPTION_PATIENTS, icon: <IdcardOutlined />, label: 'Hồ sơ bệnh nhân' },
  { key: '/admin/doctor', icon: <MedicineBoxOutlined />, label: 'Bác sĩ' },
  { key: PHARMACY, icon: <ExperimentOutlined />, label: 'Dược sĩ' },
  { key: LAB, icon: <ExperimentOutlined />, label: 'Xét nghiệm' },
  { key: '/admin/work-schedule', icon: <CalendarOutlined />, label: 'Lịch làm việc' },
  { key: FOLLOW_UPS, icon: <BellOutlined />, label: 'Nhắc tái khám' },
  { key: SUPPORT, icon: <MessageOutlined />, label: 'Chat CSKH' },
  {
    key: 'accounts', icon: <SafetyCertificateOutlined />, label: 'Quản trị',
    children: [
      { key: '/admin/staff', icon: <TeamOutlined />, label: 'Nhân viên' },
      { key: '/admin/patients', icon: <UserOutlined />, label: 'Bệnh nhân' },
    ],
  },
  {
    key: 'settings', icon: <SettingOutlined />, label: 'Cài đặt',
    children: [
      { key: '/admin/homepage', icon: <LayoutOutlined />, label: 'Trang chủ' },
      { key: '/admin/specialties', icon: <ApartmentOutlined />, label: 'Chuyên khoa' },
      { key: '/admin/work-shifts', icon: <ClockCircleOutlined />, label: 'Ca làm việc' },
      { key: '/admin/prices', icon: <DollarOutlined />, label: 'Bảng giá' },
    ],
  },
]

/** Lọc menu theo role và kèm số hội thoại chưa đọc. */
function menuFor(role: string, unread: number): MenuItem[] {
  const items = role === 'RECEPTIONIST'
    ? MENU.filter((m) => RECEPTIONIST_PAGES.includes(m.key))
    : role === 'SUPPORT'
      ? MENU.filter((m) => m.key === SUPPORT)
      : role === 'PHARMACIST'
        ? MENU.filter((m) => PHARMACIST_PAGES.includes(m.key))
        : role === 'LAB_TECH'
          ? MENU.filter((m) => LAB_TECH_PAGES.includes(m.key))
          : MENU.filter((m) => m.key !== RECEPTION_PATIENTS)

  return items.map((m) => (m.key === SUPPORT && unread > 0
    ? { ...m, label: <span className="admin-menu-badge">{m.label}<Badge count={unread} size="small" /></span> }
    : m))
}

function findActive(pathname: string) {
  for (const m of MENU) {
    if (!m.children) {
      if (pathMatches(pathname, m.key)) return { key: m.key, parent: undefined }
      continue
    }
    const child = m.children.find((c) => pathMatches(pathname, c.key))
    if (child) return { key: child.key, parent: m.key }
  }
  return { key: '', parent: undefined }
}

export default function AdminLayout() {
  const navigate = useNavigate()
  const { pathname } = useLocation()
  const { data: me, isLoading } = useQuery({ queryKey: ['me'], queryFn: authApi.me })
  const { data: homepage } = useQuery({ queryKey: ['homepage'], queryFn: contentApi.homepage })
  const active = findActive(pathname)
  const [openKeys, setOpenKeys] = useState<string[]>([])
  const [collapsed, setCollapsed] = useState(true)
  useEffect(() => setOpenKeys(active.parent ? [active.parent] : []), [active.parent])

  const canChat = !!me && CHAT_ROLES.includes(me.role)
  useSupportStream(canChat)
  const unread = useStaffUnread(canChat)

  if (isLoading) return <Spin fullscreen />
  if (!me) return <Navigate to="/login" replace />
  if (me.role !== 'ADMIN' && me.role !== 'RECEPTIONIST' && me.role !== 'PHARMACIST' && me.role !== 'LAB_TECH' && me.role !== 'SUPPORT') {
    return <Navigate to="/" replace />
  }
  if (me.role === 'RECEPTIONIST' && !RECEPTIONIST_PAGES.some((p) => pathMatches(pathname, p))) {
    return <Navigate to={BOOKINGS} replace />
  }
  if (me.role === 'PHARMACIST' && !PHARMACIST_PAGES.some((p) => pathMatches(pathname, p))) {
    return <Navigate to={PHARMACY} replace />
  }
  if (me.role === 'LAB_TECH' && !LAB_TECH_PAGES.some((p) => pathMatches(pathname, p))) {
    return <Navigate to={LAB} replace />
  }
  if (me.role === 'SUPPORT' && !pathMatches(pathname, SUPPORT)) {
    return <Navigate to={SUPPORT} replace />
  }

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
          {...(collapsed ? {} : { openKeys, onOpenChange: setOpenKeys })}
          items={menuFor(me.role, unread)}
          onClick={(e) => {
            navigate(e.key)
            setCollapsed(true)
          }}
        />
        <div className="admin-user">
          {(me.role === 'RECEPTIONIST' || me.role === 'ADMIN') && (
            <Tooltip title="Mở màn hình gọi số khu chờ" placement="right">
              <Button
                size="small"
                icon={<DesktopOutlined />}
                className="admin-logout"
                onClick={() => window.open('/queue-display', '_blank', 'noopener,noreferrer')}
                aria-label="Màn hình gọi số"
                block={!collapsed}
              >
                {!collapsed && 'Màn hình gọi số'}
              </Button>
            </Tooltip>
          )}
          {!collapsed && (
            <div className="admin-user-info">
              <b>{me.fullName}</b>
              <span className="admin-user-sub">{ROLE_LABEL[me.role]}</span>
            </div>
          )}
          <Tooltip title="Đăng xuất" placement="right">
            <Button
              size="small"
              icon={<LogoutOutlined />}
              className="admin-logout"
              onClick={logout}
              aria-label="Đăng xuất"
              block={!collapsed}
            >
              {!collapsed && 'Đăng xuất'}
            </Button>
          </Tooltip>
        </div>
      </aside>
      <main className="admin-main">
        <header className="ms-topbar">
          <div className="ms-topbar-user">
            <b>{me.fullName}</b>
            <span className="ms-topbar-role">{ROLE_LABEL[me.role]}</span>
          </div>
          {(me.role === 'RECEPTIONIST' || me.role === 'ADMIN') && (
            <StaffNotificationBell title="Thông báo lễ tân" />
          )}
        </header>
        <div className="ms-main-body">
          <Outlet />
        </div>
      </main>
      {me.role === 'ADMIN' && (
        <Suspense fallback={null}>
          <StaffChatWidget />
        </Suspense>
      )}
    </div>
  )
}
