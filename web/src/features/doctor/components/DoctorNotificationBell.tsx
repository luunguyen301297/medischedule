import { BellOutlined } from '@ant-design/icons'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Badge, Button, Empty, Popover, Spin, Tooltip } from 'antd'
import dayjs from 'dayjs'
import { useEffect, useState } from 'react'
import { http } from '@/shared/api/http'

interface DoctorNotificationItem {
  id: number
  type: string | null
  content: string
  createdAt: string
  read: boolean
}

interface NotificationPage {
  content: DoctorNotificationItem[]
}

const doctorNotificationApi = {
  list: (page = 0, size = 20) =>
    http.get<NotificationPage>('/notifications', { params: { page, size } }).then((r) => r.data),
  unreadCount: () =>
    http.get<{ count: number }>('/notifications/unread-count').then((r) => r.data.count),
  markRead: (ids: number[]) =>
    http.post<void>('/notifications/read', { ids }).then(() => undefined),
}

const KEYS = {
  unread: ['doctor-notifications', 'unread'] as const,
  list: ['doctor-notifications', 'list'] as const,
}

/** Chuông thông báo in-app gắn trên sidebar khu Bác sĩ (/doctor/*): gọi /api/notifications, tự làm mới mỗi 15 giây. */
export default function DoctorNotificationBell({ collapsed }: { collapsed: boolean }) {
  const qc = useQueryClient()
  const [open, setOpen] = useState(false)

  const unread = useQuery({
    queryKey: KEYS.unread,
    queryFn: doctorNotificationApi.unreadCount,
    refetchInterval: 15_000,
    refetchIntervalInBackground: false,
    refetchOnWindowFocus: true,
  })

  const list = useQuery({
    queryKey: KEYS.list,
    queryFn: () => doctorNotificationApi.list(0, 20),
    enabled: open,
    staleTime: 0,
  })

  useEffect(() => {
    if (!open || !list.data) return
    const ids = list.data.content.filter((n) => !n.read).map((n) => n.id)
    if (ids.length === 0) return
    doctorNotificationApi.markRead(ids)
      .then(() => qc.invalidateQueries({ queryKey: KEYS.unread }))
      .catch(() => undefined)
  }, [open, list.data, qc])

  const count = unread.data ?? 0
  const items = list.data?.content ?? []

  const content = (
    <div style={{ width: 340, maxWidth: '85vw' }}>
      <div style={{ fontWeight: 700, paddingBottom: 8, borderBottom: '1px solid var(--ms-border)', marginBottom: 8 }}>
        Thông báo hàng đợi
      </div>
      {list.isLoading ? (
        <div style={{ padding: 20, textAlign: 'center' }}><Spin /></div>
      ) : list.isError ? (
        <div style={{ padding: 16, textAlign: 'center', color: 'var(--ms-ink-soft)' }}>Không tải được thông báo</div>
      ) : items.length === 0 ? (
        <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Chưa có thông báo" />
      ) : (
        <ul style={{ listStyle: 'none', margin: 0, padding: 0, maxHeight: 360, overflowY: 'auto', display: 'grid', gap: 8 }}>
          {items.map((n) => (
            <li
              key={n.id}
              style={{
                padding: '8px 10px',
                borderRadius: 8,
                border: '1px solid var(--ms-border)',
                background: n.read ? 'var(--ms-surface)' : 'var(--ms-primary-tint)',
              }}
            >
              <div style={{ fontSize: 13.5, color: 'var(--ms-ink)', lineHeight: 1.45 }}>{n.content}</div>
              <time
                dateTime={n.createdAt}
                style={{ display: 'block', marginTop: 4, fontSize: 12, color: 'var(--ms-ink-soft)' }}
              >
                {dayjs(n.createdAt).format('HH:mm DD/MM/YYYY')}
              </time>
            </li>
          ))}
        </ul>
      )}
    </div>
  )

  return (
    <Popover
      trigger="click"
      placement="rightBottom"
      open={open}
      onOpenChange={setOpen}
      content={content}
      arrow={false}
      destroyTooltipOnHide
    >
      <Tooltip title={count > 0 ? `Thông báo hàng đợi (${count} chưa đọc)` : 'Thông báo hàng đợi'} placement="right">
        <Button
          size="small"
          ghost
          className="doc-logout"
          block={!collapsed}
          aria-label={count > 0 ? `Thông báo, ${count} chưa đọc` : 'Thông báo'}
          icon={
            <Badge count={count} overflowCount={9} size="small">
              <BellOutlined style={{ color: 'inherit' }} />
            </Badge>
          }
        >
          {!collapsed && (count > 0 ? `Thông báo (${count})` : 'Thông báo')}
        </Button>
      </Tooltip>
    </Popover>
  )
}
