import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect } from 'react'
import { openEventStream } from '@/shared/api/sse'
import {
  staffSupportApi,
  supportKeys,
  type ConversationDetail,
  type ConversationEvent,
  type StaffMessage,
  type StaffMessages,
} from '../api'

/**
 * Một kết nối SSE nhân viên cho cả khu quản trị (gắn ở AdminLayout): cập nhật cache React Query dùng chung, nên trang
 * Chat CSKH và ô chat nổi không mở hai kết nối. Mỗi lần nối (lại) tải lại toàn bộ dữ liệu support để bù tin lỡ (AC-23).
 */
export function useSupportStream(enabled: boolean) {
  const qc = useQueryClient()
  useEffect(() => {
    if (!enabled) return undefined
    return openEventStream('/support/stream', {
      onOpen: () => void qc.invalidateQueries({ queryKey: supportKeys.all }),
      onEvent: (e) => {
        if (e.event === 'message') {
          const m = JSON.parse(e.data) as StaffMessage
          qc.setQueryData<StaffMessages>(supportKeys.messages(m.conversationId), (old) =>
            old && !old.messages.some((x) => x.id === m.id) ? { ...old, messages: [...old.messages, m] } : old)
        } else if (e.event === 'conversation') {
          const ev = JSON.parse(e.data) as ConversationEvent
          qc.setQueryData(supportKeys.unread, { conversations: ev.unreadConversations })
          qc.setQueryData<ConversationDetail>(supportKeys.detail(ev.conversation.id), (old) =>
            old && { ...old, conversation: ev.conversation })
          // Thứ tự / bộ lọc có thể đổi: tải lại các danh sách đang xem
          void qc.invalidateQueries({ queryKey: supportKeys.lists })
        }
      },
    })
  }, [enabled, qc])
}

/** Số hội thoại có tin chưa đọc (menu "Chat CSKH", nút chat nổi — AC-20). */
export function useStaffUnread(enabled: boolean) {
  const { data } = useQuery({ queryKey: supportKeys.unread, queryFn: staffSupportApi.unreadCount, enabled })
  return data?.conversations ?? 0
}
