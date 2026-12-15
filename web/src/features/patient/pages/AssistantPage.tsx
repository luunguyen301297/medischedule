import { useQuery } from '@tanstack/react-query'
import { useNavigate } from 'react-router'
import { authApi } from '@/features/auth'
import { AiAssistant } from '@/features/support'

/** Trang chủ của bệnh nhân đã đăng nhập: "Trợ lý y tế". Bấm "Đặt lịch khám" trong chat → #dat-lich, PatientLayout mở form. */
export default function AssistantPage() {
  const navigate = useNavigate()
  const { data: me } = useQuery({ queryKey: ['me'], queryFn: authApi.me })
  return <AiAssistant fullName={me?.fullName ?? ''} onBook={() => navigate({ hash: 'dat-lich' })} />
}
