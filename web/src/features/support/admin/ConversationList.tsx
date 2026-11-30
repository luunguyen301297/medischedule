import { useQuery } from '@tanstack/react-query'
import { Badge, Button, Empty, Segmented, Spin } from 'antd'
import { useState } from 'react'
import { customerName, staffSupportApi, STATUS_LABEL, supportKeys, type ConversationFilter } from '../api'
import { fmtTime } from '../MessageBubble'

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
      <div className="sc-list-filter">
        <Segmented
          size="small"
          block
          options={FILTERS}
          value={filter}
          onChange={(v) => {
            setFilter(v as ConversationFilter)
            setPage(0)
          }}
        />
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
            <span className="sc-row-top">
              <span className="sc-row-name">{customerName(c)}</span>
              <span className="sc-row-time">{fmtTime(c.lastMessageAt)}</span>
            </span>
            <span className="sc-row-top">
              <span className="sc-row-preview">{c.lastMessagePreview ?? '—'}</span>
              <Badge count={c.staffUnread} size="small" />
            </span>
            <span className="sc-row-sub">
              <span>{STATUS_LABEL[c.status]}</span>
              <span className="sc-row-assignee">
                {c.assignee ? `Phụ trách: ${c.assignee.fullName ?? `#${c.assignee.id}`}` : 'Chưa có người phụ trách'}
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
