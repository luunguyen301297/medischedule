import { useQuery } from '@tanstack/react-query'
import { Button, Empty, Spin } from 'antd'
import { useState } from 'react'
import { customerName, staffSupportApi, STATUS_LABEL, supportKeys, type ConversationFilter } from '../api'
import { fmtTime } from '../MessageBubble'
import Avatar from './Avatar'

const FILTERS: { value: ConversationFilter; label: string }[] = [
  { value: 'ACTIVE', label: 'Chưa đóng' },
  { value: 'NEW', label: 'Mới' },
  { value: 'OPEN', label: 'Đang xử lý' },
  { value: 'CLOSED', label: 'Đã đóng' },
  { value: 'MINE', label: 'Của tôi' },
]

/** Danh sách hội thoại: tin mới nhất lên đầu, lọc theo trạng thái / "Của tôi" (AC-15). */
export default function ConversationList({
  selectedId,
  onSelect,
}: {
  selectedId?: number
  onSelect: (id: number) => void
}) {
  const [filter, setFilter] = useState<ConversationFilter>('ACTIVE')
  const [page, setPage] = useState(0)
  const { data, isLoading } = useQuery({
    queryKey: supportKeys.list(filter, page),
    queryFn: () => staffSupportApi.list(filter, page),
    placeholderData: (prev) => prev,
  })
  const rows = data?.content ?? []

  return (
    <div className="sc-list">
      <div className="sc-chips" role="group" aria-label="Lọc hội thoại">
        {FILTERS.map((f) => (
          <button
            key={f.value}
            type="button"
            className={f.value === filter ? 'sc-chip is-on' : 'sc-chip'}
            aria-pressed={f.value === filter}
            onClick={() => {
              setFilter(f.value)
              setPage(0)
            }}
          >
            {f.label}
          </button>
        ))}
      </div>
      <div className="sc-list-items">
        {isLoading ? (
          <Spin className="sc-empty" />
        ) : rows.length === 0 ? (
          <Empty className="sc-empty" image={Empty.PRESENTED_IMAGE_SIMPLE} description="Chưa có hội thoại" />
        ) : rows.map((c) => (
          <button
            key={c.id}
            type="button"
            className={c.id === selectedId ? 'sc-row is-active' : 'sc-row'}
            onClick={() => onSelect(c.id)}
            aria-current={c.id === selectedId}
          >
            <Avatar name={customerName(c)} visitor={c.customerKind !== 'PATIENT'} />
            <span className="sc-row-main">
              <span className="sc-row-top">
                <span className="sc-row-name">{customerName(c)}</span>
                <span className={c.staffUnread > 0 ? 'sc-row-time is-unread' : 'sc-row-time'}>{fmtTime(c.lastMessageAt)}</span>
              </span>
              <span className="sc-row-top">
                <span className="sc-row-preview">{c.lastMessagePreview ?? '—'}</span>
                {c.staffUnread > 0 && (
                  <span className="sc-unread" aria-label={`${c.staffUnread} tin chưa đọc`}>{c.staffUnread > 99 ? '99+' : c.staffUnread}</span>
                )}
              </span>
              <span className="sc-row-sub">
                <span className={`sc-status is-${c.status.toLowerCase()}`}>{STATUS_LABEL[c.status]}</span>
                <span className="sc-row-assignee">
                  {c.assignee ? `Phụ trách: ${c.assignee.fullName ?? `#${c.assignee.id}`}` : 'Chưa có người phụ trách'}
                </span>
              </span>
            </span>
          </button>
        ))}
      </div>
      {data && data.totalPages > 1 && (
        <div className="sc-list-pager">
          <Button size="small" disabled={page === 0} onClick={() => setPage((p) => p - 1)}>Trước</Button>
          <span>{page + 1} / {data.totalPages}</span>
          <Button size="small" disabled={page + 1 >= data.totalPages} onClick={() => setPage((p) => p + 1)}>Sau</Button>
        </div>
      )}
    </div>
  )
}
