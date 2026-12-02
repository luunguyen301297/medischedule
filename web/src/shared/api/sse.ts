import { tokenStore } from './http'

export interface SseEvent {
  /** Tên event (dòng `event:`); không có thì là "message". */
  event: string
  /** Nội dung các dòng `data:` nối bằng xuống dòng. */
  data: string
}

export interface SseOptions {
  /** Header thêm cho mỗi lần kết nối (vd. X-Visitor-Token); JWT tự gắn như http.ts. */
  headers?: () => Record<string, string>
  onEvent: (e: SseEvent) => void
  /** Gọi mỗi lần kết nối (lại) thành công: caller tải lại dữ liệu qua REST để bù tin bị lỡ. */
  onOpen?: () => void
}

/** Tách một khối SSE (giữa hai dòng trống) thành event; khối chỉ có comment (`: ping`) thì bỏ qua. */
function parseBlock(block: string): SseEvent | null {
  let event = 'message'
  const data: string[] = []
  for (const line of block.split('\n')) {
    if (!line || line.startsWith(':')) continue
    const i = line.indexOf(':')
    const field = i < 0 ? line : line.slice(0, i)
    let value = i < 0 ? '' : line.slice(i + 1)
    if (value.startsWith(' ')) value = value.slice(1)
    if (field === 'event') event = value
    else if (field === 'data') data.push(value)
  }
  return data.length ? { event, data: data.join('\n') } : null
}

/**
 * Đọc body `text/event-stream` tới hết, gọi `onEvent` cho từng event. `onChunk` chạy mỗi khi nhận byte (kể cả ping),
 * dùng làm watchdog. Dùng chung cho stream sống lâu ({@link openEventStream}) và stream một lần (trả lời trợ lý AI).
 */
export async function readEventStream(
  body: ReadableStream<Uint8Array>,
  onEvent: (e: SseEvent) => void,
  onChunk?: () => void,
): Promise<void> {
  const reader = body.pipeThrough(new TextDecoderStream()).getReader()
  let buf = ''
  for (;;) {
    const { value, done } = await reader.read()
    if (done) break
    onChunk?.()
    buf += value
    // Chuẩn SSE cho phép \r\n hoặc \r; giữ lại \r cuối chunk vì có thể là nửa đầu của \r\n
    const tail = buf.endsWith('\r') ? '\r' : ''
    buf = buf.slice(0, buf.length - tail.length).replace(/\r\n?/g, '\n') + tail
    let idx: number
    while ((idx = buf.indexOf('\n\n')) >= 0) {
      const e = parseBlock(buf.slice(0, idx))
      if (e) onEvent(e)
      buf = buf.slice(idx + 2)
    }
  }
}

const MIN_DELAY = 1_000
const MAX_DELAY = 30_000
/** Server gửi `: ping` mỗi 25 s; im lặng quá mức này thì coi kết nối đã chết (proxy treo / half-open) và nối lại. */
const IDLE_TIMEOUT = 60_000

/**
 * Mở stream `text/event-stream` qua `fetch` (EventSource không gắn được header Authorization). Rớt kết nối thì tự nối
 * lại, chờ 1 s → 2 s → … tối đa 30 s. 401 / 403 thì dừng hẳn; 401 khi đang có JWT thì xử lý như http.ts (về đăng nhập).
 * Trả về hàm đóng stream.
 */
export function openEventStream(path: string, opts: SseOptions): () => void {
  let closed = false
  let ctrl: AbortController | null = null
  let timer: ReturnType<typeof setTimeout> | undefined
  let watchdog: ReturnType<typeof setTimeout> | undefined
  let delay = MIN_DELAY

  /** Đặt lại hẹn giờ im lặng: hết giờ thì abort, vòng đọc ném lỗi và nối lại theo backoff. */
  const kick = (c: AbortController) => {
    clearTimeout(watchdog)
    watchdog = setTimeout(() => c.abort(), IDLE_TIMEOUT)
  }

  const connect = async () => {
    if (closed) return
    const c = new AbortController()
    ctrl = c
    const token = tokenStore.get()
    try {
      // Kèm application/json để backend trả được body lỗi {code, message} khi từ chối
      const headers: Record<string, string> = { Accept: 'text/event-stream, application/json', ...opts.headers?.() }
      if (token) headers.Authorization = `Bearer ${token}`
      // Watchdog bao cả lúc chờ header: proxy treo có thể không trả gì
      kick(c)
      const res = await fetch(`/api${path}`, { headers, signal: c.signal, cache: 'no-store' })
      if (res.status === 401 || res.status === 403) {
        closed = true
        clearTimeout(watchdog)
        const onAuthPage = location.pathname.startsWith('/login') || location.pathname.startsWith('/register')
        if (res.status === 401 && token && !onAuthPage) {
          tokenStore.clear()
          location.href = '/login'
        }
        return
      }
      if (!res.ok || !res.body) throw new Error(`SSE ${res.status}`)
      delay = MIN_DELAY
      opts.onOpen?.()
      // Mọi byte (kể cả comment ping) chứng tỏ kết nối còn sống
      await readEventStream(res.body, opts.onEvent, () => kick(c))
    } catch {
      // Mất mạng / server đóng / watchdog abort: nối lại bên dưới nếu chưa đóng chủ động
    }
    clearTimeout(watchdog)
    c.abort()
    if (!closed) {
      timer = setTimeout(connect, delay)
      delay = Math.min(delay * 2, MAX_DELAY)
    }
  }

  void connect()
  return () => {
    closed = true
    clearTimeout(timer)
    clearTimeout(watchdog)
    ctrl?.abort()
  }
}
