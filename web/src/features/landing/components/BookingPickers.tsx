/** Dải chọn ngày và ô chọn buổi dùng chung cho form đặt lịch và đặt bác sĩ. */
import dayjs from 'dayjs'
import type { BookingShift } from '../api'
import './booking-pickers.css'

const WEEKDAY = ['CN', 'T2', 'T3', 'T4', 'T5', 'T6', 'T7']
export const hhmm = (t: string) => t.slice(0, 5)

const STRIP_DAYS = 7

/** Ngày (YYYY-MM-DD) có nằm trong dải ngày của DateStrip (hôm nay → +6) không. */
export const dateSelectable = (date: string) => {
  const d = dayjs(date)
  const today = dayjs().startOf('day')
  return d.isValid() && !d.isBefore(today) && d.diff(today, 'day') < STRIP_DAYS
}

/** Dải 7 ngày tới để chọn nhanh. `current`: ngày của lịch đang đổi (hộp đổi lịch) — viền đứt, vẫn chọn được. */
export function DateStrip({ id, value, onChange, current }: {
  id?: string; value?: string; onChange?: (v: string) => void; current?: string
}) {
  const days = Array.from({ length: STRIP_DAYS }, (_, i) => dayjs().add(i, 'day'))
  return (
    <div className="date-strip" role="radiogroup" aria-label="Ngày khám">
      {days.map((d, i) => {
        const v = d.format('YYYY-MM-DD')
        return (
          <button
            key={v}
            id={i === 0 ? id : undefined}
            type="button"
            role="radio"
            aria-checked={value === v}
            aria-label={v === current ? `${d.format('DD/MM')} (ngày của lịch hiện tại)` : undefined}
            className={`date-chip ${value === v ? 'is-active' : ''} ${v === current ? 'is-current' : ''}`}
            onClick={() => onChange?.(v)}
          >
            <span className="date-dow">{i === 0 ? 'Hôm nay' : i === 1 ? 'Mai' : WEEKDAY[d.day()]}</span>
            <span className="date-num">{d.format('DD')}</span>
            <span className="date-mon">Th{d.format('M')}</span>
          </button>
        )
      })}
    </div>
  )
}

/**
 * Ô buổi khám theo ca làm việc đang bật; ca đã kết thúc của hôm nay bị khóa. `blockedIds`: buổi khóa thêm (vd. buổi của
 * lịch đang đổi, cùng ngày) kèm dòng `blockedNote` thay giờ.
 */
export function SessionTiles({ id, shifts, date, value, onChange, blockedIds, blockedNote }: {
  id?: string; shifts: BookingShift[]; date?: string; value?: number; onChange?: (v: number) => void
  blockedIds?: number[]; blockedNote?: string
}) {
  const isToday = date === dayjs().format('YYYY-MM-DD')
  const now = dayjs().format('HH:mm')
  return (
    <div className="session-tiles" role="radiogroup" aria-label="Buổi khám">
      {shifts.map((s, i) => {
        const blocked = blockedIds?.includes(s.id) ?? false
        return (
        <button
          key={s.id}
          id={i === 0 ? id : undefined}
          type="button"
          role="radio"
          aria-checked={value === s.id}
          disabled={blocked || (isToday && hhmm(s.endTime) <= now)}
          className={`session-tile ${value === s.id ? 'is-active' : ''}`}
          onClick={() => onChange?.(s.id)}
        >
          <b>{s.name}</b>
          {blocked && blockedNote
            ? <span className="session-note">{blockedNote}</span>
            : <span>{hhmm(s.startTime)} – {hhmm(s.endTime)}</span>}
        </button>
        )
      })}
    </div>
  )
}

