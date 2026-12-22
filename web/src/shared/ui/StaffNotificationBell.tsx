import { BellOutlined, CheckOutlined } from '@ant-design/icons'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { App, Badge, Button, Empty, Popover, Segmented, Spin, Tag, Tooltip } from 'antd'
import dayjs from 'dayjs'
import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router'
import { http } from '@/shared/api/http'

interface StaffNotificationItem {
  id: number
  type: string | null
  content: string
  createdAt: string
  read: boolean
  payload?: { route?: string; [key: string]: unknown } | null
}

interface NotificationPage {
  content: StaffNotificationItem[]
}

const staffNotificationApi = {
  list: (unreadOnly = false, page = 0, size = 20) =>
    http.get<NotificationPage>('/notifications', { params: { page, size, unreadOnly } }).then((r) => r.data),
  unreadCount: () =>
    http.get<{ count: number }>('/notifications/unread-count').then((r) => r.data.count),
  markRead: (ids: number[]) =>
    http.post<void>('/notifications/read', { ids }).then(() => undefined),
  markAllRead: () =>
    http.post<void>('/notifications/read-all').then(() => undefined),
}

const TYPE_META: Record<string, { label: string; color: string }> = {
  APPOINTMENT_CREATED: { label: 'Lịch mới', color: 'cyan' },
  DOCTOR_REQUEST_CREATED: { label: 'Đặt bác sĩ', color: 'blue' },
  APPOINTMENT_CANCELLED: { label: 'Hủy lịch', color: 'red' },
  DOCTOR_VISIT_COMPLETED: { label: 'Chờ check-out', color: 'green' },
  PATIENT_CHECKED_IN: { label: 'Check-in', color: 'cyan' },
  QUEUE_REORDERED: { label: 'Đổi STT', color: 'gold' },
  APPOINTMENT_REASSIGNED: { label: 'Điều phối', color: 'blue' },
  LAB_RESULT_READY: { label: 'Kết quả XN', color: 'green' },
}

const KEYS = {
  unread: ['staff-notifications', 'unread'] as const,
  list: (unreadOnly: boolean) => ['staff-notifications', 'list', unreadOnly] as const,
}

export interface StaffNotificationBellProps {
  collapsed?: boolean
  variant?: 'topbar' | 'sidebar'
  title?: string
  buttonClassName?: string
  ghost?: boolean
}

/**
 * Chuông thông báo in-app dùng chung cho Lễ tân và Bác sĩ: polling 10 giây khi tab đang mở,
 * lọc Tất cả / Chưa đọc, đánh dấu tất cả đã đọc và bấm để điều hướng tới màn hình xử lý.
 */
export default function StaffNotificationBell({
  collapsed = false,
  variant = 'topbar',
  title = 'Thông báo',
  buttonClassName,
  ghost = false,
}: StaffNotificationBellProps) {
  const qc = useQueryClient()
  const navigate = useNavigate()
  const { notification } = App.useApp()
  const [open, setOpen] = useState(false)
  const [filter, setFilter] = useState<'all' | 'unread'>('all')
  const prevUnreadRef = useRef<number | null>(null)

  const unread = useQuery({
    queryKey: KEYS.unread,
    queryFn: staffNotificationApi.unreadCount,
    refetchInterval: 10_000,
    refetchIntervalInBackground: false,
    refetchOnWindowFocus: true,
  })

  const unreadOnly = filter === 'unread'
  const list = useQuery({
    queryKey: KEYS.list(unreadOnly),
    queryFn: () => staffNotificationApi.list(unreadOnly, 0, 20),
    enabled: open,
    staleTime: 0,
  })

  const count = unread.data ?? 0

  useEffect(() => {
    if (unread.data === undefined) return
    if (prevUnreadRef.current !== null && unread.data > prevUnreadRef.current && !open) {
      const diff = unread.data - prevUnreadRef.current
      notification.info({
        message: 'Có thông báo mới',
        description: `Bạn có ${diff} thông báo mới chưa đọc.`,
        placement: 'topRight',
        duration: 4,
      })
      if (open) {
        void qc.invalidateQueries({ queryKey: ['staff-notifications', 'list'] })
      }
    }
    prevUnreadRef.current = unread.data
  }, [unread.data, open, notification, qc])

  const markAllMutation = useMutation({
    mutationFn: staffNotificationApi.markAllRead,
    onSuccess: async () => {
      prevUnreadRef.current = 0
      await qc.invalidateQueries({ queryKey: ['staff-notifications'] })
    },
  })

  const handleItemClick = async (item: StaffNotificationItem) => {
    if (!item.read) {
      try {
        await staffNotificationApi.markRead([item.id])
        await qc.invalidateQueries({ queryKey: ['staff-notifications'] })
      } catch {
        // Không chặn điều hướng nếu đánh dấu đọc thất bại
      }
    }
    setOpen(false)
    const route = typeof item.payload?.route === 'string' ? item.payload.route : null
    if (route) {
      navigate(route)
    }
  }

  const items = list.data?.content ?? []

  const content = (
    <div style={{ width: 360, maxWidth: '88vw' }}>
      <div
        style={{
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'space-between',
          gap: 8,
          paddingBottom: 8,
          borderBottom: '1px solid var(--ms-border)',
          marginBottom: 8,
        }}
      >
        <span style={{ fontWeight: 700, color: 'var(--ms-ink)' }}>{title}</span>
        <Button
          type="link"
          size="small"
          icon={<CheckOutlined />}
          disabled={count === 0 || markAllMutation.isPending}
          loading={markAllMutation.isPending}
          onClick={() => markAllMutation.mutate()}
          style={{ paddingInline: 4 }}
        >
          Đọc tất cả
        </Button>
      </div>

      <div style={{ marginBottom: 8 }}>
        <Segmented
          size="small"
          block
          value={filter}
          onChange={(val) => setFilter(val as 'all' | 'unread')}
          options={[
            { label: 'Tất cả', value: 'all' },
            { label: count > 0 ? `Chưa đọc (${count})` : 'Chưa đọc', value: 'unread' },
          ]}
        />
      </div>

      {list.isLoading ? (
        <div style={{ padding: 20, textAlign: 'center' }}><Spin /></div>
      ) : list.isError ? (
        <div style={{ padding: 16, textAlign: 'center', color: 'var(--ms-ink-soft)' }}>Không tải được thông báo</div>
      ) : items.length === 0 ? (
        <Empty
          image={Empty.PRESENTED_IMAGE_SIMPLE}
          description={unreadOnly ? 'Không có thông báo chưa đọc' : 'Chưa có thông báo'}
        />
      ) : (
        <ul style={{ listStyle: 'none', margin: 0, padding: 0, maxHeight: 360, overflowY: 'auto', display: 'grid', gap: 8 }}>
          {items.map((n) => {
            const meta = n.type ? TYPE_META[n.type] : undefined
            return (
              <li key={n.id}>
                <button
                  type="button"
                  onClick={() => void handleItemClick(n)}
                  style={{
                    width: '100%',
                    textAlign: 'left',
                    cursor: 'pointer',
                    padding: '8px 10px',
                    borderRadius: 8,
                    border: '1px solid var(--ms-border)',
                    background: n.read ? 'var(--ms-surface)' : 'var(--ms-primary-tint)',
                    font: 'inherit',
                  }}
                >
                  {meta && (
                    <div style={{ marginBottom: 4 }}>
                      <Tag color={meta.color} style={{ marginInlineEnd: 0 }}>{meta.label}</Tag>
                    </div>
                  )}
                  <div style={{ fontSize: 13.5, color: 'var(--ms-ink)', lineHeight: 1.45 }}>{n.content}</div>
                  <time
                    dateTime={n.createdAt}
                    style={{ display: 'block', marginTop: 4, fontSize: 12, color: 'var(--ms-ink-soft)' }}
                  >
                    {dayjs(n.createdAt).format('HH:mm DD/MM/YYYY')}
                  </time>
                </button>
              </li>
            )
          })}
        </ul>
      )}
    </div>
  )

  const isTopbar = variant === 'topbar'
  const resolvedClass = buttonClassName ?? (isTopbar ? 'ms-bell-btn' : 'admin-logout')

  return (
    <Popover
      trigger="click"
      placement={isTopbar ? 'bottomRight' : 'rightBottom'}
      open={open}
      onOpenChange={(next) => {
        setOpen(next)
        if (next) {
          void qc.invalidateQueries({ queryKey: ['staff-notifications', 'list'] })
        }
      }}
      content={content}
      arrow={false}
      destroyTooltipOnHide
    >
      <Tooltip
        title={count > 0 ? `${title} (${count} chưa đọc)` : title}
        placement={isTopbar ? 'bottomRight' : 'right'}
        open={open ? false : undefined}
      >
        <Button
          size={isTopbar ? 'middle' : 'small'}
          ghost={ghost}
          className={resolvedClass}
          block={!isTopbar && !collapsed}
          aria-label={count > 0 ? `${title}, ${count} chưa đọc` : title}
          icon={
            <Badge count={count} overflowCount={9} size="small" offset={[2, -2]}>
              <BellOutlined style={{ fontSize: isTopbar ? 15 : undefined, color: 'inherit' }} />
            </Badge>
          }
        >
          {(isTopbar || !collapsed) && 'Thông báo'}
        </Button>
      </Tooltip>
    </Popover>
  )
}
