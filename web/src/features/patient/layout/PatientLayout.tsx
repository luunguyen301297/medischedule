import { useQuery } from '@tanstack/react-query'
import { Spin } from 'antd'
import { Link, Navigate, NavLink, Outlet, useLocation, useNavigate } from 'react-router'
import { authApi } from '@/features/auth'
import { UserMenu } from '@/features/home'
import { contentApi, SiteNav } from '@/features/landing'
import { tokenStore } from '@/shared/api/http'
import NotificationBell from '../components/NotificationBell'
import '../patient.css'

/** Khung khu bệnh nhân: chỉ vai trò PATIENT; vai trò khác về trang sau đăng nhập của mình (AC-03). */
export default function PatientLayout() {
  const navigate = useNavigate()
  const { pathname } = useLocation()
  const { data: me, isLoading } = useQuery({ queryKey: ['me'], queryFn: authApi.me })
  const { data: homepage } = useQuery({ queryKey: ['homepage'], queryFn: contentApi.homepage, staleTime: 60_000 })

  if (isLoading) return <Spin fullscreen />
  if (!me) return <Navigate to="/login" replace />
  if (me.role !== 'PATIENT') return <Navigate to="/" replace />

  const logout = () => {
    tokenStore.clear()
    navigate('/login', { replace: true })
  }
  // Hồ sơ một lượt khám mở từ Lịch sử khám: giữ mục đó sáng trên thanh điều hướng
  const inRecord = pathname.startsWith('/me/records/')

  return (
    <div className="pt-shell">
      {/* Cùng thanh điều hướng với trang chủ (SiteNav): vị trí logo, mục, hotline, tài khoản không đổi khi chuyển trang */}
      <SiteNav
        brandName={homepage?.intro.brandName ?? 'MediSchedule'}
        hotline={homepage?.intro.hotline}
        onHome={() => navigate('/')}
        homeLabel="Về trang chủ"
        right={<><NotificationBell /><UserMenu me={me} onLogout={logout} /></>}
      >
        <Link to="/#dat-lich">Đặt lịch khám</Link>
        <NavLink to="/me/appointments" className={({ isActive }) => (isActive ? 'on' : undefined)}>Lịch hẹn của tôi</NavLink>
        <NavLink to="/me/history" className={({ isActive }) => (isActive || inRecord ? 'on' : undefined)}>
          Lịch sử khám
        </NavLink>
        <NavLink to="/me/profile" className={({ isActive }) => (isActive ? 'on' : undefined)}>Hồ sơ bệnh án</NavLink>
      </SiteNav>
      <main className="pt-main">
        <Outlet />
      </main>
    </div>
  )
}
