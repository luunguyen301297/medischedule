import { useQuery } from '@tanstack/react-query'
import { Modal } from 'antd'
import { contentApi, DEFAULT_HOMEPAGE } from '../api'
import BookingWidget, { type Booker } from './BookingWidget'
import '../landing.css'

/** Form đặt lịch trang chủ trong hộp thoại: bệnh nhân đặt từ khu /me/* (nút nổi "Đặt lịch khám"). */
export default function BookingDialog({ open, onClose, booker, prefillDate }: {
  open: boolean; onClose: () => void; booker: Booker
  /** Ngày chọn sẵn (YYYY-MM-DD), vd. từ thông báo nhắc tái khám */
  prefillDate?: string
}) {
  const { data = DEFAULT_HOMEPAGE } = useQuery({ queryKey: ['homepage'], queryFn: contentApi.homepage, staleTime: 60_000 })
  const specialties = useQuery({ queryKey: ['public', 'specialties'], queryFn: contentApi.specialties, enabled: open })
  return (
    <Modal open={open} onCancel={onClose} footer={null} width={600} centered destroyOnClose className="booking-modal">
      <BookingWidget
        specialties={specialties.data}
        loadFailed={specialties.isError && !specialties.data}
        note={data.booking.note}
        booker={booker}
        prefillDate={prefillDate}
      />
    </Modal>
  )
}
