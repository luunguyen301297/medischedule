import dayjs from 'dayjs'
import type { ReactNode } from 'react'

/** Giờ ở danh sách hội thoại: trong ngày chỉ HH:mm, hôm qua ghi "Hôm qua", ngày khác DD/MM. */
export const fmtTime = (iso: string | null | undefined) => {
  if (!iso) return ''
  const t = dayjs(iso)
  if (t.isSame(dayjs(), 'day')) return t.format('HH:mm')
  if (t.isSame(dayjs().subtract(1, 'day'), 'day')) return 'Hôm qua'
  return t.format('DD/MM')
}

/** Nhãn vạch ngày trong khung chat. */
const dayLabel = (iso: string) => {
  const t = dayjs(iso)
  if (t.isSame(dayjs(), 'day')) return 'Hôm nay'
  if (t.isSame(dayjs().subtract(1, 'day'), 'day')) return 'Hôm qua'
  return t.format('DD/MM/YYYY')
}

/**
 * Tính cách hiển thị từng tin theo nhóm như ứng dụng nhắn tin: tin đầu nhóm (đổi người gửi) có đuôi bong bóng và tên
 * người gửi; đổi ngày thì chèn vạch ngày. `who` là khoá người gửi (vd 'CUSTOMER', 'STAFF:12').
 */
export function layoutMessages<T extends { createdAt?: string | null }>(list: T[], who: (m: T) => string) {
  return list.map((m, i) => {
    const prev = list[i - 1]
    const newDay = !!m.createdAt && (!prev?.createdAt || !dayjs(prev.createdAt).isSame(m.createdAt, 'day'))
    return {
      m,
      first: !prev || newDay || who(prev) !== who(m),
      day: newDay && m.createdAt ? dayLabel(m.createdAt) : null,
    }
  })
}

/** Vạch ngày / dòng thông báo hệ thống ở giữa khung chat. */
export function ChatNotice({ children }: { children: ReactNode }) {
  return <div className="sc-notice"><span>{children}</span></div>
}

/**
 * Một tin trong khung chat, kiểu bong bóng của ứng dụng nhắn tin: giờ gửi nằm góc dưới bong bóng, tin đầu nhóm có đuôi.
 * Nội dung render dạng text (React tự escape, CSS pre-wrap giữ xuống dòng) — không dùng dangerouslySetInnerHTML (R7).
 */
export default function MessageBubble({
  mine,
  first = true,
  author,
  body,
  time,
  status,
  error,
}: {
  /** Tin của phía đang xem: canh phải, nền chatMine */
  mine: boolean
  /** Tin đầu nhóm: có đuôi bong bóng, hiện tên người gửi */
  first?: boolean
  author?: string | null
  body: string
  /** ISO thời điểm gửi; trống khi tin đang gửi */
  time?: string | null
  /** Dòng trạng thái dưới bong bóng (đang gửi / gửi lỗi) */
  status?: ReactNode
  error?: boolean
}) {
  const cls = ['sc-msg', mine && 'is-mine', first && 'is-first', error && 'is-error'].filter(Boolean).join(' ')
  return (
    <div className={cls}>
      <div className="sc-bubble">
        {first && author && <span className="sc-author">{author}</span>}
        <span className="sc-text">{body}</span>
        {time && <time className="sc-stamp" dateTime={time}>{dayjs(time).format('HH:mm')}</time>}
      </div>
      {status && <span className={error ? 'sc-meta is-error' : 'sc-meta'}>{status}</span>}
    </div>
  )
}
