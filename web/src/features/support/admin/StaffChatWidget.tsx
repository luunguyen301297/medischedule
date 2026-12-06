import { MessageOutlined } from '@ant-design/icons'
import { Badge, Button, Drawer } from 'antd'
import { useState } from 'react'
import { useLocation } from 'react-router'
import '../support.css'
import ChatThread from './ChatThread'
import ConversationList from './ConversationList'
import { useStaffUnread } from './useSupportStream'

/**
 * Nút chat nổi trên mọi trang quản trị (trừ trang Chat CSKH): mở khung nhỏ có danh sách rút gọn → chọn hội thoại để
 * đọc / trả lời ngay (AC-21). Dữ liệu và SSE dùng chung với trang Chat CSKH qua cache React Query.
 */
export default function StaffChatWidget() {
  const { pathname } = useLocation()
  const [open, setOpen] = useState(false)
  const [selected, setSelected] = useState<number>()
  const unread = useStaffUnread(true)

  if (pathname.startsWith('/admin/support')) return null

  return (
    <>
      <div className="sc-fab">
        <Badge count={unread} offset={[-4, 4]}>
          <Button
            type="primary"
            shape="circle"
            size="large"
            icon={<MessageOutlined />}
            onClick={() => setOpen(true)}
            aria-label={unread ? `Chat CSKH, ${unread} hội thoại chưa đọc` : 'Chat CSKH'}
          />
        </Badge>
      </div>
      <Drawer
        title="Chat CSKH"
        open={open}
        onClose={() => setOpen(false)}
        width={420}
        className="sc-drawer"
        destroyOnClose
      >
        {selected ? (
          <ChatThread key={selected} conversationId={selected} onBack={() => setSelected(undefined)} />
        ) : (
          <ConversationList onSelect={setSelected} />
        )}
      </Drawer>
    </>
  )
}
