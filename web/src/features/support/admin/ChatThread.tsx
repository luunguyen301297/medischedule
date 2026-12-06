import { ArrowLeftOutlined } from '@ant-design/icons'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { App, Button, Spin, Tag } from 'antd'
import { Fragment, useEffect, useLayoutEffect, useRef, useState } from 'react'
import { errorMessage } from '@/shared/api/http'
import {
  customerName,
  staffSupportApi,
  STATUS_LABEL,
  supportKeys,
  type ConversationDetail,
  type StaffMessage,
  type StaffMessages,
} from '../api'
import Composer from '../Composer'
import MessageBubble, { ChatNotice, layoutMessages } from '../MessageBubble'
import Avatar from './Avatar'

const STATUS_COLOR = { NEW: 'gold', OPEN: 'blue', CLOSED: 'default' } as const

/**
 * Khung chat một hội thoại phía nhân viên, dùng chung cho trang Chat CSKH và ô chat nổi (cùng cache → trạng thái đọc
 * đồng bộ, AC-21). Đang mở mà có tin khách chưa đọc thì đánh dấu đã đọc cho cả đội (AC-16).
 */
export default function ChatThread({ conversationId, onBack }: { conversationId: number; onBack?: () => void }) {
  const qc = useQueryClient()
  const { message } = App.useApp()
  const detail = useQuery({ queryKey: supportKeys.detail(conversationId), queryFn: () => staffSupportApi.detail(conversationId) })
  const msgs = useQuery({
    queryKey: supportKeys.messages(conversationId),
    queryFn: () => staffSupportApi.messages(conversationId),
  })
  const [older, setOlder] = useState<StaffMessage[]>([])
  const [olderMore, setOlderMore] = useState<boolean | null>(null)
  const bodyRef = useRef<HTMLDivElement>(null)
  const keepScroll = useRef(false)
  const conv = detail.data?.conversation
  const unread = conv?.staffUnread ?? 0

  useEffect(() => {
    setOlder([])
    setOlderMore(null)
  }, [conversationId])

  useEffect(() => {
    if (unread === 0) return
    qc.setQueryData<ConversationDetail>(supportKeys.detail(conversationId), (old) =>
      old && { ...old, conversation: { ...old.conversation, staffUnread: 0 } })
    staffSupportApi.read(conversationId)
      .then(() => qc.invalidateQueries({ queryKey: supportKeys.unread }))
      .catch(() => undefined)
  }, [conversationId, unread, qc])

  const refresh = () => {
    void qc.invalidateQueries({ queryKey: supportKeys.detail(conversationId) })
    void qc.invalidateQueries({ queryKey: supportKeys.lists })
  }

  const send = useMutation({
    mutationFn: (body: string) => staffSupportApi.send(conversationId, body),
    onSuccess: (m) => {
      qc.setQueryData<StaffMessages>(supportKeys.messages(conversationId), (old) =>
        old && !old.messages.some((x) => x.id === m.id) ? { ...old, messages: [...old.messages, m] } : old)
      refresh()
    },
  })

  const close = useMutation({
    mutationFn: () => staffSupportApi.close(conversationId),
    onSuccess: () => {
      message.success('Đã đóng hội thoại')
      refresh()
    },
    onError: (err) => message.error(errorMessage(err)),
  })

  const latest = msgs.data?.messages ?? []
  const all = [...older.filter((o) => !latest.some((l) => l.id === o.id)), ...latest]
  const hasMore = olderMore ?? msgs.data?.hasMore ?? false

  useLayoutEffect(() => {
    const el = bodyRef.current
    if (!el) return
    if (keepScroll.current) {
      keepScroll.current = false
      return
    }
    el.scrollTop = el.scrollHeight
  }, [conversationId, all.length])

  const loadOlder = async () => {
    const first = all[0]
    if (!first) return
    try {
      const page = await staffSupportApi.messages(conversationId, first.id)
      keepScroll.current = true
      setOlder((o) => [...page.messages, ...o])
      setOlderMore(page.hasMore)
    } catch (err) {
      message.error(errorMessage(err))
    }
  }

  if (detail.isLoading) return <div className="sc-thread"><Spin className="sc-empty" /></div>
  if (!detail.data || !conv) return <div className="sc-thread"><p className="sc-empty">Không tải được hội thoại</p></div>
  const customer = detail.data.customer

  return (
    <div className="sc-thread">
      <header className="sc-thread-head">
        <div className="sc-thread-who">
          {onBack && <Button type="text" size="small" icon={<ArrowLeftOutlined />} onClick={onBack} aria-label="Quay lại danh sách" />}
          <Avatar name={customerName(conv)} visitor={customer.kind !== 'PATIENT'} />
          <div className="sc-head-text">
            <div className="sc-thread-title">
              <b>{customerName(conv)}</b>
              <Tag bordered={false}>{customer.kind === 'PATIENT' ? 'Bệnh nhân' : 'Khách vãng lai'}</Tag>
              <Tag bordered={false} color={STATUS_COLOR[conv.status]}>{STATUS_LABEL[conv.status]}</Tag>
            </div>
            <div className="sc-thread-sub">
              {customer.kind === 'PATIENT'
                ? [customer.phone, customer.email].filter(Boolean).join(' · ') || 'Chưa có liên hệ'
                : 'Khách chưa đăng nhập'}
              {' · '}
              {conv.assignee ? `Phụ trách: ${conv.assignee.fullName ?? `#${conv.assignee.id}`}` : 'Chưa có người phụ trách'}
            </div>
          </div>
        </div>
        {conv.status !== 'CLOSED' && (
          <Button size="small" onClick={() => close.mutate()} loading={close.isPending}>Đóng hội thoại</Button>
        )}
      </header>
      <div className="sc-body" ref={bodyRef} aria-live="polite">
        {hasMore && (
          <Button size="small" type="link" className="sc-older" onClick={() => void loadOlder()}>Xem tin cũ hơn</Button>
        )}
        {msgs.isLoading && <Spin className="sc-empty" />}
        {layoutMessages(all, (m) => (m.sender === 'STAFF' ? `STAFF:${m.staffId}` : 'CUSTOMER')).map(({ m, first, day }) => (
          <Fragment key={m.id}>
            {day && <ChatNotice>{day}</ChatNotice>}
            <MessageBubble
              mine={m.sender === 'STAFF'}
              first={first}
              author={m.sender === 'STAFF' ? (m.staffName ?? 'Nhân viên') : null}
              body={m.body}
              time={m.createdAt}
            />
          </Fragment>
        ))}
      </div>
      <Composer
        id={`support-staff-input-${conversationId}`}
        busy={send.isPending}
        placeholder="Trả lời khách…"
        onSend={async (body) => {
          try {
            await send.mutateAsync(body)
            return true
          } catch (err) {
            message.error(errorMessage(err))
            return false
          }
        }}
      />
    </div>
  )
}
