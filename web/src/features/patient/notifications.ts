import { http } from '@/shared/api/http'

// Chuông thông báo khu bệnh nhân. Backend: /api/patient/notifications (chỉ thông báo của tài khoản đang đăng nhập).

export type NotificationType =
  | 'FOLLOW_UP'
  | 'APPOINTMENT_RESCHEDULED'
  | 'APPOINTMENT_REASSIGNED'
  | 'APPOINTMENT_CANCELLED'
  | 'DOCTOR_REQUEST_SCHEDULED'
  | 'DOCTOR_REQUEST_REJECTED'
  | 'MEDICATION_REMINDER'

/** payload của thông báo nhắc tái khám; followUpDate dạng YYYY-MM-DD */
export interface FollowUpPayload {
  patientId: number
  patientName: string
  followUpDate: string
}

export interface NotificationItem {
  id: number
  /** null = bản ghi cũ không phân loại */
  type: NotificationType | null
  content: string
  /** ISO có múi giờ */
  createdAt: string
  read: boolean
  payload: FollowUpPayload | Record<string, unknown> | null
}

interface Paged<T> {
  content: T[]
  page: { size: number; number: number; totalElements: number; totalPages: number }
}

export const NOTIFICATION_KEYS = {
  unread: ['notifications', 'unread'] as const,
  list: ['notifications', 'list'] as const,
}

export const notificationApi = {
  list: (page = 0, size = 20) =>
    http.get<Paged<NotificationItem>>('/patient/notifications', { params: { page, size } }).then((r) => r.data),
  unreadCount: () =>
    http.get<{ count: number }>('/patient/notifications/unread-count').then((r) => r.data.count),
  markRead: (ids: number[]) => http.post<void>('/patient/notifications/read', { ids }).then(() => undefined),
  medicationAction: (notificationId: number, action: 'TAKEN' | 'SNOOZE', snoozeMinutes?: 15 | 60) =>
    http
      .post<{ notificationId: number; occurrenceState: string; snoozedUntil: string | null }>(
        `/patient/notifications/${notificationId}/medication-action`,
        { action, ...(snoozeMinutes ? { snoozeMinutes } : {}) },
      )
      .then((r) => r.data),
}
