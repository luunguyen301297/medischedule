import { CloseOutlined, PictureOutlined, PlusOutlined, RobotOutlined } from '@ant-design/icons'
import { useQuery } from '@tanstack/react-query'
import { Alert, App, Button, Descriptions, Form, Input, Select, Tooltip } from 'antd'
import dayjs from 'dayjs'
import 'dayjs/locale/vi'
import { useLayoutEffect, useRef, useState, type ChangeEvent } from 'react'
import { authApi, type UserResponse } from '@/features/auth'
import { bookingApi, vnd } from '@/features/landing'
import { errorCode, errorMessage, fieldErrors, tokenStore } from '@/shared/api/http'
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

/** Mở đầu tin xác nhận đã đặt; server nhận ra lịch đã đặt nhờ cụm này (BOOKED_PREFIX ở AiChatService) */
const BOOKED_PREFIX = 'Đã đặt lịch thành công'
const STOPPED_MESSAGE = 'Đã dừng trả lời'
const START_CHIPS = ['Tôi bị sốt, đau họng 2 ngày nay', 'Hôm nay có bác sĩ nào trực?', 'Tôi muốn đặt lịch khám']

type WebBookingResult = Awaited<ReturnType<typeof bookingApi.guest>>

/** Lỗi có lời nhắn cho khách (từ server); lỗi khác (mất mạng...) thì dùng lời nhắn chung. */
class ChatError extends Error {}

/** `image`: data URL JPEG đã thu nhỏ, chỉ ở tin của khách; chỉ gửi kèm đúng lượt hỏi đó. */
type Turn = {
  role: 'user' | 'assistant'; content: string; image?: string; specialty?: string | null; emergency?: boolean
  doctors?: SuggestedDoctor[]; booking?: BookingDraft | null
  /** Khách bấm "Sửa" (đóng thẻ) hoặc đã đặt xong */
  dismissed?: boolean; booked?: WebBookingResult
}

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
type SuggestedDoctor = {
  userId: number; fullName: string; specialtyName: string; date: string; workShiftId: number; shiftName: string
  start: string; end: string; lastVisit: string | null
}
/** Lịch chờ xác nhận; id do server ánh xạ từ lịch trực, web chỉ gửi lại đúng các id này */
type BookingDraft = {
  date: string; workShiftId: number; shiftName: string; start: string; end: string
  specialtyId: number; specialtyName: string; doctorUserId: number | null; doctorName: string | null
  designationFee: number | null; fullName: string | null; phone: string | null; note: string | null
  /** Có bác sĩ: giờ chọn sẵn trong freeTimes (giờ còn trống); không bác sĩ: giờ khách mong muốn. HH:mm:ss */
  time: string | null; freeTimes: string[]
}
type ChatReply = {
  reply: string; specialty: string | null; emergency: boolean; doctors: SuggestedDoctor[]; booking: BookingDraft | null
}

const dayLabel = (date: string) => dayjs(date).locale('vi').format('dddd DD/MM/YYYY')
const hours = (start: string, end: string) => `${start.slice(0, 5)} – ${end.slice(0, 5)}`

/** Tin xác nhận chèn vào hội thoại (gửi kèm ở các câu sau nên AI biết đã đặt; không có họ tên, SĐT).
 * Server so cụm "DD/MM/YYYY, ca X, khoa Y" để không hiện lại thẻ của lịch đã đặt: đổi mẫu thì sửa cả AiChatService.finish. */
const bookedText = (r: WebBookingResult) => `${BOOKED_PREFIX}. Mã lịch ${r.bookingCode}.\n\n` + [
  r.startAt ? `${r.startAt.slice(11, 16)} ${dayLabel(r.visitDate)}` : dayLabel(r.visitDate),
  r.workShiftName && `ca ${r.workShiftName}`,
  r.specialtyName && `khoa ${r.specialtyName}`,
  r.doctorName ?? 'phòng khám sẽ xếp bác sĩ và giờ khám',
].filter(Boolean).join(', ') + '.'

/** Câu gợi ý theo bước hiện tại của hội thoại; cấp cứu / thẻ xác nhận đang mở thì không gợi ý. */
function nextChips(last: Turn): string[] {
  if (last.role !== 'assistant' || last.emergency || (last.booking && !last.dismissed)) return []
  if (last.booked) return ['Địa chỉ phòng khám ở đâu?', 'Phòng khám làm việc giờ nào?']
  if (last.booking) return ['Tôi muốn đổi giờ khám', 'Tôi muốn đổi ngày khám', 'Tôi muốn đổi bác sĩ']
  if (last.specialty) {
    const items = ['Đặt ca sớm nhất giúp tôi', 'Tôi muốn khám sáng mai', 'Tôi muốn khám chiều mai', 'Để phòng khám xếp bác sĩ']
    return /không( ạ)?\?\s*$/.test(last.content) ? ['Đồng ý, đặt giúp tôi', ...items] : items
  }
  return ['Tôi muốn đặt lịch khám', 'Hôm nay có bác sĩ nào trực?']
}

function Chips({ items, onPick }: { items: string[]; onPick: (text: string) => void }) {
  if (!items.length) return null
  return (
    <div className="ai-chips" role="group" aria-label="Câu gợi ý">
      {items.map((s) => <button key={s} type="button" onClick={() => onPick(s)}>{s}</button>)}
    </div>
  )
}

/**
 * Phần nháp tới hết câu / dòng hoàn chỉnh cuối cùng ('' khi chưa có câu nào xong), để chữ hiện theo câu chứ không giật
 * từng cụm. Chỉ coi là hết câu khi sau dấu là khoảng trắng ("07:30", "100.000đ" không bị cắt); "BS." không hết câu.
 */
function completeSentences(s: string): string {
  let end = 0
  for (const m of s.matchAll(/[.!?…:](?=\s)|\n/g)) {
    if (m[0] === '.' && /(?<!\p{L})(BS|ThS|TS|PGS|GS|TP)$/u.test(s.slice(0, m.index))) continue
    end = m.index + 1
  }
  return s.slice(0, end).trimEnd()
}

/** Thẻ xác nhận đặt lịch: chưa bấm "Xác nhận đặt lịch" thì không tạo lịch. Gọi đúng API của form trang chủ. */
function BookingCard({ draft, patient, symptoms, onDone, onEdit }: {
  draft: BookingDraft; patient?: UserResponse; symptoms: string
  onDone: (r: WebBookingResult) => void; onEdit: () => void
}) {
  const [form] = Form.useForm<{ fullName: string; phone: string; symptoms: string; time?: string }>()
  const [times, setTimes] = useState(() => draft.freeTimes.map((t) => t.slice(0, 5)))
  const time = draft.time?.slice(0, 5)
  /** Không chỉ định bác sĩ thì lịch chưa có giờ: ghi giờ mong muốn vào triệu chứng để lễ tân xếp */
  const wish = !draft.doctorUserId && time ? `Giờ mong muốn: ${time}. ` : ''
  const [sending, setSending] = useState(false)
  const [error, setError] = useState<string | null>(null)
  /** Chặn bấm đúp: validate của Form là bất đồng bộ nên loading chưa kịp khoá nút */
  const inFlight = useRef(false)

  const submit = async (v: { fullName?: string; phone?: string; symptoms?: string; time?: string }) => {
    if (inFlight.current) return
    inFlight.current = true
    setSending(true)
    setError(null)
    const base = {
      date: draft.date, workShiftId: draft.workShiftId, specialtyId: draft.specialtyId,
      doctorUserId: draft.doctorUserId ?? undefined, symptoms: (wish + (v.symptoms ?? '')).trim() || undefined,
      startTime: draft.doctorUserId ? v.time : undefined,
    }
    try {
      onDone(patient
        ? await bookingApi.patient(base)
        : await bookingApi.guest({ ...base, fullName: v.fullName!.trim(), phone: v.phone!.trim() }))
    } catch (e) {
      const fields = fieldErrors(e)
      if (fields) form.setFields(Object.entries(fields).map(([k, m]) => ({ name: k as 'phone', errors: [m] })))
      // Giờ vừa bị đặt / vừa qua: bỏ khỏi danh sách và để khách tự chọn giờ khác
      if (['SLOT_TAKEN', 'SLOT_INVALID'].includes(errorCode(e) ?? '')) {
        setTimes((all) => all.filter((t) => t !== v.time))
        form.setFieldValue('time', undefined)
      }
      setError(errorMessage(e))
    } finally {
      inFlight.current = false
      setSending(false)
    }
  }

  return (
    <div className="ai-card">
      <b>Xác nhận đặt lịch khám</b>
      <div className="ai-card-hint">Kiểm tra thông tin rồi bấm "Xác nhận đặt lịch". Chưa bấm thì chưa có lịch.</div>
      {draft.note && <Alert className="ai-alert" type="info" showIcon message={draft.note} />}
      <Descriptions column={1} size="small">
        <Descriptions.Item label="Ngày khám">{dayLabel(draft.date)}</Descriptions.Item>
        <Descriptions.Item label="Buổi">{draft.shiftName} ({hours(draft.start, draft.end)})</Descriptions.Item>
        {wish && <Descriptions.Item label="Giờ mong muốn">{time} (phòng khám sẽ xếp giờ)</Descriptions.Item>}
        <Descriptions.Item label="Chuyên khoa">{draft.specialtyName}</Descriptions.Item>
        <Descriptions.Item label="Bác sĩ">{draft.doctorName ?? 'Phòng khám sắp xếp'}</Descriptions.Item>
        {!!draft.designationFee && (
          <Descriptions.Item label="Phụ phí chỉ định">{vnd(draft.designationFee)}</Descriptions.Item>
        )}
        {patient && <Descriptions.Item label="Người khám">{patient.fullName}</Descriptions.Item>}
        {patient?.phone && <Descriptions.Item label="Số điện thoại">{patient.phone}</Descriptions.Item>}
      </Descriptions>
      <Form
        form={form}
        name="ai-booking"
        layout="vertical"
        requiredMark={false}
        onFinish={submit}
        initialValues={{ fullName: draft.fullName ?? '', phone: draft.phone ?? '', symptoms: symptoms.slice(0, 500 - wish.length), time }}
      >
        {!!draft.freeTimes.length && (
          <Form.Item name="time" label="Giờ khám" rules={[{ required: true, message: 'Chọn giờ khám' }]}>
            <Select
              placeholder="Chọn giờ khám"
              options={times.map((t) => ({ value: t, label: t }))}
              notFoundContent="Hết giờ trống, bấm Sửa để chọn ca khác"
            />
          </Form.Item>
        )}
        {!patient && (
          <>
            <Form.Item name="fullName" label="Họ và tên" rules={[{ required: true, whitespace: true, message: 'Nhập họ và tên' }]}>
              <Input maxLength={120} autoComplete="name" />
            </Form.Item>
            <Form.Item
              name="phone"
              label="Số điện thoại"
              rules={[{ required: true, message: 'Nhập số điện thoại' }, { pattern: /^0\d{9}$/, message: '10 số, bắt đầu bằng 0' }]}
            >
              <Input inputMode="tel" autoComplete="tel" />
            </Form.Item>
          </>
        )}
        <Form.Item name="symptoms" label="Triệu chứng">
          <Input.TextArea maxLength={500 - wish.length} autoSize={{ minRows: 1, maxRows: 3 }} />
        </Form.Item>
        {error && <Alert className="ai-alert" type="error" showIcon message={error} />}
        <div className="ai-card-actions">
          <Button type="primary" htmlType="submit" loading={sending}>Xác nhận đặt lịch</Button>
          <Button onClick={onEdit} disabled={sending}>Sửa</Button>
        </div>
      </Form>
    </div>
  )
}

/**
 * Trạng thái + thao tác một cuộc hội thoại với trợ lý AI, dùng chung khung nổi trang chủ và trang "Trợ lý y tế" của
 * bệnh nhân. Hội thoại chỉ giữ trong bộ nhớ trang (không lưu server), tải lại trang là mất.
 * `active`: khung đang mở; chỉ khi đó mới hỏi /me (khách vãng lai không gọi thừa).
 */
export function useAiChat(active: boolean) {
  const [turns, setTurns] = useState<Turn[]>([])
  const [busy, setBusy] = useState(false)
  const [failed, setFailed] = useState<string | null>(null)
  /** Chữ đã nhận của câu trả lời đang sinh (hiện theo từng câu); null khi không sinh */
  const [draft, setDraft] = useState<string | null>(null)
  /** Ảnh đã chọn, chờ gửi cùng câu hỏi tiếp theo */
  const [photo, setPhoto] = useState<string | null>(null)
  /** Đã đồng ý gửi ảnh trong phiên trang này (AC-12) */
  const consented = useRef(false)
  const profileConsented = useRef(false)
  const profileConsentAsked = useRef(false)
  const [hasPatientContextConsent, setHasPatientContextConsent] = useState(false)
  const fileRef = useRef<HTMLInputElement>(null)
  /** Lượt hỏi đang chạy; null hoặc lượt khác = lượt cũ đã dừng, không được ghi vào hội thoại nữa */
  const running = useRef<AbortController | null>(null)
  const { message, modal } = App.useApp()
  const { data: me } = useQuery({ queryKey: ['me'], queryFn: authApi.me, enabled: active && !!tokenStore.get() })
  const patient = me?.role === 'PATIENT' ? me : undefined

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

  /** Hỏi qua stream: chữ hiện dần (event delta), gợi ý khoa / cấp cứu tới cùng event done. */
  const ask = async (history: Turn[]) => {
    const ctrl = new AbortController()
    running.current = ctrl
    setBusy(true)
    setFailed(null)
    setDraft('')
    try {
      // Server nhận tối đa 1000 ký tự mỗi tin: câu trả lời dài của trợ lý không được làm hỏng lượt hỏi sau
      const messages = history.slice(-HISTORY).map(({ role, content }) => ({ role, content: content.slice(0, 1000) }))
      // Ảnh chỉ đi kèm câu hỏi cuối (cả khi bấm Gửi lại); ảnh ở các lượt trước không gửi lại (AC-14)
      const image = history[history.length - 1]?.image?.split(',')[1]
      // Bệnh nhân đăng nhập: server ưu tiên bác sĩ từng khám
      const token = tokenStore.get()
      const res = await fetch('/api/public/ai/chat/stream', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json', Accept: 'text/event-stream, application/json',
          ...(token && { Authorization: `Bearer ${token}` }),
        },
        body: JSON.stringify({ messages, image, usePatientContext: profileConsented.current }),
        signal: ctrl.signal,
      })
      if (!res.ok || !res.body) {
        // 400 / 429: server trả JSON {code, message} trước khi mở stream
        const err = (await res.json().catch(() => null)) as { message?: string } | null
        // Không có JSON + 5xx: thường là backend chưa chạy (proxy Vite trả lỗi rỗng), không phải AI bận
        throw new ChatError(err?.message ?? (res.status >= 500 ? 'Không kết nối được máy chủ, vui lòng thử lại sau' : BUSY_MESSAGE))
      }
      const out: { reply?: ChatReply; error?: string } = {}
      await readEventStream(res.body, (e) => {
        if (running.current !== ctrl) return
        const data = JSON.parse(e.data)
        if (e.event === 'delta') setDraft((d) => (d ?? '') + (data as { text: string }).text)
        else if (e.event === 'done') out.reply = data as ChatReply
        else if (e.event === 'error') out.error = (data as { message: string }).message
      })
      if (running.current !== ctrl) return
      if (!out.reply) throw new ChatError(out.error ?? 'Mất kết nối khi đang trả lời, vui lòng thử lại')
      const { reply, ...extra } = out.reply
      // Nối vào state hiện tại: đặt lịch xong giữa chừng không bị ghi đè
      setTurns((all) => [...all, { role: 'assistant', content: reply, ...extra }])
    } catch (err) {
      if (running.current !== ctrl) return
      setFailed(err instanceof ChatError ? err.message : 'Không kết nối được trợ lý AI, vui lòng thử lại')
    } finally {
      if (running.current === ctrl) {
        running.current = null
        setBusy(false)
        setDraft(null)
      }
    }
  }

  /** Dừng câu trả lời đang chạy; câu hỏi giữ lại để bấm "Gửi lại" hoặc hỏi câu khác. */
  const stop = () => {
    const ctrl = running.current
    if (!ctrl) return
    running.current = null
    ctrl.abort()
    setBusy(false)
    setDraft(null)
    setFailed(STOPPED_MESSAGE)
  }

  const send = async (text: string) => {
    if (patient && !profileConsentAsked.current) {
      const ok = await modal.confirm({
        title: 'Cho trợ lý AI tham khảo hồ sơ bệnh án của bạn?',
        content: 'Chỉ dùng dị ứng, bệnh nền/lần khám liên quan, thuốc và tóm tắt xét nghiệm của chính bạn trong cuộc trò chuyện này. AI vẫn không chẩn đoán thay bác sĩ.',
        okText: 'Đồng ý',
        cancelText: 'Không dùng hồ sơ',
      })
      profileConsentAsked.current = true
      profileConsented.current = ok
      setHasPatientContextConsent(ok)
    }
    const history: Turn[] = [...turns, { role: 'user', content: text, image: photo ?? undefined }]
    setTurns(history)
    setPhoto(null)
    await ask(history)
  }

  /** Cuộc trò chuyện mới (không gọi khi đang trả lời: câu trả lời tới muộn sẽ nối vào hội thoại mới) */
  const reset = () => {
    setTurns([])
    setFailed(null)
    setPhoto(null)
    profileConsented.current = false
    profileConsentAsked.current = false
    setHasPatientContextConsent(false)
  }

  /** Rút consent: xóa transcript local ngay để context cũ không được gửi lại ở lượt sau. */
  const revokePatientContext = () => reset()

  const patch = (i: number, change: Partial<Turn>) =>
    setTurns((all) => all.map((t, j) => (j === i ? { ...t, ...change } : t)))

  return {
    turns, busy, failed, photo, setPhoto, fileRef, patient, hasPatientContextConsent,
    pickPhoto, ask, send, stop, reset, revokePatientContext, patch,
    shownDraft: completeSentences(draft ?? ''),
  }
}
type AiChat = ReturnType<typeof useAiChat>

type MsgProps = Parameters<typeof MessageBubble>[0]
/** Tin ở trang Trợ lý y tế, kiểu Gemini / ChatGPT: tin khách là bong bóng bên phải, trả lời của AI là chữ thường kèm biểu tượng. */
function PageMessage({ mine, body, status, error }: MsgProps) {
  return (
    <div className={`as-msg ${mine ? 'is-mine' : 'is-ai'}${error ? ' is-error' : ''}`}>
      {!mine && <span className="as-ai-avatar" aria-hidden><RobotOutlined /></span>}
      <div className="as-msg-body">
        {!mine && <span className="sc-sr-only">{AI_LABEL}: </span>}
        <div className="as-text">{body}</div>
        {status && <div className="as-meta">{status}</div>}
      </div>
    </div>
  )
}

/** Danh sách lượt hỏi đáp (bong bóng, gợi ý bác sĩ, thẻ đặt lịch, trạng thái đang trả lời / lỗi). */
export function AiTurns({ chat, onBook, page = false }: { chat: AiChat; onBook: () => void; page?: boolean }) {
  const { turns, busy, failed, shownDraft, patient, send, ask, patch } = chat
  const Msg = page ? PageMessage : MessageBubble
  /** Triệu chứng điền sẵn vào thẻ: câu hỏi dẫn tới lần gợi ý khoa đầu tiên (khách sửa được trước khi đặt) */
  const symptoms = turns[turns.findIndex((t) => t.specialty) - 1]?.content.slice(0, 500) ?? ''
  /** Chỉ thẻ của câu trả lời mới nhất còn bấm được, tránh đặt nhầm lịch cũ */
  const lastReply = turns.reduce((last, t, i) => (t.role === 'assistant' ? i : last), -1)
  const pickDoctor = (d: SuggestedDoctor) =>
    send(`Tôi muốn đặt lịch với bác sĩ ${d.fullName}, ca ${d.shiftName} ngày ${dayjs(d.date).format('DD/MM/YYYY')}`)

  return (
    <>
      {turns.map((t, i) => (
        <div key={i} className="ai-turn">
          {t.image && <img className="ai-photo" src={t.image} alt="Ảnh bạn gửi" />}
          <Msg
            mine={t.role === 'user'}
            first={i === 0 || turns[i - 1].role !== t.role}
            author={t.role === 'assistant' ? AI_LABEL : undefined}
            body={t.content}
            error={!!failed && failed !== STOPPED_MESSAGE && !busy && i === turns.length - 1 && t.role === 'user'}
            status={t.specialty && !t.booked ? (
              <>
                Gợi ý: <b>{t.specialty}</b> ·{' '}
                <button type="button" className="sc-link" onClick={onBook}>Đặt lịch khám</button>
              </>
            ) : undefined}
          />
          <div className="ai-extra">
            {t.emergency && (
              <Alert
                className="ai-alert"
                type="error"
                showIcon
                message="Dấu hiệu cần cấp cứu: hãy gọi 115 hoặc tới cơ sở cấp cứu gần nhất ngay."
              />
            )}
            {!!t.doctors?.length && !t.booked && (
              <ul className="ai-doctors" aria-label="Bác sĩ đề xuất">
                {t.doctors.map((d) => (
                  <li key={d.userId}>
                    <button type="button" onClick={() => pickDoctor(d)} disabled={busy}>
                      <b>{d.fullName}</b> · {d.specialtyName}
                      <span>{d.shiftName} {dayLabel(d.date)} ({hours(d.start, d.end)})</span>
                      {d.lastVisit && <span>Đã khám cho bạn ngày {dayjs(d.lastVisit).format('DD/MM/YYYY')}</span>}
                    </button>
                  </li>
                ))}
              </ul>
            )}
            {t.booking && i === lastReply && !t.dismissed && (
              <BookingCard
                draft={t.booking}
                patient={patient}
                symptoms={symptoms}
                onDone={(booked) => patch(i, { booked, dismissed: true, content: bookedText(booked) })}
                onEdit={() => patch(i, { dismissed: true })}
              />
            )}
            {t.booked && (
              <Alert
                className="ai-alert"
                type="success"
                showIcon
                message={<>Mã lịch: <b>{t.booked.bookingCode}</b></>}
                description={t.booked.phone
                  ? <>Phòng khám sẽ gọi số <b>{t.booked.phone}</b> để xác nhận trong 15 phút.</>
                  : 'Phòng khám sẽ liên hệ với bạn để xác nhận trong 15 phút.'}
              />
            )}
          </div>
        </div>
      ))}
      {shownDraft && <Msg mine={false} author={AI_LABEL} body={shownDraft} status="Đang trả lời…" />}
      {busy && !shownDraft && (page
        ? (
          <div className="as-msg is-ai">
            <span className="as-ai-avatar" aria-hidden><RobotOutlined /></span>
            <span className="as-typing" role="status" aria-label="Trợ lý đang trả lời"><i /><i /><i /></span>
          </div>
        )
        : <ChatNotice>Trợ lý đang trả lời…</ChatNotice>)}
      {failed && !busy && (
        <ChatNotice>
          {failed} ·{' '}
          <button type="button" className="sc-link" onClick={() => void ask(turns)}>Gửi lại</button>
        </ChatNotice>
      )}
      {!busy && !failed && turns.length > 0 && (
        <Chips items={nextChips(turns[turns.length - 1])} onPick={(s) => void send(s)} />
      )}
    </>
  )
}

/** Ô nhập kèm nút gửi ảnh vùng da và ảnh đang chờ gửi. */
export function AiComposer({ chat, id, placeholder }: { chat: AiChat; id: string; placeholder?: string }) {
  const { photo, setPhoto, fileRef, pickPhoto, send, stop, busy } = chat
  return (
    <>
      {photo && (
        <div className="ai-attach">
          <img src={photo} alt="Ảnh sẽ gửi" />
          <span>Ảnh sẽ gửi kèm câu hỏi, không được lưu lại</span>
          <Button type="text" size="small" icon={<CloseOutlined />} onClick={() => setPhoto(null)} aria-label="Bỏ ảnh" />
        </div>
      )}
      <input ref={fileRef} type="file" accept={PHOTO_TYPES.join(',')} hidden onChange={(e) => void pickPhoto(e)} />
      <Composer
        id={id}
        onSend={(text) => void send(text)} // không chờ trả lời xong: ô nhập phải trống ngay khi gửi
        busy={busy}
        onStop={stop}
        placeholder={photo ? 'Mô tả thêm: vị trí, bị bao lâu, ngứa hay đau…' : placeholder ?? 'Mô tả triệu chứng của bạn…'}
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
    </>
  )
}

/** Trợ lý AI nổi ngay trên nút CSKH ở trang chủ (khách vãng lai): gợi ý chuyên khoa từ triệu chứng. */
export default function AiChatWidget() {
  const [open, setOpen] = useState(false)
  const chat = useAiChat(open)
  const bodyRef = useRef<HTMLDivElement>(null)
  useExclusivePanel('ai', open, () => setOpen(false))

  useLayoutEffect(() => {
    const el = bodyRef.current
    if (el) el.scrollTop = el.scrollHeight
  }, [open, chat.turns.length, chat.busy, chat.failed, chat.shownDraft])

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
            {chat.patient && chat.hasPatientContextConsent && (
              <Tooltip title="Ngừng dùng hồ sơ và xóa hội thoại">
                <Button type="text" onClick={chat.revokePatientContext} disabled={chat.busy}>
                  Ngừng dùng hồ sơ
                </Button>
              </Tooltip>
            )}
            {chat.turns.length > 0 && (
              <Tooltip title="Cuộc trò chuyện mới">
                <Button type="text" icon={<PlusOutlined />} onClick={chat.reset} disabled={chat.busy}
                  aria-label="Cuộc trò chuyện mới" />
              </Tooltip>
            )}
            <Button type="text" icon={<CloseOutlined />} onClick={() => setOpen(false)} aria-label="Thu nhỏ trợ lý AI" />
          </header>
          <div className="sc-body" ref={bodyRef} aria-live="polite">
            <MessageBubble
              mine={false}
              author={AI_LABEL}
              body="Xin chào! Bạn hãy mô tả triệu chứng, tôi sẽ gợi ý chuyên khoa phù hợp để đặt lịch."
            />
            <ChatNotice>AI chỉ gợi ý, không thay cho chẩn đoán của bác sĩ.</ChatNotice>
            {chat.turns.length === 0 && !chat.busy && <Chips items={START_CHIPS} onPick={(s) => void chat.send(s)} />}
            <AiTurns chat={chat} onBook={book} />
          </div>
          <AiComposer chat={chat} id="ai-chat-input" />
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
