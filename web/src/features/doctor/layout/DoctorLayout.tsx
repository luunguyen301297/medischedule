import {
  CalendarOutlined,
  DesktopOutlined,
  DollarOutlined,
  ExperimentOutlined,
  FileSearchOutlined,
  HeartOutlined,
  LogoutOutlined,
  MedicineBoxOutlined,
  MenuOutlined,
  SafetyCertificateOutlined,
  SwapLeftOutlined,
} from '@ant-design/icons'
import { useQuery } from '@tanstack/react-query'
import { Badge, Button, Menu, Spin, Tooltip } from 'antd'
import { useState } from 'react'
import { Navigate, Outlet, useLocation, useNavigate } from 'react-router'
import { authApi, ROLE_LABEL } from '@/features/auth'
import { contentApi } from '@/features/landing'
import { tokenStore } from '@/shared/api/http'
import { doctorApi } from '../api'
import DoctorNotificationBell from '../components/DoctorNotificationBell'
import '../doctor.css'

const QUEUE_PATH = '/doctor/queue'
const SCHEDULE_PATH = '/doctor/schedule'
const CHRONIC_PATH = '/doctor/chronic'
const SUBS_PATH = '/doctor/substitutions'
const EMR_PATH = '/doctor/emr'
const INCOME_PATH = '/doctor/income'
const SECURITY_PATH = '/doctor/security'

export default function DoctorLayout() {
  const navigate = useNavigate()
  const { pathname } = useLocation()
  const [collapsed, setCollapsed] = useState(() =>
    typeof window !== 'undefined' ? window.innerWidth <= 900 : false,
  )

  const { data: me, isLoading } = useQuery({ queryKey: ['me'], queryFn: authApi.me })
  const { data: homepage } = useQuery({ queryKey: ['homepage'], queryFn: contentApi.homepage, staleTime: 60_000 })
  const allowed = !!me && (me.role === 'DOCTOR' || me.role === 'ADMIN')

  const { data: pendingSubs } = useQuery({
    queryKey: ['doctor', 'substitutions', 'PENDING'],
    queryFn: () => doctorApi.substitutions('PENDING'),
    enabled: allowed,
    refetchInterval: 30_000,
  })

  if (isLoading) return <Spin fullscreen />
  if (!me) return <Navigate to="/login" replace />
  if (!allowed) return <Navigate to="/" replace />

  const pendingCount = pendingSubs?.length ?? 0
  const activeKey = pathname.startsWith(SECURITY_PATH)
    ? SECURITY_PATH
    : pathname.startsWith(INCOME_PATH)
      ? INCOME_PATH
      : pathname.startsWith(CHRONIC_PATH)
        ? CHRONIC_PATH
        : pathname.startsWith(SCHEDULE_PATH)
          ? SCHEDULE_PATH
          : pathname.startsWith(EMR_PATH)
            ? EMR_PATH
            : pathname.startsWith(SUBS_PATH)
              ? SUBS_PATH
              : QUEUE_PATH

  const logout = () => {
    tokenStore.clear()
    navigate('/login', { replace: true })
  }

  const items = [
    {
      key: QUEUE_PATH,
      icon: <MedicineBoxOutlined />,
      label: 'Hàng đợi & Khám bệnh',
    },
    {
      key: SCHEDULE_PATH,
      icon: <CalendarOutlined />,
      label: 'Lịch trực & Báo bận',
    },
    {
      key: CHRONIC_PATH,
      icon: <HeartOutlined />,
      label: 'Bệnh nhân mạn tính',
    },
    {
      key: SUBS_PATH,
      icon: <ExperimentOutlined />,
      label: pendingCount > 0 ? (
        <span className="doc-menu-badge">
          Duyệt thay thế thuốc
          <Badge count={pendingCount} size="small" />
        </span>
      ) : (
        'Duyệt thay thế thuốc'
      ),
    },
    {
      key: EMR_PATH,
      icon: <FileSearchOutlined />,
      label: 'Tra cứu EMR',
    },
    {
      key: INCOME_PATH,
      icon: <DollarOutlined />,
      label: 'Thu nhập & Hoa hồng',
    },
    {
      key: SECURITY_PATH,
      icon: <SafetyCertificateOutlined />,
      label: 'Bảo mật 2FA',
    },
  ]

  return (
    <div className={collapsed ? 'doc-shell is-collapsed' : 'doc-shell'}>
      <aside className="doc-side">
        <div className="doc-side-head">
          {!collapsed && (
            <div className="brand-logo">
              <span className="brand-mark" aria-hidden="true">
                <svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor">
                  <path d="M9 2h6v7h7v6h-7v7H9v-7H2V9h7z" />
                </svg>
              </span>
              {homepage?.intro.brandName ?? 'MediSchedule'}
            </div>
          )}
          <Button
            type="text"
            icon={<MenuOutlined />}
            className="doc-toggle"
            onClick={() => setCollapsed((c) => !c)}
            aria-label={collapsed ? 'Mở menu' : 'Thu gọn menu'}
          />
        </div>

        <Menu
          theme="dark"
          mode="inline"
          inlineCollapsed={collapsed}
          selectedKeys={[activeKey]}
          items={items}
          onClick={(e) => navigate(e.key)}
        />

        <div className="doc-user">
          <Tooltip title="Mở màn hình gọi số khu chờ" placement="right">
            <Button
              size="small"
              icon={<DesktopOutlined />}
              className="doc-logout"
              ghost
              block={!collapsed}
              onClick={() => window.open('/queue-display', '_blank', 'noopener,noreferrer')}
            >
              {!collapsed && 'Màn hình gọi số'}
            </Button>
          </Tooltip>
          {me.role === 'ADMIN' && (
            <Tooltip title="Về khu Quản trị" placement="right">
              <Button
                size="small"
                icon={<SwapLeftOutlined />}
                className="doc-logout"
                ghost
                block={!collapsed}
                onClick={() => navigate('/admin/bookings')}
              >
                {!collapsed && 'Về khu Quản trị'}
              </Button>
            </Tooltip>
          )}
          {!collapsed && (
            <div className="doc-user-info">
              <b>{me.fullName}</b>
              <span className="doc-user-sub">{ROLE_LABEL[me.role]}</span>
            </div>
          )}
          <Tooltip title="Đăng xuất" placement="right">
            <Button
              size="small"
              icon={<LogoutOutlined />}
              className="doc-logout"
              onClick={logout}
              aria-label="Đăng xuất"
              block={!collapsed}
            >
              {!collapsed && 'Đăng xuất'}
            </Button>
          </Tooltip>
        </div>
      </aside>
      <main className="doc-main">
        <header className="ms-topbar">
          <div className="ms-topbar-user">
            <b>{me.fullName}</b>
            <span className="ms-topbar-role">{ROLE_LABEL[me.role]}</span>
          </div>
          <DoctorNotificationBell />
        </header>
        <div className="ms-main-body">
          <Outlet />
        </div>
      </main>
    </div>
  )
}
