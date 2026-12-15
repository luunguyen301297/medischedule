import { http } from '@/shared/api/http'

export type Role = 'ADMIN' | 'DOCTOR' | 'RECEPTIONIST' | 'PHARMACIST' | 'PATIENT' | 'SUPPORT' | 'LAB_TECH'

export interface UserResponse {
  id: number
  email: string
  username: string | null
  fullName: string
  phone: string | null
  role: Role
  enabled: boolean
  lastLoginAt: string | null
  createdAt: string
  totpEnabled?: boolean
  activationRequired?: boolean
  confidentialityAcceptedAt?: string | null
  doctorCode?: string | null
  activationCode?: string | null
  activationExpiresAt?: string | null
}

export interface TokenResponse {
  accessToken: string | null
  tokenType: string
  expiresIn: number
  user: UserResponse
  mfaRequired?: boolean
  mfaToken?: string | null
  trustedDeviceToken?: string | null
}

export interface RegisterRequest {
  fullName: string
  email: string
  phone: string
  password: string
}

export interface VerifyMfaRequest {
  mfaToken: string
  totpCode: string
  rememberDevice: boolean
  deviceLabel?: string
}

export interface StartDoctorActivationResponse {
  activationSessionToken: string
  fullName: string
  email: string
  username: string | null
  doctorCode: string | null
  totpSecret: string
  otpauthUri: string
}

export interface CompleteDoctorActivationRequest {
  activationSessionToken: string
  newPassword: string
  totpCode: string
  acceptedConfidentiality: boolean
  rememberDevice: boolean
  deviceLabel?: string
}

const TRUSTED_DEVICES_KEY = 'ms_trusted_devices'

/** Lưu & đọc token thiết bị cố định 30 ngày theo tài khoản (key = login viết thường và userId). */
export const trustedDeviceStore = {
  get(loginKey: string): string | undefined {
    try {
      const raw = localStorage.getItem(TRUSTED_DEVICES_KEY)
      if (!raw) return undefined
      const map = JSON.parse(raw) as Record<string, string>
      return map[loginKey.trim().toLowerCase()]
    } catch {
      return undefined
    }
  },
  save(user: UserResponse, rawLogin: string | undefined, token: string) {
    try {
      const raw = localStorage.getItem(TRUSTED_DEVICES_KEY)
      const map = raw ? (JSON.parse(raw) as Record<string, string>) : {}
      const keys = [
        String(user.id),
        user.email,
        user.username ?? '',
        user.doctorCode ?? '',
        rawLogin ?? '',
      ]
        .map((k) => k.trim().toLowerCase())
        .filter(Boolean)
      for (const k of keys) map[k] = token
      localStorage.setItem(TRUSTED_DEVICES_KEY, JSON.stringify(map))
    } catch {
      // ignore storage quota errors
    }
  },
  clearForUser(user?: UserResponse | null) {
    try {
      if (!user) {
        localStorage.removeItem(TRUSTED_DEVICES_KEY)
        return
      }
      const raw = localStorage.getItem(TRUSTED_DEVICES_KEY)
      if (!raw) return
      const map = JSON.parse(raw) as Record<string, string>
      for (const k of [String(user.id), user.email, user.username ?? '', user.doctorCode ?? '']) {
        const norm = k.trim().toLowerCase()
        if (norm) delete map[norm]
      }
      localStorage.setItem(TRUSTED_DEVICES_KEY, JSON.stringify(map))
    } catch {
      // ignore
    }
  },
}

export const authApi = {
  /** login: email, SĐT, tên đăng nhập hoặc Mã bác sĩ (BSxxxx / số chứng chỉ) */
  login: (login: string, password: string, trustedDeviceToken?: string) =>
    http
      .post<TokenResponse>('/auth/login', { login, password, trustedDeviceToken: trustedDeviceToken || undefined })
      .then((r) => r.data),
  verifyTwoFactor: (body: VerifyMfaRequest) =>
    http.post<TokenResponse>('/auth/login/2fa', body).then((r) => r.data),
  startDoctorActivation: (login: string, activationCode: string) =>
    http
      .post<StartDoctorActivationResponse>('/auth/doctor/activation/start', { login, activationCode })
      .then((r) => r.data),
  completeDoctorActivation: (body: CompleteDoctorActivationRequest) =>
    http.post<TokenResponse>('/auth/doctor/activation/complete', body).then((r) => r.data),
  requestDoctorRecovery: (login: string, reason: string) =>
    http.post<{ message: string }>('/auth/doctor/recovery-requests', { login, reason }).then((r) => r.data),
  register: (body: RegisterRequest) => http.post<TokenResponse>('/auth/register', body).then((r) => r.data),
  me: () => http.get<UserResponse>('/auth/me').then((r) => r.data),
}
