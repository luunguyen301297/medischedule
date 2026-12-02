import { CloseOutlined, RobotOutlined } from '@ant-design/icons'
import { Alert, Button, Tooltip } from 'antd'
import { useLayoutEffect, useRef, useState } from 'react'
import { errorMessage, http } from '@/shared/api/http'
import Composer from './Composer'
import MessageBubble, { ChatNotice } from './MessageBubble'
import { useExclusivePanel } from './useExclusivePanel'
import './support.css'

const AI_LABEL = 'Trợ lý AI'
/** Số tin gần nhất gửi kèm làm ngữ cảnh (backend nhận tối đa 10) */
const HISTORY = 10

type Turn = { role: 'user' | 'assistant'; content: string; specialty?: string | null; emergency?: boolean }
type ChatReply = { reply: string; specialty: string | null; emergency: boolean }

/**
 * Trợ lý AI nổi ngay trên nút CSKH ở trang chủ: gợi ý chuyên khoa từ triệu chứng. Hội thoại chỉ giữ trong bộ nhớ trang
 * (không lưu server), tải lại trang là mất.
 */
export default function AiChatWidget() {
  const [open, setOpen] = useState(false)
  const [turns, setTurns] = useState<Turn[]>([])
  const [busy, setBusy] = useState(false)
  const [failed, setFailed] = useState<string | null>(null)
  const bodyRef = useRef<HTMLDivElement>(null)
  useExclusivePanel('ai', open, () => setOpen(false))

  useLayoutEffect(() => {
    const el = bodyRef.current
    if (el) el.scrollTop = el.scrollHeight
  }, [open, turns.length, busy, failed])

  const ask = async (history: Turn[]) => {
    setBusy(true)
    setFailed(null)
    try {
      const messages = history.slice(-HISTORY).map(({ role, content }) => ({ role, content }))
      const { data } = await http.post<ChatReply>('/public/ai/chat', { messages })
      setTurns([...history, { role: 'assistant', content: data.reply, specialty: data.specialty, emergency: data.emergency }])
    } catch (err) {
      setFailed(errorMessage(err))
    } finally {
      setBusy(false)
    }
  }

  const send = (text: string) => {
    const history: Turn[] = [...turns, { role: 'user', content: text }]
    setTurns(history)
    void ask(history)
  }

  const book = () => {
    setOpen(false)
    document.getElementById('dat-lich')?.scrollIntoView({ behavior: 'smooth' })
  }

  return (
    <>
      {open && (
        <section className="sc-panel ai-panel" role="dialog" aria-label="Chat với trợ lý AI">
          <header className="sc-panel-head">
            <span className="sc-avatar is-brand" aria-hidden><RobotOutlined /></span>
            <div className="sc-head-text">
              <b>{AI_LABEL}</b>
              <div className="sc-panel-sub">Gợi ý chuyên khoa theo triệu chứng</div>
            </div>
            <Button type="text" icon={<CloseOutlined />} onClick={() => setOpen(false)} aria-label="Thu nhỏ trợ lý AI" />
          </header>
          <div className="sc-body" ref={bodyRef} aria-live="polite">
            <MessageBubble
              mine={false}
              author={AI_LABEL}
              body="Xin chào! Bạn hãy mô tả triệu chứng, tôi sẽ gợi ý chuyên khoa phù hợp để đặt lịch."
            />
            <ChatNotice>AI chỉ gợi ý, không thay cho chẩn đoán của bác sĩ.</ChatNotice>
            {turns.map((t, i) => (
              <div key={i} className="ai-turn">
                <MessageBubble
                  mine={t.role === 'user'}
                  first={i === 0 || turns[i - 1].role !== t.role}
                  author={t.role === 'assistant' ? AI_LABEL : undefined}
                  body={t.content}
                  error={!!failed && !busy && i === turns.length - 1 && t.role === 'user'}
                  status={t.specialty ? (
                    <>
                      Gợi ý: <b>{t.specialty}</b> ·{' '}
                      <button type="button" className="sc-link" onClick={book}>Đặt lịch khám</button>
                    </>
                  ) : undefined}
                />
                {t.emergency && (
                  <Alert
                    className="ai-alert"
                    type="error"
                    showIcon
                    message="Dấu hiệu cần cấp cứu: hãy gọi 115 hoặc tới cơ sở cấp cứu gần nhất ngay."
                  />
                )}
              </div>
            ))}
            {busy && <ChatNotice>Trợ lý đang trả lời…</ChatNotice>}
            {failed && !busy && (
              <ChatNotice>
                {failed} ·{' '}
                <button type="button" className="sc-link" onClick={() => void ask(turns)}>Gửi lại</button>
              </ChatNotice>
            )}
          </div>
          <Composer id="ai-chat-input" onSend={send} busy={busy} placeholder="Mô tả triệu chứng của bạn…" />
        </section>
      )}
      <div className="sc-fab ai-fab">
        <Tooltip title={open ? undefined : 'Chat với trợ lý AI'} placement="left">
          <Button
            shape="circle"
            size="large"
            icon={open ? <CloseOutlined /> : <RobotOutlined />}
            onClick={() => setOpen((o) => !o)}
            aria-label={open ? 'Thu nhỏ trợ lý AI' : 'Chat với trợ lý AI'}
            aria-expanded={open}
          />
        </Tooltip>
      </div>
    </>
  )
}
