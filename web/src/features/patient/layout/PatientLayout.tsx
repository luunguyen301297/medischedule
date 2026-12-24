import { CalendarOutlined } from '@ant-design/icons'
import { useQuery } from '@tanstack/react-query'
import { Button, Spin, Tooltip } from 'antd'
import { useEffect, useState } from 'react'
import { Navigate, NavLink, Outlet, useLocation, useNavigate } from 'react-router'
import { authApi } from '@/features/auth'
import { UserMenu } from '@/features/home'
import { BookingDialog, contentApi, readBookingPrefill, SiteNav } from '@/features/landing'
import { CustomerChatWidget } from '@/features/support'
import { tokenStore } from '@/shared/api/http'
import NotificationBell from '../components/NotificationBell'
import '../patient.css'

const navCls = ({ isActive }: { isActive: boolean }) => (isActive ? 'on' : undefined)

/**
 * Khung khu bệnh nhân: chỉ vai trò PATIENT; vai trò khác về trang sau đăng nhập của mình (AC-03).
 * Nút nổi "Đặt lịch khám" (trên nút CSKH) mở form đặt lịch trang chủ trong hộp thoại. Mở trang kèm #dat-lich
 * (BOOKING_PATH) hoặc prefill từ thông báo nhắc tái khám (router state) cũng mở hộp thoại này.
 */
export default function PatientLayout() {
  const navigate = useNavigate()
  const location = useLocation()
  const { pathname } = location
  const { data: me, isLoading } = useQuery({ queryKey: ['me'], queryFn: authApi.me })
  const { data: homepage } = useQuery({ queryKey: ['homepage'], queryFn: contentApi.homepage, staleTime: 60_000 })
  /** Hộp thoại đặt lịch đang mở; `date` chọn sẵn (YYYY-MM-DD) nếu có */
  const [booking, setBooking] = useState<{ date?: string } | null>(null)

  // Dùng #dat-lich / prefill một lần rồi xoá khỏi URL + state: F5 hay quay lại không mở lại
  useEffect(() => {
    const prefill = readBookingPrefill(location.state)
    if (location.hash !== '#dat-lich' && !prefill) return
    setBooking({ date: prefill?.date ?? undefined })
    navigate(pathname, { replace: true, state: null })
  }, [location, navigate, pathname])

  if (isLoading) return <Spin fullscreen />
  if (!me) return <Navigate to="/login" replace />
  if (me.role !== 'PATIENT') return <Navigate to="/" replace />

  const logout = () => {
    tokenStore.clear()
    navigate('/login', { replace: true })
  }
  // Hồ sơ một lượt khám mở từ Lịch sử khám: giữ mục đó sáng trên thanh điều hướng
  const inRecord = pathname.startsWith('/me/records/')
  const chat = pathname === '/me/assistant'

  return (
    <div className="pt-shell">
      {/* Cùng thanh điều hướng với trang chủ (SiteNav): vị trí logo, mục, hotline, tài khoản không đổi khi chuyển trang */}
      <SiteNav
        brandName={homepage?.intro.brandName ?? 'MediSchedule'}
        hotline={homepage?.intro.hotline}
        onHome={() => navigate('/me/assistant')}
        homeLabel="Về Trợ lý y tế"
        right={<><NotificationBell /><UserMenu me={me} onLogout={logout} /></>}
      >
        <NavLink to="/me/assistant" className={navCls}>Trợ lý y tế</NavLink>
        <NavLink to="/me/medications" className={navCls}>Nhắc uống thuốc</NavLink>
        <NavLink to="/me/appointments" className={navCls}>Lịch hẹn của tôi</NavLink>
        <NavLink to="/me/history" className={({ isActive }) => (isActive || inRecord ? 'on' : undefined)}>
          Lịch sử khám
        </NavLink>
        <NavLink to="/me/profile" className={navCls}>Hồ sơ bệnh án</NavLink>
      </SiteNav>
      <main className={chat ? 'pt-main-chat' : 'pt-main'}>
        <Outlet />
      </main>

      <div className="pt-book-fab">
        <Tooltip title="Đặt lịch khám" placement="left">
          <Button
            type="primary"
            shape="circle"
            size="large"
            icon={<CalendarOutlined />}
            onClick={() => setBooking({})}
            aria-label="Đặt lịch khám"
            aria-haspopup="dialog"
          />
        </Tooltip>
      </div>
      <BookingDialog
        open={!!booking}
        onClose={() => setBooking(null)}
        booker={{ fullName: me.fullName, phone: me.phone }}
        prefillDate={booking?.date}
      />
      {/* Chat CSKH nổi góc phải dưới, như trang chủ */}
      <CustomerChatWidget />
    </div>
  )
}
