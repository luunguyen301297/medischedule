import { useQuery } from '@tanstack/react-query'
import { Button, Descriptions, Space, Spin } from 'antd'
import { Navigate, useLocation, useNavigate } from 'react-router'
import { authApi, ROLE_LABEL } from '@/features/auth'
import { tokenStore } from '@/shared/api/http'

/** Trang sau đăng nhập. Bệnh nhân vào Trợ lý y tế; nhân viên được chuyển vào khu của vai trò. */
export default function HomePage() {
  const navigate = useNavigate()
  const location = useLocation()
  const { data: me, isLoading } = useQuery({ queryKey: ['me'], queryFn: authApi.me })

  if (me?.role === 'ADMIN') return <Navigate to="/admin" replace />
  if (me?.role === 'DOCTOR') return <Navigate to="/doctor" replace />
  if (me?.role === 'RECEPTIONIST') return <Navigate to="/admin/bookings" replace />
  if (me?.role === 'PHARMACIST') return <Navigate to="/admin/pharmacy" replace />
  // CSKH chỉ làm ở trang Chat CSKH
  if (me?.role === 'SUPPORT') return <Navigate to="/admin/support" replace />
  if (me?.role === 'LAB_TECH') return <Navigate to="/admin/lab" replace />

  const logout = () => {
    tokenStore.clear()
    navigate('/login', { replace: true })
  }

  // Giữ #dat-lich và state (prefill nhắc tái khám): khu bệnh nhân mở hộp thoại đặt lịch
  if (me?.role === 'PATIENT') return <Navigate to={'/me/assistant' + location.hash} state={location.state} replace />

  return (
    <div style={{ minHeight: '100vh' }}>
      <header
        style={{
          height: 64, padding: '0 32px', display: 'flex', alignItems: 'center', justifyContent: 'space-between',
          borderBottom: '1px solid var(--ms-border)', fontWeight: 700, fontSize: 18,
        }}
      >
        MediSchedule
        <Space>
          <Button onClick={logout}>Đăng xuất</Button>
        </Space>
      </header>
      <main style={{ padding: 32 }}>
        {isLoading || !me ? (
          <Spin />
        ) : (
          <Descriptions title="Tài khoản" column={1} bordered size="small" style={{ maxWidth: 560 }}>
            <Descriptions.Item label="Họ tên">{me.fullName}</Descriptions.Item>
            <Descriptions.Item label="Email">{me.email}</Descriptions.Item>
            {me.username && <Descriptions.Item label="Tên đăng nhập">{me.username}</Descriptions.Item>}
            <Descriptions.Item label="Vai trò">{ROLE_LABEL[me.role]}</Descriptions.Item>
          </Descriptions>
        )}
      </main>
    </div>
  )
}
