import type { AppointmentStatus, Relation } from './api'

export const RELATION_LABEL: Record<Relation, string> = {
  SELF: 'Bản thân',
  CHILD: 'Con',
  PARENT: 'Bố mẹ',
  OTHER: 'Khác',
  BOOKED_FOR: 'Đặt hộ',
}

export const STATUS_LABEL: Record<AppointmentStatus, string> = {
  BOOKED: 'Đã đặt',
  CHECKED_IN: 'Đã check-in',
  IN_PROGRESS: 'Đang khám',
  DONE: 'Đã khám',
  CANCELLED: 'Đã hủy',
  NO_SHOW: 'Vắng mặt',
}

export const CHANNEL_LABEL: Record<string, string> = {
  WEB: 'Đặt trên web',
  GUEST: 'Đặt trên web',
  APP: 'Đặt qua ứng dụng',
  AI: 'Đặt từ gợi ý AI',
  STAFF: 'Lễ tân đặt hộ',
  WALK_IN: 'Khám vãng lai',
}

const WEEKDAYS = ['Chủ nhật', 'Thứ Hai', 'Thứ Ba', 'Thứ Tư', 'Thứ Năm', 'Thứ Sáu', 'Thứ Bảy']

/** 'YYYY-MM-DD' (hoặc ISO) → 'DD/MM/YYYY' */
export const dmy = (date: string | null | undefined) => {
  if (!date) return ''
  const [y, m, d] = date.slice(0, 10).split('-')
  return `${d}/${m}/${y}`
}

/** ISO có múi giờ phòng khám → 'HH:mm' theo giờ phòng khám (không đổi theo múi giờ máy người xem) */
export const hhmm = (iso: string | null | undefined) => (iso ? iso.slice(11, 16) : '')

/** 'HH:mm DD/MM/YYYY' */
export const atTime = (iso: string | null | undefined) => (iso ? `${hhmm(iso)} ngày ${dmy(iso)}` : '')

/** Thứ, ngày, tháng của ngày khám cho khối ngày trên thẻ lịch */
export const dayParts = (date: string) => {
  const [y, m, d] = date.split('-').map(Number)
  return { weekday: WEEKDAYS[new Date(y, m - 1, d).getDay()], day: String(d).padStart(2, '0'), month: `Tháng ${m}` }
}

export const money = (n: number) => `${n.toLocaleString('vi-VN')} đ`

/** Đường dẫn form đặt lịch hiện có ở trang chủ (LandingLayout cuộn tới #dat-lich) */
export const BOOKING_PATH = '/#dat-lich'
