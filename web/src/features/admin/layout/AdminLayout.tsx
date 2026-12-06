import { ApartmentOutlined, CalendarOutlined, ClockCircleOutlined, ExperimentOutlined, LayoutOutlined, LogoutOutlined, MedicineBoxOutlined, MenuOutlined, SafetyCertificateOutlined, ScheduleOutlined, SettingOutlined, SolutionOutlined, TeamOutlined, UserOutlined } from '@ant-design/icons'
import { useQuery } from '@tanstack/react-query'
import { Button, Menu, Spin, Tooltip } from 'antd'
import { useEffect, useState } from 'react'
import { Navigate, Outlet, useLocation, useNavigate } from 'react-router'
import { authApi, ROLE_LABEL } from '@/features/auth'
import { contentApi } from '@/features/landing'
import { tokenStore } from '@/shared/api/http'
import '../admin.css'

type MenuItem = { key: string; icon: JSX.Element; label: string; children?: MenuItem[] }

const BOOKINGS = '/admin/bookings'
const RECEPTION = '/admin/reception'
const PHARMACY = '/admin/pharmacy'
/** Phạm vi quyền trang lễ tân. */
const RECEPTIONIST_PAGES = [BOOKINGS, RECEPTION]
/** Phạm vi quyền trang dược sĩ. */
const PHARMACIST_PAGES = [PHARMACY]

const MENU: MenuItem[] = [
  { key: BOOKINGS, icon: <ScheduleOutlined />, label: 'Lịch hẹn' },
  { key: RECEPTION, icon: <SolutionOutlined />, label: 'Lễ tân' },
  { key: '/admin/doctor', icon: <MedicineBoxOutlined />, label: 'Bác sĩ' },
  { key: PHARMACY, icon: <ExperimentOutlined />, label: 'Dược sĩ' },
  { key: '/admin/work-schedule', icon: <CalendarOutlined />, label: 'Lịch làm việc' },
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
    ],
  },
]

const menuFor = (role: string) => {
  if (role === 'RECEPTIONIST') return MENU.filter((m) => RECEPTIONIST_PAGES.includes(m.key))
  if (role === 'PHARMACIST') return MENU.filter((m) => PHARMACIST_PAGES.includes(m.key))
  return MENU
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

/** Khung khu quản trị: ADMIN đủ; RECEPTIONIST chỉ hai trang lễ tân; PHARMACIST chỉ trang Dược sĩ. */
export default function AdminLayout() {
  const navigate = useNavigate()
  const { pathname } = useLocation()
  const { data: me, isLoading } = useQuery({ queryKey: ['me'], queryFn: authApi.me })
  const { data: homepage } = useQuery({ queryKey: ['homepage'], queryFn: contentApi.homepage })
  const active = findActive(pathname)
  const [openKeys, setOpenKeys] = useState<string[]>([])
  const [collapsed, setCollapsed] = useState(true)
  useEffect(() => setOpenKeys(active.parent ? [active.parent] : []), [active.parent])

  if (isLoading) return <Spin fullscreen />
  if (!me) return <Navigate to="/login" replace />
  if (!['ADMIN', 'RECEPTIONIST', 'PHARMACIST'].includes(me.role)) return <Navigate to="/" replace />
  if (me.role === 'RECEPTIONIST' && !RECEPTIONIST_PAGES.some((p) => pathname.startsWith(p))) {
    return <Navigate to={BOOKINGS} replace />
  }
  if (me.role === 'PHARMACIST' && !PHARMACIST_PAGES.some((p) => pathname.startsWith(p))) {
    return <Navigate to={PHARMACY} replace />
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
          openKeys={openKeys}
          onOpenChange={setOpenKeys}
          items={menuFor(me.role)}
          onClick={({ key }) => !key.startsWith('accounts') && !key.startsWith('settings') && navigate(key)}
        />
        <div className="admin-user">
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
      <main className="admin-main"><Outlet /></main>
    </div>
  )
}
