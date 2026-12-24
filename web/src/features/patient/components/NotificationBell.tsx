import { BellOutlined, CalendarOutlined } from '@ant-design/icons'
import { App, Badge, Button, Empty, Popover, Spin, Space } from 'antd'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef, useState } from 'react'
import { useLocation, useNavigate } from 'react-router'
import { BOOKING_PREFILL_KEY, clinicToday, type BookingPrefill } from '@/features/landing'
import { atTime } from '../labels'
import { notificationApi, NOTIFICATION_KEYS, type FollowUpPayload, type NotificationItem } from '../notifications'
import './notification-bell.css'

const isFollowUp = (n: NotificationItem): n is NotificationItem & { payload: FollowUpPayload } =>
  n.type === 'FOLLOW_UP' && !!n.payload && typeof (n.payload as FollowUpPayload).followUpDate === 'string'

const medicationActionRequired = (n: NotificationItem) =>
  n.type === 'MEDICATION_REMINDER'
  && !!n.payload
  && (n.payload as Record<string, unknown>).actionRequired !== false

const APPOINTMENT_TYPES = new Set([
  'APPOINTMENT_RESCHEDULED',
  'APPOINTMENT_REASSIGNED',
  'APPOINTMENT_CANCELLED',
  'DOCTOR_REQUEST_SCHEDULED',
  'QUEUE_REORDERED',
])

/**
 * Chuông ở header khu /me/*: huy hiệu số chưa đọc (quá 9 hiện "9+"), cập nhật khi chuyển trang hoặc quay lại tab
 * (AC-22, AC-28). Mở danh sách là đánh dấu đã đọc các thông báo đang hiện (AC-24, GĐ-07).
 */
export default function NotificationBell() {
  const qc = useQueryClient()
  const navigate = useNavigate()
  const { pathname } = useLocation()
  const [open, setOpen] = useState(false)
  const { message } = App.useApp()

  const unread = useQuery({
    queryKey: NOTIFICATION_KEYS.unread,
    queryFn: notificationApi.unreadCount,
    refetchOnWindowFocus: true,
  })
  // Chuyển trang trong khu /me/* thì hỏi lại số chưa đọc
  const firstPath = useRef(true)
  useEffect(() => {
    if (firstPath.current) {
      firstPath.current = false
      return
    }
    void qc.invalidateQueries({ queryKey: NOTIFICATION_KEYS.unread })
  }, [pathname, qc])

  const list = useQuery({
    queryKey: NOTIFICATION_KEYS.list,
    queryFn: () => notificationApi.list(0, 20),
    enabled: open,
    staleTime: 0,
  })

  // Danh sách hiện xong: đánh dấu đã đọc những cái chưa đọc đang hiện, rồi cập nhật huy hiệu
  useEffect(() => {
    if (!open || !list.data) return
    const ids = list.data.content.filter((n) => !n.read).map((n) => n.id)
    if (ids.length === 0) return
    notificationApi.markRead(ids)
      .then(() => qc.invalidateQueries({ queryKey: NOTIFICATION_KEYS.unread }))
      .catch(() => undefined)
  }, [open, list.data, qc])

  const book = (p: FollowUpPayload) => {
    const prefill: BookingPrefill = { date: p.followUpDate >= clinicToday() ? p.followUpDate : null }
    setOpen(false)
    navigate('/me/assistant', { state: { [BOOKING_PREFILL_KEY]: prefill } })
  }

  const medicationAction = async (n: NotificationItem, action: 'TAKEN' | 'SNOOZE', snoozeMinutes?: 15 | 60) => {
    try {
      await notificationApi.medicationAction(n.id, action, snoozeMinutes)
      await qc.invalidateQueries({ queryKey: NOTIFICATION_KEYS.list })
      await qc.invalidateQueries({ queryKey: NOTIFICATION_KEYS.unread })
      message.success(action === 'TAKEN' ? 'Đã ghi đã uống' : 'Đã đặt nhắc lại')
    } catch (e) {
      message.error(e instanceof Error ? e.message : 'Không xử lý được lời nhắc')
    }
  }

  const count = unread.data ?? 0
  const items = list.data?.content ?? []

  const content = (
    <div className="nb-panel">
      <div className="nb-head">Thông báo</div>
      {list.isLoading ? (
        <div className="nb-state"><Spin /></div>
      ) : list.isError ? (
        <div className="nb-state">Không tải được thông báo, thử lại sau</div>
      ) : items.length === 0 ? (
        <Empty className="nb-state" image={Empty.PRESENTED_IMAGE_SIMPLE} description="Chưa có thông báo" />
      ) : (
        <ul className="nb-list">
          {items.map((n) => (
            <li key={n.id} className={n.read ? 'nb-item' : 'nb-item is-unread'}>
              {!n.read && <span className="nb-dot" aria-label="Chưa đọc" />}
              <div className="nb-body">
                {n.type === 'MEDICATION_REMINDER' ? (
                  <button
                    type="button"
                    className="nb-text nb-link"
                    onClick={() => {
                      setOpen(false)
                      navigate('/me/medications')
                    }}
                  >
                    {n.content}
                  </button>
                ) : (
                  <p className="nb-text">{n.content}</p>
                )}
                <div className="nb-meta">
                  <time dateTime={n.createdAt}>{atTime(n.createdAt)}</time>
                  {isFollowUp(n) && (
                    <Button size="small" type="primary" icon={<CalendarOutlined />} onClick={() => book(n.payload)}>
                      Đặt lịch
                    </Button>
                  )}
                  {n.type != null && APPOINTMENT_TYPES.has(n.type) && (
                    <Button
                      size="small"
                      type="primary"
                      icon={<CalendarOutlined />}
                      onClick={() => {
                        setOpen(false)
                        navigate('/me/appointments')
                      }}
                    >
                      Xem lịch hẹn
                    </Button>
                  )}
                  {n.type === 'DOCTOR_REQUEST_REJECTED' && (
                    <Button
                      size="small"
                      icon={<CalendarOutlined />}
                      onClick={() => {
                        setOpen(false)
                        navigate('/')
                      }}
                    >
                      Đặt lịch mới
                    </Button>
                  )}
                  {medicationActionRequired(n) && (
                    <Space size="small">
                      <Button size="small" type="primary" onClick={() => void medicationAction(n, 'TAKEN')}>
                        Đã uống
                      </Button>
                      <Button size="small" onClick={() => void medicationAction(n, 'SNOOZE', 15)}>Nhắc sau 15 phút</Button>
                      <Button size="small" onClick={() => void medicationAction(n, 'SNOOZE', 60)}>Nhắc sau 1 giờ</Button>
                    </Space>
                  )}
                </div>
              </div>
            </li>
          ))}
        </ul>
      )}
    </div>
  )

  return (
    <Popover
      trigger="click"
      placement="bottomRight"
      open={open}
      onOpenChange={setOpen}
      content={content}
      arrow={false}
      destroyTooltipOnHide
    >
      <Button
        type="text"
        shape="circle"
        className="nb-trigger"
        aria-label={count > 0 ? `Thông báo, ${count} chưa đọc` : 'Thông báo'}
        icon={<Badge count={count} overflowCount={9} size="small"><BellOutlined className="nb-icon" /></Badge>}
      />
    </Popover>
  )
}
