import type { ReactElement } from 'react'
import { Navigate, useLocation } from 'react-router'
import { tokenStore } from '@/shared/api/http'

/**
 * Chưa đăng nhập thì về trang đăng nhập, kèm đường dẫn đang mở (state.from) để đăng nhập xong quay lại (AC-02).
 * Kiểm vai trò làm trong layout từng khu (vd. AdminLayout, PatientLayout).
 */
export function RequireAuth({ children }: { children: ReactElement }) {
  const location = useLocation()
  if (tokenStore.get()) return children
  return <Navigate to="/login" replace state={{ from: location.pathname + location.search }} />
}
