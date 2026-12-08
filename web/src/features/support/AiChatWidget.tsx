import { CloseOutlined, PictureOutlined, RobotOutlined } from '@ant-design/icons'
import { Alert, App, Button, Tooltip } from 'antd'
import { useLayoutEffect, useRef, useState, type ChangeEvent } from 'react'
import { readEventStream } from '@/shared/api/sse'
import Composer from './Composer'
import MessageBubble, { ChatNotice } from './MessageBubble'
import { useExclusivePanel } from './useExclusivePanel'
import './support.css'

const AI_LABEL = 'Trợ lý AI'
/** Số tin gần nhất gửi kèm làm ngữ cảnh (backend nhận tối đa 10) */
const HISTORY = 10
const BUSY_MESSAGE = 'Trợ lý AI đang bận, vui lòng thử lại sau ít phút'

/** Ảnh gốc tối đa 10 MB; gửi đi sau khi thu nhỏ còn cạnh dài 768 px JPEG (~100-300 KB, server nhận ≤ 1,5 MB). */
const MAX_PHOTO_BYTES = 10 * 1024 * 1024
const PHOTO_EDGE = 768
const PHOTO_TYPES = ['image/jpeg', 'image/png', 'image/webp']

/** Lỗi có lời nhắn cho khách (từ server); lỗi khác (mất mạng...) thì dùng lời nhắn chung. */
class ChatError extends Error {}

/** `image`: data URL JPEG đã thu nhỏ, chỉ ở tin của khách; chỉ gửi kèm đúng lượt hỏi đó. */
type Turn = { role: 'user' | 'assistant'; content: string; image?: string; specialty?: string | null; emergency?: boolean }

/** Thu nhỏ ảnh trong trình duyệt (cạnh dài ≤ PHOTO_EDGE) và chuyển sang JPEG: ảnh nhỏ thì model xem nhanh hơn trên CPU. */
async function shrinkPhoto(file: File): Promise<string> {
  const bmp = await createImageBitmap(file)
  const scale = Math.min(1, PHOTO_EDGE / Math.max(bmp.width, bmp.height))
  const canvas = document.createElement('canvas')
  canvas.width = Math.round(bmp.width * scale)
  canvas.height = Math.round(bmp.height * scale)
  const ctx = canvas.getContext('2d')!
  // PNG / WebP trong suốt xuất sang JPEG sẽ thành nền đen: lót nền trắng trước
  ctx.fillStyle = '#fff'
  ctx.fillRect(0, 0, canvas.width, canvas.height)
  ctx.drawImage(bmp, 0, 0, canvas.width, canvas.height)
  bmp.close()
  return canvas.toDataURL('image/jpeg', 0.85)
}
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
  /** Câu trả lời đang hiện dần; null khi không có câu nào đang sinh */
  const [draft, setDraft] = useState<string | null>(null)
  /** Ảnh đã chọn, chờ gửi cùng câu hỏi tiếp theo */
  const [photo, setPhoto] = useState<string | null>(null)
  /** Đã đồng ý gửi ảnh trong phiên trang này (AC-12) */
  const consented = useRef(false)
  const fileRef = useRef<HTMLInputElement>(null)
  const bodyRef = useRef<HTMLDivElement>(null)
  const { message, modal } = App.useApp()
  useExclusivePanel('ai', open, () => setOpen(false))

  const pickPhoto = async (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0]
    e.target.value = '' // chọn lại đúng file đó vẫn nhận
    if (!file) return
    if (!PHOTO_TYPES.includes(file.type)) {
      message.error('Chỉ nhận ảnh JPG, PNG hoặc WebP')
      return
    }
    if (file.size > MAX_PHOTO_BYTES) {
      message.error('Ảnh quá lớn (tối đa 10 MB)')
      return
    }
    if (!consented.current) {
      const ok = await modal.confirm({
        title: 'Gửi ảnh cho trợ lý AI?',
        content: 'Ảnh chỉ dùng để AI xem trong lần hỏi này và không được lưu lại. AI chỉ mô tả và gợi ý chuyên khoa, '
          + 'không chẩn đoán qua ảnh; bác sĩ sẽ khám trực tiếp.',
        okText: 'Đồng ý',
        cancelText: 'Huỷ',
      })
      if (!ok) return
      consented.current = true
    }
    try {
      setPhoto(await shrinkPhoto(file))
    } catch {
      message.error('Không đọc được ảnh, vui lòng chọn ảnh khác')
    }
  }

  useLayoutEffect(() => {
    const el = bodyRef.current
    if (el) el.scrollTop = el.scrollHeight
  }, [open, turns.length, busy, failed, draft])

  /** Hỏi qua stream: chữ hiện dần (event delta), gợi ý khoa / cấp cứu tới cùng event done. */
  const ask = async (history: Turn[]) => {
    setBusy(true)
    setFailed(null)
    setDraft('')
    try {
      const messages = history.slice(-HISTORY).map(({ role, content }) => ({ role, content }))
      // Ảnh chỉ đi kèm câu hỏi cuối (cả khi bấm Gửi lại); ảnh ở các lượt trước không gửi lại (AC-14)
      const image = history[history.length - 1]?.image?.split(',')[1]
      const res = await fetch('/api/public/ai/chat/stream', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Accept: 'text/event-stream, application/json' },
        body: JSON.stringify({ messages, image }),
      })
      if (!res.ok || !res.body) {
        // 400 / 429: server trả JSON {code, message} trước khi mở stream
        const err = (await res.json().catch(() => null)) as { message?: string } | null
        // Không có JSON + 5xx: thường là backend chưa chạy (proxy Vite trả lỗi rỗng), không phải AI bận
        throw new ChatError(err?.message ?? (res.status >= 500 ? 'Không kết nối được máy chủ, vui lòng thử lại sau' : BUSY_MESSAGE))
      }
      const out: { reply?: ChatReply; error?: string } = {}
      await readEventStream(res.body, (e) => {
        const data = JSON.parse(e.data)
        if (e.event === 'delta') setDraft((d) => (d ?? '') + (data as { text: string }).text)
        else if (e.event === 'done') out.reply = data as ChatReply
        else if (e.event === 'error') out.error = (data as { message: string }).message
      })
      if (!out.reply) throw new ChatError(out.error ?? 'Mất kết nối khi đang trả lời, vui lòng thử lại')
      const { reply, specialty, emergency } = out.reply
      setTurns([...history, { role: 'assistant', content: reply, specialty, emergency }])
    } catch (err) {
      setFailed(err instanceof ChatError ? err.message : 'Không kết nối được trợ lý AI, vui lòng thử lại')
    } finally {
      setBusy(false)
      setDraft(null)
    }
  }

  const send = (text: string) => {
    const history: Turn[] = [...turns, { role: 'user', content: text, image: photo ?? undefined }]
    setTurns(history)
    setPhoto(null)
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
                {t.image && <img className="ai-photo" src={t.image} alt="Ảnh bạn gửi" />}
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
            {draft && (
              <MessageBubble mine={false} author={AI_LABEL} body={draft} status="Đang trả lời…" />
            )}
            {busy && !draft && <ChatNotice>Trợ lý đang trả lời…</ChatNotice>}
            {failed && !busy && (
              <ChatNotice>
                {failed} ·{' '}
                <button type="button" className="sc-link" onClick={() => void ask(turns)}>Gửi lại</button>
              </ChatNotice>
            )}
          </div>
          {photo && (
            <div className="ai-attach">
              <img src={photo} alt="Ảnh sẽ gửi" />
              <span>Ảnh sẽ gửi kèm câu hỏi, không được lưu lại</span>
              <Button type="text" size="small" icon={<CloseOutlined />} onClick={() => setPhoto(null)} aria-label="Bỏ ảnh" />
            </div>
          )}
          <input ref={fileRef} type="file" accept={PHOTO_TYPES.join(',')} hidden onChange={(e) => void pickPhoto(e)} />
          <Composer
            id="ai-chat-input"
            onSend={send}
            busy={busy}
            placeholder={photo ? 'Mô tả thêm: vị trí, bị bao lâu, ngứa hay đau…' : 'Mô tả triệu chứng của bạn…'}
            before={(
              <Tooltip title="Gửi ảnh vùng da">
                <Button
                  shape="circle"
                  size="large"
                  className="ai-attach-btn"
                  icon={<PictureOutlined />}
                  onClick={() => fileRef.current?.click()}
                  disabled={busy}
                  aria-label="Gửi ảnh vùng da"
                />
              </Tooltip>
            )}
          />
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
