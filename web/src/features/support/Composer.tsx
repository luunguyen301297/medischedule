import { SendOutlined } from '@ant-design/icons'
import { Button, Input } from 'antd'
import { useState, type KeyboardEvent, type ReactNode } from 'react'
import { MAX_BODY } from './api'

/**
 * Ô nhập tin dùng chung (khách + nhân viên): Enter gửi, Shift+Enter xuống dòng, không gửi khi đang gõ bộ gõ tiếng Việt
 * (IME). Không cắt tin dài: đếm ký tự đỏ lên và chặn gửi kèm lời báo giới hạn (AC-08).
 */
export default function Composer({
  id,
  onSend,
  busy,
  onStop,
  placeholder = 'Nhập tin nhắn…',
  before,
}: {
  id: string
  /** Nút thêm đặt trước ô nhập (vd. đính ảnh ở khung trợ lý AI) */
  before?: ReactNode
  /** Trả false thì giữ nguyên nội dung ô nhập (gửi lỗi) */
  onSend: (body: string) => void | boolean | Promise<void | boolean>
  busy?: boolean
  /** Có thì khi busy nút gửi đổi thành nút dừng (trợ lý AI) */
  onStop?: () => void
  placeholder?: string
}) {
  const [text, setText] = useState('')
  const trimmed = text.trim()
  const tooLong = trimmed.length > MAX_BODY

  const submit = async () => {
    if (!trimmed || tooLong || busy) return
    const result = await onSend(trimmed)
    if (result !== false) setText('')
  }

  const onKeyDown = (e: KeyboardEvent<HTMLTextAreaElement>) => {
    if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) {
      e.preventDefault()
      void submit()
    }
  }

  return (
    <div className="sc-compose">
      {before}
      <div className="sc-compose-input">
        <label htmlFor={id} className="sc-sr-only">Nội dung tin nhắn</label>
        <Input.TextArea
          id={id}
          value={text}
          onChange={(e) => setText(e.target.value)}
          onKeyDown={onKeyDown}
          placeholder={placeholder}
          autoSize={{ minRows: 1, maxRows: 5 }}
          count={{ show: text.length > MAX_BODY - 200, max: MAX_BODY }}
          status={tooLong ? 'error' : undefined}
        />
        {tooLong && <div className="sc-meta is-error">Tin nhắn tối đa 2.000 ký tự</div>}
      </div>
      {busy && onStop ? (
        <Button
          key="stop"
          type="primary"
          shape="circle"
          size="large"
          className="sc-send"
          icon={<span className="sc-stop" aria-hidden />}
          onClick={onStop}
          aria-label="Dừng trả lời"
          title="Dừng trả lời"
        />
      ) : (
        <Button
          key="send"
          type="primary"
          shape="circle"
          size="large"
          className="sc-send"
          icon={<SendOutlined />}
          onClick={() => void submit()}
          disabled={!trimmed || tooLong}
          loading={busy}
          aria-label="Gửi tin nhắn"
        />
      )}
    </div>
  )
}
