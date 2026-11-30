import { InfoCircleOutlined, PlusOutlined } from '@ant-design/icons'
import { useQuery } from '@tanstack/react-query'
import { Alert, Button, Empty, Spin, Tabs } from 'antd'
import { useMemo, useState } from 'react'
import { useNavigate } from 'react-router'
import { errorMessage } from '@/shared/api/http'
import { APPOINTMENTS_KEY, patientApi, type AppointmentStatus, type MyAppointment } from '../api'
import { PastRow, UpcomingCard } from '../components/AppointmentCard'
import CancelDialog from '../components/CancelDialog'
import RescheduleDialog from '../components/RescheduleDialog'
import { BOOKING_PATH, RELATION_LABEL } from '../labels'

type TabKey = 'upcoming' | 'past' | 'cancelled'

const TAB_STATUSES: Record<TabKey, AppointmentStatus[]> = {
  upcoming: ['BOOKED', 'CHECKED_IN', 'IN_PROGRESS'],
  past: ['DONE', 'NO_SHOW'],
  cancelled: ['CANCELLED'],
}
const TAB_LABEL: Record<TabKey, string> = { upcoming: 'Sắp tới', past: 'Đã qua', cancelled: 'Đã hủy' }
const EMPTY_TEXT: Record<TabKey, string> = {
  upcoming: 'Chưa có lịch hẹn sắp tới',
  past: 'Chưa có lịch đã qua',
  cancelled: 'Chưa có lịch đã hủy',
}

/** Khóa sắp xếp: ngày khám, rồi giờ hẹn (hoặc đầu buổi khi chưa xếp giờ), rồi id. */
const sortKey = (a: MyAppointment) => `${a.visitDate} ${a.startAt?.slice(11, 16) ?? a.workShiftStart ?? '99:99'} ${String(a.id).padStart(12, '0')}`

/** "Lịch hẹn của tôi" (AC-04…AC-13): bộ chọn người khám, 3 tab, tự hủy. */
export default function MyAppointmentsPage() {
  const navigate = useNavigate()
  // React Query tải lại khi mở trang → lịch vừa đặt ở form trang chủ hiện ngay (AC-13)
  const { data, isLoading, isError, error } = useQuery({ queryKey: APPOINTMENTS_KEY, queryFn: patientApi.appointments })
  const [person, setPerson] = useState<number | 'all'>('all')
  const [tab, setTab] = useState<TabKey>('upcoming')
  const [cancelling, setCancelling] = useState<MyAppointment | null>(null)
  const [rescheduling, setRescheduling] = useState<MyAppointment | null>(null)

  const byTab = useMemo(() => {
    const mine = (data?.items ?? []).filter((a) => person === 'all' || a.patientId === person)
    const pick = (k: TabKey) => mine.filter((a) => TAB_STATUSES[k].includes(a.status))
    const asc = (x: MyAppointment, y: MyAppointment) => sortKey(x).localeCompare(sortKey(y))
    return {
      upcoming: pick('upcoming').sort(asc),
      past: pick('past').sort((x, y) => asc(y, x)),
      cancelled: pick('cancelled').sort((x, y) => asc(y, x)),
    }
  }, [data, person])

  const book = () => navigate(BOOKING_PATH)

  if (isLoading) return <Spin className="pt-center" />
  if (isError || !data) return <Alert type="error" showIcon message={errorMessage(error)} />

  const people = data.people
  const empty = (k: TabKey) => (
    <Empty className="pt-empty" description={EMPTY_TEXT[k]}>
      <Button type="primary" size="large" onClick={book}>Đặt lịch khám</Button>
    </Empty>
  )
  const list = byTab[tab]

  return (
    <div className="pt-page">
      <div className="pt-head">
        <div>
          <h1>Lịch hẹn của tôi</h1>
          <p className="pt-muted">Lịch của bạn, người thân trong tài khoản và người bạn đã đặt hộ.</p>
        </div>
        <Button type="primary" size="large" icon={<PlusOutlined />} onClick={book}>Đặt lịch mới</Button>
      </div>

      {people.length > 1 && (
        <div className="pt-chips" role="group" aria-label="Chọn người khám">
          {[{ id: 'all' as const, label: 'Tất cả hồ sơ' },
            ...people.map((p) => ({ id: p.patientId, label: `${p.fullName} · ${RELATION_LABEL[p.relation]}` }))]
            .map((c) => (
              <button
                key={c.id}
                type="button"
                className={person === c.id ? 'pt-chip on' : 'pt-chip'}
                aria-pressed={person === c.id}
                onClick={() => setPerson(c.id)}
              >
                {c.label}
              </button>
            ))}
        </div>
      )}

      <Tabs
        activeKey={tab}
        onChange={(k) => setTab(k as TabKey)}
        items={(Object.keys(TAB_LABEL) as TabKey[]).map((k) => ({
          key: k,
          label: <span>{TAB_LABEL[k]}<span className="pt-count">{byTab[k].length}</span></span>,
        }))}
      />

      {list.length === 0 ? empty(tab) : tab === 'upcoming' ? (
        <div className="pt-stack">
          {list.map((a, i) => (
            <UpcomingCard key={a.id} a={a} highlight={i === 0} cancelBeforeHours={data.cancelBeforeHours} onCancel={setCancelling}
              onReschedule={setRescheduling} />
          ))}
          <p className="pt-muted pt-small pt-note">
            <InfoCircleOutlined aria-hidden="true" /> Đến quầy lễ tân trước giờ hẹn để check-in và nhận số thứ tự.
          </p>
        </div>
      ) : (
        <section className="pt-card pt-rows">
          {list.map((a) => <PastRow key={a.id} a={a} />)}
        </section>
      )}

      <CancelDialog appointment={cancelling} onClose={() => setCancelling(null)} />
      <RescheduleDialog appointment={rescheduling} onClose={() => setRescheduling(null)} />
    </div>
  )
}
