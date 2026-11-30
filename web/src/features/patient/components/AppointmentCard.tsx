import { Button } from 'antd'
import { Link } from 'react-router'
import { MAX_RESCHEDULES, type MyAppointment } from '../api'
import { CHANNEL_LABEL, dayParts, dmy, hhmm, money, RELATION_LABEL, STATUS_LABEL } from '../labels'

export function StatusTag({ status }: { status: MyAppointment['status'] }) {
  return <span className={`pt-tag pt-tag-${status.toLowerCase()}`}>{STATUS_LABEL[status]}</span>
}

/** Thẻ lịch tab Sắp tới (AC-07…AC-09, AC-16): thông tin đầy đủ + nút hủy theo hạn server tính. */
export function UpcomingCard({ a, highlight, cancelBeforeHours, onCancel, onReschedule }: {
  a: MyAppointment
  highlight: boolean
  cancelBeforeHours: number
  onCancel: (a: MyAppointment) => void
  onReschedule: (a: MyAppointment) => void
}) {
  const left = MAX_RESCHEDULES - a.rescheduleCount
  const day = dayParts(a.visitDate)
  const assigned = !!a.startAt
  const fee = a.designationFee ?? 0
  return (
    <section className={highlight ? 'pt-card pt-appt is-next' : 'pt-card pt-appt'} aria-label={`Lịch ${a.bookingCode}`}>
      <div className="pt-date" aria-hidden="true">
        <span>{day.weekday}</span>
        <b>{day.day}</b>
        <span>{day.month}</span>
      </div>
      <div className="pt-appt-body">
        <div className="pt-line">
          <StatusTag status={a.status} />
          <span className="pt-muted">Mã lịch <b className="pt-code">{a.bookingCode}</b></span>
          <span className="pt-muted">
            · {CHANNEL_LABEL[a.channel] ?? a.channel}{a.createdAt ? ` ${dmy(a.createdAt)}` : ''}
          </span>
        </div>
        <div>
          <div className="pt-when">
            {dmy(a.visitDate)} · Buổi {a.workShiftName?.toLowerCase()}{assigned ? ` · ${hhmm(a.startAt)}` : ''}
          </div>
          {assigned ? (
            <div className="pt-muted">
              {a.doctorName}{a.designated ? ' (chỉ định)' : ''}
              {a.specialtyName ? ` · ${a.specialtyName}` : ''}
              {a.roomName ? ` · Phòng ${a.roomName}` : ''}
            </div>
          ) : (
            <div className="pt-muted">
              {a.specialtyName ? `${a.specialtyName} · ` : ''}Chưa xếp bác sĩ, phòng khám xếp khi bạn check-in tại quầy
            </div>
          )}
        </div>
        <dl className="pt-kv">
          <div><dt>Người khám</dt><dd>{a.patientName} ({RELATION_LABEL[a.relation]})</dd></div>
          {a.status !== 'BOOKED' && a.queueNumber != null && (
            <div><dt>Số thứ tự</dt><dd>{a.queueNumber}{a.checkedInAt ? ` · check-in ${hhmm(a.checkedInAt)}` : ''}</dd></div>
          )}
          {fee > 0 && <div><dt>Phụ phí chỉ định</dt><dd>{money(fee)}</dd></div>}
          {a.symptoms && <div><dt>Triệu chứng đã khai</dt><dd>{a.symptoms}</dd></div>}
        </dl>
        {a.status === 'BOOKED' && (
          <div className="pt-line">
            <Button size="large" disabled={!a.reschedulable} onClick={() => onReschedule(a)}>Đổi lịch</Button>
            <span className="pt-muted pt-small">
              {left <= 0
                ? `Đã đổi lịch ${MAX_RESCHEDULES} lần, không đổi thêm được. Muốn đổi, vui lòng hủy và đặt lịch mới.`
                : a.reschedulable
                  ? `Còn ${left} lần đổi lịch`
                  : `Chỉ đổi được trước giờ hẹn ${cancelBeforeHours} giờ. Vui lòng gọi phòng khám.`}
            </span>
          </div>
        )}
        {a.status === 'BOOKED' && (
          <div className="pt-line">
            <Button size="large" danger disabled={!a.cancellable} onClick={() => onCancel(a)}>Hủy lịch</Button>
            <span className="pt-muted pt-small">
              {a.cancellable
                ? `Tự hủy được đến ${hhmm(a.cancelDeadline)} ngày ${dmy(a.cancelDeadline)}`
                : `Chỉ hủy được trước giờ hẹn ${cancelBeforeHours} giờ. Vui lòng gọi phòng khám.`}
            </span>
          </div>
        )}
      </div>
    </section>
  )
}

/** Một dòng ở tab Đã qua / Đã hủy (AC-10, AC-11). */
export function PastRow({ a }: { a: MyAppointment }) {
  const assigned = !!a.doctorName
  return (
    <div className="pt-row">
      <div className="pt-row-date">
        <b>{dmy(a.visitDate)}</b>
        <div className="pt-muted pt-small">
          Buổi {a.workShiftName?.toLowerCase()}{a.queueNumber != null ? ` · STT ${a.queueNumber}` : ''}
        </div>
      </div>
      <div className="pt-row-main">
        <div className="pt-strong">
          {assigned ? `${a.doctorName}${a.specialtyName ? ` · ${a.specialtyName}` : ''}` : (a.specialtyName ?? 'Chưa xếp bác sĩ')}
        </div>
        <div className="pt-muted pt-small">
          {a.patientName} ({RELATION_LABEL[a.relation]}) · {a.bookingCode}
        </div>
        {a.status === 'CANCELLED' && (
          <div className="pt-muted pt-small">
            Lý do hủy: {a.cancelReason || 'Không ghi'}{a.cancelledAt ? ` · Hủy ngày ${dmy(a.cancelledAt)}` : ''}
          </div>
        )}
      </div>
      <StatusTag status={a.status} />
      <div className="pt-row-act">
        {a.hasRecord && (
          <Link to={`/me/records/${a.id}`} className="pt-btn-link">Xem hồ sơ khám</Link>
        )}
      </div>
    </div>
  )
}
