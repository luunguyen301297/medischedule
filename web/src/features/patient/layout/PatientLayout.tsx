import { useQuery } from '@tanstack/react-query'
import { Spin } from 'antd'
import { Navigate, NavLink, Outlet, useLocation, useNavigate } from 'react-router'
import { authApi } from '@/features/auth'
import { UserMenu } from '@/features/home'
import { contentApi } from '@/features/landing'
import { tokenStore } from '@/shared/api/http'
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
      <header className="pt-top">
        <div className="pt-top-in">
          <button type="button" className="pt-brand" onClick={() => navigate('/')} aria-label="Về trang chủ">
            <span className="brand-logo">
              <span className="brand-mark" aria-hidden="true">
                <svg width="20" height="20" viewBox="0 0 24 24" fill="currentColor"><path d="M9 2h6v7h7v6h-7v7H9v-7H2V9h7z" /></svg>
              </span>
              {homepage?.intro.brandName ?? 'MediSchedule'}
            </span>
          </button>
          <nav className="pt-nav" aria-label="Khu bệnh nhân">
            <NavLink to="/me/appointments" className={({ isActive }) => (isActive ? 'on' : undefined)}>Lịch hẹn</NavLink>
            <NavLink
              to="/me/history"
              className={({ isActive }) => (isActive || inRecord ? 'on' : undefined)}
            >
              Lịch sử khám
            </NavLink>
          </nav>
          <UserMenu me={me} onLogout={logout} />
        </div>
      </header>
      <main className="pt-main">
        <Outlet />
      </main>
    </div>
  )
}
