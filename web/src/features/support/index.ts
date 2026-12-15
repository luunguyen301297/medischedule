// Cổng công khai của feature support (chat CSKH). Phần quản trị tải lười để trang chủ (chỉ cần ô chat khách) không kéo
// code khu quản trị vào bundle.
import { lazy } from 'react'

export { default as AiChatWidget } from './AiChatWidget'
export { default as CustomerChatWidget } from './CustomerChatWidget'
export { default as AiAssistant } from './AiAssistant'
export { useStaffUnread, useSupportStream } from './admin/useSupportStream'
export const SupportPage = lazy(() => import('./admin/SupportPage'))
export const StaffChatWidget = lazy(() => import('./admin/StaffChatWidget'))
