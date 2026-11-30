import { useSearchParams } from 'react-router'
import '../support.css'
import ChatThread from './ChatThread'
import ConversationList from './ConversationList'

/** Trang "Chat CSKH" (/admin/support): danh sách hội thoại bên trái, khung chat bên phải; hội thoại đang mở nằm ở ?c=id. */
export default function SupportPage() {
  const [params, setParams] = useSearchParams()
  const selected = Number(params.get('c')) || undefined

  return (
    <div className="admin-page">
      <div className="admin-head">
        <div>
          <h1>Chat CSKH</h1>
          <p>Trả lời khách trên trang chủ. Người trả lời đầu tiên được gán phụ trách; mọi người vẫn trả lời được.</p>
        </div>
      </div>
      <div className="sc-page-grid">
        <ConversationList selectedId={selected} onSelect={(id) => setParams({ c: String(id) }, { replace: true })} />
        {selected ? (
          <ChatThread key={selected} conversationId={selected} />
        ) : (
          <div className="sc-thread"><p className="sc-empty">Chọn một hội thoại để xem và trả lời</p></div>
        )}
      </div>
    </div>
  )
}
