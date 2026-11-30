import dayjs from 'dayjs'
import type { ReactNode } from 'react'

/** Giờ gửi: trong ngày chỉ HH:mm, ngày khác kèm ngày/tháng. */
export const fmtTime = (iso: string | null | undefined) => {
  if (!iso) return ''
  const t = dayjs(iso)
  return t.isSame(dayjs(), 'day') ? t.format('HH:mm') : t.format('DD/MM HH:mm')
}

/**
 * Một tin trong khung chat. Nội dung render dạng text (React tự escape, CSS pre-wrap giữ xuống dòng) — không dùng
 * dangerouslySetInnerHTML (R7).
 */
export default function MessageBubble({
  mine,
  author,
  body,
  meta,
  error,
}: {
  /** Tin của phía đang xem: canh phải, nền màu chủ đạo */
  mine: boolean
  author?: string | null
  body: string
  meta?: ReactNode
  error?: boolean
}) {
  return (
    <div className={mine ? 'sc-msg is-mine' : 'sc-msg'}>
      {author && <span className="sc-author">{author}</span>}
      <div className="sc-bubble">{body}</div>
      {meta && <span className={error ? 'sc-meta is-error' : 'sc-meta'}>{meta}</span>}
    </div>
  )
}
