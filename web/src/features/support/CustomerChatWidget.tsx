import { CloseOutlined, CustomerServiceOutlined } from '@ant-design/icons'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Badge, Button } from 'antd'
import { Fragment, useEffect, useLayoutEffect, useRef, useState } from 'react'
import { authApi } from '@/features/auth'
import { errorMessage, tokenStore } from '@/shared/api/http'
import { openEventStream } from '@/shared/api/sse'
import { customerSupportApi, visitorHeaders, type CustomerMessage, type CustomerThread } from './api'
import Composer from './Composer'
import MessageBubble, { ChatNotice, layoutMessages } from './MessageBubble'
import { useExclusivePanel } from './useExclusivePanel'
import { visitorStore } from './visitor'
import './support.css'

const STAFF_LABEL = 'CSKH MediSchedule'

type Pending = { key: string; body: string; status: 'sending' | 'failed'; error?: string }

/**
 * Ô chat CSKH nổi ở góc phải dưới trang chủ. Khách vãng lai dùng mã trình duyệt; bệnh nhân dùng tài khoản; đăng nhập vai
 * trò khác thì không hiện (AC-12). Đổi danh tính (đăng nhập / đăng xuất) thì dựng lại từ đầu nhờ `key`.
 */
export default function CustomerChatWidget() {
  const hasToken = !!tokenStore.get()
  const { data: me, isError } = useQuery({ queryKey: ['me'], queryFn: authApi.me, enabled: hasToken })
  if (!hasToken) return <CustomerChat key="visitor" identity="visitor" />
  if (isError || me?.role !== 'PATIENT') return null
  return <CustomerChat key={`p:${me.id}`} identity={`p:${me.id}`} />
}

/** Thêm tin vào cache (bỏ trùng theo id); tin STAFF tới khi bảng đang thu nhỏ thì tăng số chưa đọc. */
function merge(old: CustomerThread | undefined, m: CustomerMessage, countUnread: boolean): CustomerThread {
  const base: CustomerThread = old ?? { conversation: null, messages: [], hasMore: false }
  if (base.messages.some((x) => x.id === m.id)) return base
  const conversation = base.conversation && m.sender === 'STAFF'
    ? {
        ...base.conversation,
        staffReplied: true,
        customerUnread: base.conversation.customerUnread + (countUnread ? 1 : 0),
      }
    : base.conversation
  return { ...base, conversation, messages: [...base.messages, m] }
}

function CustomerChat({ identity }: { identity: string }) {
  const qc = useQueryClient()
  const qk = ['support', 'customer', identity]
  const [open, setOpen] = useState(false)
  const [pending, setPending] = useState<Pending[]>([])
  const [older, setOlder] = useState<CustomerMessage[]>([])
  const [olderMore, setOlderMore] = useState<boolean | null>(null)
  // Khách vãng lai chưa có mã trình duyệt thì chắc chắn chưa có hội thoại: không gọi API cho tới khi mở bảng / gửi tin
  const [started, setStarted] = useState(identity !== 'visitor' || visitorStore.has())
  const thread = useQuery({ queryKey: qk, queryFn: () => customerSupportApi.thread(), enabled: started })
  const conversation = thread.data?.conversation ?? null
  const unread = conversation?.customerUnread ?? 0
  const openRef = useRef(open)
  openRef.current = open
  const bodyRef = useRef<HTMLDivElement>(null)
  useExclusivePanel('support', open, () => setOpen(false))
  const keepScroll = useRef(false)

  // TL Action Item 3: chỉ giữ kết nối SSE khi đã có hội thoại hoặc đang mở bảng; unmount / đổi danh tính thì đóng
  const streamOn = !!conversation || open
  useEffect(() => {
    if (!streamOn) return undefined
    return openEventStream('/public/support/stream', {
      headers: visitorHeaders,
      onOpen: () => {
        setStarted(true)
        void qc.invalidateQueries({ queryKey: qk })
      },
      onEvent: (e) => {
        if (e.event !== 'message') return
        const m = JSON.parse(e.data) as CustomerMessage
        qc.setQueryData<CustomerThread>(qk, (old) => merge(old, m, !openRef.current))
        if (openRef.current && m.sender === 'STAFF') void customerSupportApi.read()
      },
    })
  }, [streamOn, identity])

  // Mở bảng: hết dấu chưa đọc (AC-04)
  useEffect(() => {
    if (!open || unread === 0) return
    qc.setQueryData<CustomerThread>(qk, (old) =>
      old?.conversation ? { ...old, conversation: { ...old.conversation, customerUnread: 0 } } : old)
    void customerSupportApi.read()
  }, [open, unread])

  // Thu bảng: bỏ các trang tin cũ đã tải thêm
  useEffect(() => {
    if (!open) {
      setOlder([])
      setOlderMore(null)
    }
  }, [open])

  const latest = thread.data?.messages ?? []
  const all = [...older.filter((o) => !latest.some((l) => l.id === o.id)), ...latest]
  const hasMore = olderMore ?? thread.data?.hasMore ?? false

  // Tin mới / tin đang gửi: cuộn xuống cuối (trừ khi vừa tải tin cũ ở đầu)
  useLayoutEffect(() => {
    const el = bodyRef.current
    if (!el) return
    if (keepScroll.current) {
      keepScroll.current = false
      return
    }
    el.scrollTop = el.scrollHeight
  }, [open, all.length, pending.length])

  const send = async (body: string, retryKey?: string) => {
    const key = retryKey ?? `${Date.now()}-${Math.random()}`
    setPending((p) => (retryKey
      ? p.map((x) => (x.key === key ? { ...x, status: 'sending', error: undefined } : x))
      : [...p, { key, body, status: 'sending' }]))
    try {
      const m = await customerSupportApi.send(body)
      qc.setQueryData<CustomerThread>(qk, (old) => merge(old, m, false))
      setPending((p) => p.filter((x) => x.key !== key))
      if (!qc.getQueryData<CustomerThread>(qk)?.conversation) {
        // Tin đầu tiên: tải lại để có hội thoại (stream SSE mở theo)
        setStarted(true)
        void qc.invalidateQueries({ queryKey: qk })
      }
    } catch (err) {
      // AC-09: không âm thầm mất tin — giữ lại kèm nút Gửi lại
      setPending((p) => p.map((x) => (x.key === key ? { ...x, status: 'failed', error: errorMessage(err) } : x)))
    }
  }

  const loadOlder = async () => {
    const first = all[0]
    if (!first) return
    try {
      const page = await customerSupportApi.thread(first.id)
      keepScroll.current = true
      setOlder((o) => [...page.messages, ...o])
      setOlderMore(page.hasMore)
    } catch {
      setOlderMore(true)
    }
  }

  const staffReplied = conversation?.staffReplied || all.some((m) => m.sender === 'STAFF')
  const customerWrote = all.some((m) => m.sender === 'CUSTOMER') || pending.length > 0

  return (
    <>
      {open && (
        <section className="sc-panel" role="dialog" aria-label="Chat với chăm sóc khách hàng">
          <header className="sc-panel-head">
            <span className="sc-avatar is-brand" aria-hidden><CustomerServiceOutlined /></span>
            <div className="sc-head-text">
              <b>{STAFF_LABEL}</b>
              <div className="sc-panel-sub">Hỏi đáp về lịch khám, bác sĩ, chi phí</div>
            </div>
            <Button type="text" icon={<CloseOutlined />} onClick={() => setOpen(false)} aria-label="Thu nhỏ ô chat" />
          </header>
          <div className="sc-body" ref={bodyRef} aria-live="polite">
            {hasMore && (
              <Button size="small" type="link" className="sc-older" onClick={() => void loadOlder()}>
                Xem tin cũ hơn
              </Button>
            )}
            <MessageBubble
              mine={false}
              author={STAFF_LABEL}
              body="Xin chào! MediSchedule có thể giúp gì cho bạn? Bạn cứ nhắn câu hỏi, nhân viên sẽ trả lời ngay tại đây."
            />
            {layoutMessages(all, (m) => m.sender).map(({ m, first, day }) => (
              <Fragment key={m.id}>
                {day && <ChatNotice>{day}</ChatNotice>}
                <MessageBubble
                  mine={m.sender === 'CUSTOMER'}
                  first={first}
                  author={m.sender === 'STAFF' ? STAFF_LABEL : undefined}
                  body={m.body}
                  time={m.createdAt}
                />
              </Fragment>
            ))}
            {pending.map((p, i) => (
              <MessageBubble
                key={p.key}
                mine
                first={i === 0 && all[all.length - 1]?.sender !== 'CUSTOMER'}
                body={p.body}
                error={p.status === 'failed'}
                status={p.status === 'sending' ? 'Đang gửi…' : (
                  <>
                    Gửi lỗi{p.error ? `: ${p.error}` : ''} ·{' '}
                    <button type="button" className="sc-link" onClick={() => void send(p.body, p.key)}>Gửi lại</button>
                  </>
                )}
              />
            ))}
            {customerWrote && !staffReplied && (
              <ChatNotice>Nhân viên sẽ trả lời sớm nhất có thể.</ChatNotice>
            )}
          </div>
          <Composer id="support-customer-input" onSend={(b) => void send(b)} />
        </section>
      )}
      <div className="sc-fab">
        <Badge count={open ? 0 : unread} offset={[-4, 4]}>
          <Button
            type="primary"
            shape="circle"
            size="large"
            icon={open ? <CloseOutlined /> : <CustomerServiceOutlined />}
            onClick={() => {
              setOpen((o) => !o)
              setStarted(true)
            }}
            aria-label={open ? 'Thu nhỏ ô chat' : 'Chat với chăm sóc khách hàng'}
            aria-expanded={open}
          />
        </Badge>
      </div>
    </>
  )
}
