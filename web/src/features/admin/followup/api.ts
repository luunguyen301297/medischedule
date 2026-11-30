import { http } from '@/shared/api/http'
import type { Page } from '../staff/api'

// Nhắc tái khám (ADMIN, RECEPTIONIST). Backend: /api/reception/follow-ups. Ngày dạng YYYY-MM-DD.

/** Một bệnh nhân đến hạn tái khám (bệnh án đã ký gần nhất, chưa đặt lịch sau buổi khám đó). */
export interface FollowUpRow {
  /** appointment_id của bệnh án; dùng làm khoá dòng và khi gửi nhắc */
  recordId: number
  patientId: number
  patientCode: string
  patientName: string
  dateOfBirth: string | null
  gender: string | null
  phone: string
  /** Hồ sơ gắn tài khoản: mới gửi được thông báo trong ứng dụng */
  hasAccount: boolean
  accountEmail: string | null
  followUpDate: string
  visitDate: string
  bookingCode: string
  doctorName: string | null
  specialtyName: string | null
  icd10Code: string | null
  diagnosis: string
  advice: string | null
  /** Số lần đã nhắc cho lần hẹn này */
  remindCount: number
  /** ISO có múi giờ phòng khám */
  lastRemindedAt: string | null
}

export interface FollowUpList {
  page: Page<FollowUpRow>
  /** Trên toàn bộ kết quả lọc (mọi trang) */
  withAccount: number
  remindedWithAccount: number
}

export interface FollowUpQuery {
  from: string
  to: string
  q: string
}

export interface RemindResult {
  sent: number
  skipped: number
}

export const followUpApi = {
  list: (p: FollowUpQuery & { page: number; size: number }) =>
    http.get<FollowUpList>('/reception/follow-ups', { params: { ...p, q: p.q || undefined } }).then((r) => r.data),
  /** Chế độ chọn: recordIds; chế độ tất cả: filter. */
  remind: (body: { recordIds: number[]; includeReminded: boolean } | { filter: FollowUpQuery; includeReminded: boolean }) =>
    http.post<RemindResult>('/reception/follow-ups/remind', body).then((r) => r.data),
}
