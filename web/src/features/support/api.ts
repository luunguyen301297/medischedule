import { http, tokenStore } from '@/shared/api/http'
import { visitorStore } from './visitor'

export type SenderType = 'CUSTOMER' | 'STAFF'
export type ConversationStatus = 'NEW' | 'OPEN' | 'CLOSED'
export type CustomerKind = 'PATIENT' | 'VISITOR'

export const MAX_BODY = 2000

// ---- Phía khách ----

export interface CustomerMessage {
  id: number
  sender: SenderType
  body: string
  createdAt: string
}

export interface CustomerThread {
  /** null khi khách chưa nhắn lần nào */
  conversation: { id: number; status: ConversationStatus; customerUnread: number; staffReplied: boolean } | null
  /** cũ → mới */
  messages: CustomerMessage[]
  hasMore: boolean
}

/** Không đăng nhập thì luôn gửi mã khách vãng lai (TL Action Item 1). */
export const visitorHeaders = (): Record<string, string> =>
  tokenStore.get() ? {} : { 'X-Visitor-Token': visitorStore.get() }

export const customerSupportApi = {
  thread: (before?: number) =>
    http.get<CustomerThread>('/public/support/conversation', { params: { before }, headers: visitorHeaders() })
      .then((r) => r.data),
  send: (body: string) =>
    http.post<CustomerMessage>('/public/support/messages', { body }, { headers: visitorHeaders() }).then((r) => r.data),
  read: () => http.post('/public/support/read', null, { headers: visitorHeaders() }),
}

// ---- Phía nhân viên ----

export interface ConversationSummary {
  id: number
  /** null với khách vãng lai: hiện "Khách #id" */
  customerName: string | null
  customerKind: CustomerKind
  status: ConversationStatus
  assignee: { id: number; fullName: string | null } | null
  lastMessageAt: string | null
  lastMessagePreview: string | null
  staffUnread: number
}

export interface ConversationDetail {
  conversation: ConversationSummary
  customer: { kind: CustomerKind; fullName: string | null; phone: string | null; email: string | null }
}

export interface StaffMessage extends CustomerMessage {
  conversationId: number
  staffId: number | null
  staffName: string | null
}

export interface StaffMessages {
  messages: StaffMessage[]
  hasMore: boolean
}

export interface ConversationEvent {
  conversation: ConversationSummary
  unreadConversations: number
}

export interface Page<T> {
  content: T[]
  totalElements: number
  totalPages: number
  number: number
}

/** Bộ lọc danh sách: ACTIVE = Mới + Đang xử lý (mặc định), MINE = của tôi. */
export type ConversationFilter = 'ACTIVE' | ConversationStatus | 'MINE'

export const STATUS_LABEL: Record<ConversationStatus, string> = { NEW: 'Mới', OPEN: 'Đang xử lý', CLOSED: 'Đã đóng' }

export const customerName = (c: Pick<ConversationSummary, 'id' | 'customerName'>) => c.customerName ?? `Khách #${c.id}`

export const staffSupportApi = {
  list: (filter: ConversationFilter, page = 0, size = 50) =>
    http.get<Page<ConversationSummary>>('/support/conversations', {
      params: {
        status: filter === 'ACTIVE' || filter === 'MINE' ? undefined : filter,
        mine: filter === 'MINE' || undefined,
        page,
        size,
      },
    }).then((r) => r.data),
  detail: (id: number) => http.get<ConversationDetail>(`/support/conversations/${id}`).then((r) => r.data),
  messages: (id: number, before?: number) =>
    http.get<StaffMessages>(`/support/conversations/${id}/messages`, { params: { before } }).then((r) => r.data),
  send: (id: number, body: string) =>
    http.post<StaffMessage>(`/support/conversations/${id}/messages`, { body }).then((r) => r.data),
  read: (id: number) => http.post(`/support/conversations/${id}/read`),
  close: (id: number) => http.post<ConversationSummary>(`/support/conversations/${id}/close`).then((r) => r.data),
  unreadCount: () => http.get<{ conversations: number }>('/support/unread-count').then((r) => r.data),
}

/** Khoá React Query dùng chung giữa trang Chat CSKH, ô chat nổi và stream SSE. */
export const supportKeys = {
  all: ['support'] as const,
  lists: ['support', 'conversations'] as const,
  list: (filter: ConversationFilter, page: number) => ['support', 'conversations', filter, page] as const,
  detail: (id: number) => ['support', 'detail', id] as const,
  messages: (id: number) => ['support', 'messages', id] as const,
  unread: ['support', 'unread'] as const,
}
