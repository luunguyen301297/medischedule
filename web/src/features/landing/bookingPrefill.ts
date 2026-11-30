/** Ngày hôm nay theo giờ phòng khám (Asia/Ho_Chi_Minh), dạng YYYY-MM-DD — không phụ thuộc múi giờ máy người dùng. */
export function clinicToday(now: Date = new Date()): string {
  // en-CA cho định dạng YYYY-MM-DD
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Ho_Chi_Minh', year: 'numeric', month: '2-digit', day: '2-digit' })
    .format(now)
}

/**
 * Dữ liệu chọn sẵn khi mở form đặt lịch ở trang chủ, truyền qua router state (không đưa lên URL):
 * `navigate('/', { state: { bookingPrefill } })`. Trang chủ dùng một lần rồi xoá state (F5 không điền lại).
 */
export interface BookingPrefill {
  /** YYYY-MM-DD; null = để bệnh nhân tự chọn ngày */
  date: string | null
}

export const BOOKING_PREFILL_KEY = 'bookingPrefill'

/** Đọc prefill từ location.state (an toàn với state lạ). */
export function readBookingPrefill(state: unknown): BookingPrefill | null {
  if (!state || typeof state !== 'object') return null
  const p = (state as Record<string, unknown>)[BOOKING_PREFILL_KEY]
  if (!p || typeof p !== 'object') return null
  const date = (p as Record<string, unknown>).date
  return { date: typeof date === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(date) ? date : null }
}
