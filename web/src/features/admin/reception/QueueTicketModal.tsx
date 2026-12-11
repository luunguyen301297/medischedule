import { PrinterOutlined } from '@ant-design/icons'
import { useQuery } from '@tanstack/react-query'
import { Button, Modal, Tag } from 'antd'
import dayjs from 'dayjs'
import { contentApi, withDefaults } from '@/features/landing'
import { CHANNEL_LABEL, type AppointmentChannel, type AppointmentRow } from '../booking/api'
import type { DoctorQueueCard, QueueItem } from './api'

export interface QueueTicketData {
  queueNumber: number | null
  bookingCode?: string | null
  patientCode?: string | null
  patientName: string
  phone?: string | null
  doctorName?: string | null
  specialtyName?: string | null
  roomName?: string | null
  workShiftName?: string | null
  visitDate?: string | null
  checkedInAt?: string | null
  channel?: AppointmentChannel | null
  symptoms?: string | null
}

/** Chuyển dòng lịch hẹn thành dữ liệu in phiếu STT tiếp đón. */
export function ticketFromAppointment(a: AppointmentRow): QueueTicketData {
  return {
    queueNumber: a.queueNumber,
    bookingCode: a.bookingCode,
    patientCode: a.patientCode,
    patientName: a.patientName,
    phone: a.phone,
    doctorName: a.doctorName,
    specialtyName: a.specialtyName,
    roomName: a.roomName,
    workShiftName: a.workShiftName,
    visitDate: a.visitDate,
    checkedInAt: a.checkedInAt,
    channel: a.channel,
    symptoms: a.symptoms,
  }
}

/** Chuyển lượt chờ trong hàng đợi bác sĩ thành dữ liệu in phiếu STT tiếp đón. */
export function ticketFromQueueItem(card: DoctorQueueCard, item: QueueItem): QueueTicketData {
  return {
    queueNumber: item.queueNumber,
    bookingCode: item.bookingCode,
    patientCode: item.patientCode,
    patientName: item.patientName,
    phone: item.phone,
    doctorName: card.doctorName,
    specialtyName: card.specialtyName,
    roomName: card.roomName,
    workShiftName: card.workShiftName,
    checkedInAt: item.checkedInAt,
    channel: item.channel,
    symptoms: item.symptoms,
  }
}

interface Props {
  ticket: QueueTicketData | null
  onClose: () => void
}

/** Phiếu số thứ tự tiếp đón dùng để xem và in tại quầy lễ tân (khổ nhiệt 80mm / A5). */
export default function QueueTicketModal({ ticket, onClose }: Props) {
  const homepage = useQuery({
    queryKey: ['homepage'],
    queryFn: contentApi.homepage,
    staleTime: 5 * 60_000,
    enabled: !!ticket,
  })
  const clinicName = withDefaults(homepage.data).intro.brandName

  const visitDateText = ticket?.visitDate
    ? dayjs(ticket.visitDate).format('DD/MM/YYYY')
    : dayjs().format('DD/MM/YYYY')
  const checkedInText = ticket?.checkedInAt ? dayjs(ticket.checkedInAt).format('HH:mm DD/MM/YYYY') : '—'

  return (
    <Modal
      title="Phiếu số thứ tự tiếp đón"
      open={!!ticket}
      width={400}
      centered
      rootClassName="ms-ticket-modal"
      onCancel={onClose}
      footer={[
        <Button key="close" onClick={onClose}>
          Đóng
        </Button>,
        <Button
          key="print"
          type="primary"
          icon={<PrinterOutlined />}
          onClick={() => window.print()}
        >
          In phiếu STT
        </Button>,
      ]}
      destroyOnClose
    >
      {ticket && (
        <div className="ms-ticket-paper">
          <div className="ms-ticket-clinic">{clinicName}</div>
          <div className="ms-ticket-heading">PHIẾU SỐ THỨ TỰ KHÁM BỆNH</div>

          <div className="ms-ticket-stt-box">
            <span className="ms-ticket-stt-label">Số thứ tự</span>
            <strong className="ms-ticket-stt-value">#{ticket.queueNumber ?? '—'}</strong>
          </div>

          <dl className="ms-ticket-rows">
            <div>
              <dt>Bệnh nhân</dt>
              <dd>
                <b>{ticket.patientName}</b>
                {ticket.patientCode ? ` (${ticket.patientCode})` : ''}
              </dd>
            </div>
            {ticket.bookingCode && (
              <div>
                <dt>Mã lịch hẹn</dt>
                <dd>{ticket.bookingCode}</dd>
              </div>
            )}
            {ticket.phone && (
              <div>
                <dt>Điện thoại</dt>
                <dd>{ticket.phone}</dd>
              </div>
            )}
            <div>
              <dt>Chuyên khoa</dt>
              <dd>{ticket.specialtyName ?? '—'}</dd>
            </div>
            <div>
              <dt>Bác sĩ</dt>
              <dd>{ticket.doctorName ?? '—'}</dd>
            </div>
            <div>
              <dt>Phòng khám</dt>
              <dd>
                <b>{ticket.roomName ? `Phòng ${ticket.roomName}` : 'Theo điều phối quầy'}</b>
              </dd>
            </div>
            <div>
              <dt>Ngày / Ca</dt>
              <dd>{[visitDateText, ticket.workShiftName].filter(Boolean).join(' · ')}</dd>
            </div>
            <div>
              <dt>Check-in</dt>
              <dd>{checkedInText}</dd>
            </div>
            {ticket.channel && (
              <div>
                <dt>Tiếp nhận</dt>
                <dd><Tag>{CHANNEL_LABEL[ticket.channel]}</Tag></dd>
              </div>
            )}
            {ticket.symptoms && (
              <div>
                <dt>Triệu chứng</dt>
                <dd>{ticket.symptoms}</dd>
              </div>
            )}
          </dl>

          <p className="ms-ticket-note">
            Quý khách vui lòng ngồi chờ trước cửa phòng khám và theo dõi màn hình gọi số.
          </p>
        </div>
      )}
    </Modal>
  )
}
