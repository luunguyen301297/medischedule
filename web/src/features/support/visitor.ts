const KEY = 'ms.supportVisitor'

/** UUID v4; crypto.randomUUID chỉ có trên https / localhost nên tự dựng từ getRandomValues khi thiếu. */
function uuid(): string {
  if (typeof crypto.randomUUID === 'function') return crypto.randomUUID()
  const b = crypto.getRandomValues(new Uint8Array(16))
  b[6] = (b[6] & 0x0f) | 0x40
  b[8] = (b[8] & 0x3f) | 0x80
  const h = Array.from(b, (x) => x.toString(16).padStart(2, '0')).join('')
  return `${h.slice(0, 8)}-${h.slice(8, 12)}-${h.slice(12, 16)}-${h.slice(16, 20)}-${h.slice(20)}`
}

/** Mã khách vãng lai của trình duyệt này (bí mật sở hữu hội thoại, GĐ-01). */
export const visitorStore = {
  /** Đã có mã chưa: chưa có thì chắc chắn chưa có hội thoại, khỏi gọi API. */
  has: () => !!localStorage.getItem(KEY),
  /** Lấy mã, chưa có thì tạo. */
  get: (): string => {
    let t = localStorage.getItem(KEY)
    if (!t) {
      t = uuid()
      localStorage.setItem(KEY, t)
    }
    return t
  },
}
