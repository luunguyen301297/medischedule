import { CalendarOutlined, CameraOutlined, HistoryOutlined, MedicineBoxOutlined, PlusOutlined } from '@ant-design/icons'
import { Button } from 'antd'
import { useLayoutEffect } from 'react'
import { AiComposer, AiTurns, useAiChat } from './AiChatWidget'
import './assistant.css'

const SUGGESTIONS = [
  { icon: <MedicineBoxOutlined />, text: 'Tôi bị sốt, đau họng 2 ngày nay, nên khám khoa nào?' },
  { icon: <CalendarOutlined />, text: 'Chiều nay có bác sĩ nào trực không?' },
  { icon: <HistoryOutlined />, text: 'Tôi muốn khám lại bác sĩ đã từng khám cho tôi' },
  { icon: <CameraOutlined />, text: 'Gửi ảnh vùng da bị nổi mẩn để được gợi ý', photo: true },
]

/** Tên gọi (từ cuối, kiểu tên Việt) cho lời chào */
const givenName = (fullName: string) => fullName.trim().split(/\s+/).pop() ?? ''

/**
 * Trang "Trợ lý y tế" của bệnh nhân đã đăng nhập: chat AI toàn trang kiểu Gemini / ChatGPT. Chưa hỏi gì thì hiện lời
 * chào + câu gợi ý; ô nhập dính đáy trang. Cùng logic với khung AI nổi ở trang chủ (useAiChat).
 */
export default function AiAssistant({ fullName, onBook }: { fullName: string; onBook: () => void }) {
  const chat = useAiChat(true)
  const empty = chat.turns.length === 0 && !chat.busy

  // Trang cuộn theo cửa sổ (thanh điều hướng + ô nhập dính): có tin mới thì cuộn xuống cuối
  useLayoutEffect(() => {
    if (!empty) window.scrollTo({ top: document.documentElement.scrollHeight })
  }, [empty, chat.turns.length, chat.busy, chat.failed, chat.shownDraft])

  return (
    <div className="as-page">
      {empty ? (
        <div className="as-hero">
          <h1><span className="as-grad">Xin chào, {givenName(fullName)}</span></h1>
          <p>Mô tả triệu chứng hoặc gửi ảnh, trợ lý sẽ gợi ý chuyên khoa, bác sĩ đang trực và đặt lịch giúp bạn.</p>
          <div className="as-suggest">
            {SUGGESTIONS.map((s) => (
              <button
                key={s.text}
                type="button"
                onClick={() => (s.photo ? chat.fileRef.current?.click() : chat.send(s.text))}
              >
                <span className="as-suggest-icon" aria-hidden>{s.icon}</span>
                <span>{s.text}</span>
              </button>
            ))}
          </div>
        </div>
      ) : (
        <div className="as-thread" aria-live="polite">
          <div className="as-thread-head">
            <Button icon={<PlusOutlined />} onClick={chat.reset} disabled={chat.busy}>Cuộc trò chuyện mới</Button>
            {chat.patient && chat.hasPatientContextConsent && (
              <Button type="link" onClick={chat.revokePatientContext} disabled={chat.busy}>
                Ngừng dùng hồ sơ và xóa hội thoại
              </Button>
            )}
          </div>
          <AiTurns chat={chat} onBook={onBook} page />
        </div>
      )}
      <div className="as-dock">
        <div className="as-compose">
          <AiComposer chat={chat} id="assistant-input" placeholder="Hỏi trợ lý y tế…" />
        </div>
        <p className="as-disclaimer">
          Trợ lý AI chỉ gợi ý, không thay cho chẩn đoán của bác sĩ. Dấu hiệu cấp cứu: gọi 115.
        </p>
        <Button type="link" onClick={onBook}>Đặt thủ công nếu AI không đáp ứng được</Button>
      </div>
    </div>
  )
}
