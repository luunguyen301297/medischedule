// Cổng công khai của feature auth: feature khác chỉ import từ đây.
export { authApi, trustedDeviceStore } from './api'
export type { RegisterRequest, Role, TokenResponse, UserResponse } from './api'
export { ROLE_LABEL } from './roles'
export { default as LoginPage } from './pages/LoginPage'
export { default as ActivateDoctorPage } from './pages/ActivateDoctorPage'
