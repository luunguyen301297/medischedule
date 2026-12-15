import { Spin } from 'antd'
import { lazy, Suspense } from 'react'
import { BrowserRouter, Navigate, Route, Routes } from 'react-router'
import { ActivateDoctorPage, LoginPage } from '@/features/auth'
import { HomePage } from '@/features/home'
import { RequireAuth } from './guards'

// Mỗi khu theo vai trò tải lười: bệnh nhân vào trang giới thiệu không phải tải code quản trị.
const AdminRoutes = lazy(() => import('@/features/admin'))
const DoctorRoutes = lazy(() => import('@/features/doctor'))
const PatientRoutes = lazy(() => import('@/features/patient'))
const QueueDisplayPage = lazy(() => import('@/features/doctor').then((m) => ({ default: m.QueueDisplayPage })))

export default function AppRouter() {
  return (
    <BrowserRouter>
      <Suspense fallback={<Spin fullscreen />}>
        <Routes>
          {/* Trang giới thiệu công khai; người đã đăng nhập vẫn xem được (admin dùng để xem trước) */}
          <Route path="/login" element={<LoginPage />} />
          {/* /register giữ cho link cũ: cùng trang đăng nhập, mở sẵn dialog đăng ký */}
          <Route path="/register" element={<LoginPage />} />
          {/* Kích hoạt tài khoản bác sĩ lần đầu: đặt mật khẩu + 2FA TOTP + cam kết bảo mật (D0-B) */}
          <Route path="/activate-doctor" element={<ActivateDoctorPage />} />
          {/* Màn hình gọi số công khai tại sảnh chờ (D3) */}
          <Route path="/queue-display" element={<QueueDisplayPage />} />
          <Route path="/" element={<RequireAuth><HomePage /></RequireAuth>} />
          <Route path="/admin/*" element={<RequireAuth><AdminRoutes /></RequireAuth>} />
          <Route path="/doctor/*" element={<RequireAuth><DoctorRoutes /></RequireAuth>} />
          {/* Khu bệnh nhân: Lịch hẹn của tôi, Lịch sử khám, Hồ sơ khám */}
          <Route path="/me/*" element={<RequireAuth><PatientRoutes /></RequireAuth>} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </Suspense>
    </BrowserRouter>
  )
}
