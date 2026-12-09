import { useQuery } from '@tanstack/react-query'
import { Button, Descriptions, Space, Spin } from 'antd'
import { Navigate, useNavigate } from 'react-router'
import { authApi, ROLE_LABEL } from '@/features/auth'
import { LandingLayout } from '@/features/landing'
import { tokenStore } from '@/shared/api/http'
import UserMenu from './UserMenu'

/** Trang sau đăng nhập. Bệnh nhân xem trang chủ; nhân viên được chuyển vào khu của vai trò. */
export default function HomePage() {
  const navigate = useNavigate()
  const { data: me, isLoading } = useQuery({ queryKey: ['me'], queryFn: authApi.me })

  if (me?.role === 'ADMIN') return <Navigate to="/admin" replace />
  if (me?.role === 'DOCTOR') return <Navigate to="/doctor" replace />
  if (me?.role === 'RECEPTIONIST') return <Navigate to="/admin/bookings" replace />
  if (me?.role === 'PHARMACIST') return <Navigate to="/admin/pharmacy" replace />
  // CSKH chỉ làm ở trang Chat CSKH
  if (me?.role === 'SUPPORT') return <Navigate to="/admin/support" replace />

  const logout = () => {
    tokenStore.clear()
    navigate('/login', { replace: true })
  }

  if (me?.role === 'PATIENT') {
    return (
      <LandingLayout
        account={{
          menu: <UserMenu me={me} onLogout={logout} />,
          booker: { fullName: me.fullName, phone: me.phone },
        }}
      />
    )
  }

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
