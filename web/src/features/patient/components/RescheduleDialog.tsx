import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { App, Form, Modal, Select } from 'antd'
import dayjs from 'dayjs'
import { useEffect } from 'react'
import { bookingApi, contentApi } from '@/features/landing'
import { errorCode, errorMessage } from '@/shared/api/http'
import { APPOINTMENTS_KEY, patientApi, type MyAppointment } from '../api'
import { dayParts, dmy, hhmm, RELATION_LABEL } from '../labels'

/** Đặt được hôm nay → 6 ngày tới, giống form đặt lịch trang chủ. */
const DAYS_AHEAD = 6
/** Lịch đã đổi trạng thái / hết hạn / hết lượt / không còn: tải lại danh sách và đóng hộp (AC-02, AC-03, AC-14). */
const STALE = ['NOT_RESCHEDULABLE', 'RESCHEDULE_TOO_LATE', 'RESCHEDULE_LIMIT', 'APPOINTMENT_NOT_FOUND']

interface Values { date: string; workShiftId: number; specialtyId?: number; doctorUserId?: number }

const hm = (t: string | null | undefined) => (t ? t.slice(0, 5) : '')

/**
 * Đổi lịch (spec patient-reschedule AC-05…AC-14): chọn lại chuyên khoa, bác sĩ (không bắt buộc), ngày, buổi; mặc định là
 * lịch hiện tại. Có bác sĩ thì hệ thống tự xếp giờ trống sớm nhất; không chọn bác sĩ thì phòng khám xếp khi check-in.
 */
export default function RescheduleDialog({ appointment: a, onClose }: { appointment: MyAppointment | null; onClose: () => void }) {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [form] = Form.useForm<Values>()
  const date = Form.useWatch('date', form)
  const workShiftId = Form.useWatch('workShiftId', form)
  const specialtyId = Form.useWatch('specialtyId', form)
  const doctorUserId = Form.useWatch('doctorUserId', form)

  const shiftsQ = useQuery({ queryKey: ['public', 'booking-shifts'], queryFn: bookingApi.shifts, staleTime: 60_000, enabled: !!a })
  const specialtiesQ = useQuery({ queryKey: ['public', 'specialties'], queryFn: contentApi.specialties, enabled: !!a })
  const doctorsQ = useQuery({
    queryKey: ['public', 'booking-doctors', date, workShiftId, specialtyId],
    queryFn: () => bookingApi.doctors(date, workShiftId, specialtyId),
    enabled: !!a && !!date && !!workShiftId,
  })

  // Mở hộp: điền sẵn theo lịch hiện tại (AC-05)
  useEffect(() => {
    if (!a) return
    const today = dayjs().format('YYYY-MM-DD')
    form.setFieldsValue({
      date: a.visitDate < today ? today : a.visitDate,
      workShiftId: a.workShiftId ?? undefined,
      specialtyId: a.specialtyId ?? undefined,
      doctorUserId: a.doctorUserId ?? undefined,
    })
  }, [a, form])

  // Bác sĩ đang chọn không có trong danh sách của ngày / buổi / chuyên khoa này (không trực hoặc đã kín): KHÔNG tự bỏ
  // chọn (sẽ lặng lẽ thành lịch chưa xếp bác sĩ) — cảnh báo và khóa nút xác nhận tới khi bệnh nhân chọn rõ.
  const doctorPending = doctorUserId != null && (doctorsQ.isLoading || doctorsQ.isFetching)
  const doctorMissing = doctorUserId != null && !doctorPending && !!doctorsQ.data
    && !doctorsQ.data.some((d) => d.userId === doctorUserId)
  const missingName = a && doctorUserId === a.doctorUserId && a.doctorName ? a.doctorName : 'Bác sĩ đã chọn'

  const save = useMutation({
    mutationFn: (v: Values) => patientApi.reschedule(a!.id, v),
    onSuccess: (r) => {
      const when = `${dayParts(r.visitDate).weekday} ${dmy(r.visitDate)} · buổi ${r.workShiftName?.toLowerCase() ?? ''}`
      message.success(r.startAt
        ? `Đã đổi lịch ${r.bookingCode}: ${when} lúc ${hhmm(r.startAt)}, ${r.doctorName}`
        : `Đã đổi lịch ${r.bookingCode}: ${when}, phòng khám xếp bác sĩ khi bạn check-in`, 6)
      qc.invalidateQueries({ queryKey: APPOINTMENTS_KEY })
      onClose()
    },
    onError: (e) => {
      message.error(errorMessage(e))
      if (STALE.includes(errorCode(e) ?? '')) {
        qc.invalidateQueries({ queryKey: APPOINTMENTS_KEY })
        onClose()
      }
    },
  })

  const days = Array.from({ length: DAYS_AHEAD + 1 }, (_, i) => dayjs().add(i, 'day'))
  const doctorOptions: { value: number; label: string; disabled?: boolean }[] = (doctorsQ.data ?? []).map((d) => ({
    value: d.userId,
    label: d.specialtyName ? `${d.fullName} · ${d.specialtyName}` : d.fullName,
  }))
  // Bác sĩ của lịch hiện tại vẫn hiện tên trong ô dù không có trong danh sách (để cảnh báo, không hiện số id)
  if (a?.doctorUserId != null && a.doctorName && !doctorOptions.some((o) => o.value === a.doctorUserId)) {
    doctorOptions.push({ value: a.doctorUserId, label: a.doctorName, disabled: true })
  }

  return (
    <Modal
      open={!!a}
      title="Đổi lịch hẹn"
      okText="Xác nhận đổi"
      cancelText="Giữ lịch cũ"
      okButtonProps={{ loading: save.isPending, size: 'large', disabled: doctorMissing || doctorPending }}
      cancelButtonProps={{ size: 'large' }}
      onOk={() => form.submit()}
      onCancel={onClose}
      afterClose={() => form.resetFields()}
      destroyOnClose
    >
      {a && (
        <div className="pt-current" aria-label="Lịch hiện tại">
          <div className="pt-muted pt-small">Lịch hiện tại · <b className="pt-code">{a.bookingCode}</b></div>
          <div className="pt-strong">
            {dmy(a.visitDate)} · Buổi {a.workShiftName?.toLowerCase()}{a.startAt ? ` · ${hhmm(a.startAt)}` : ''}
          </div>
          <div className="pt-muted pt-small">
            {a.doctorName ?? 'Chưa xếp bác sĩ'}{a.specialtyName ? ` · ${a.specialtyName}` : ''}
            {' · '}{a.patientName} ({RELATION_LABEL[a.relation]})
          </div>
        </div>
      )}
      <Form form={form} layout="vertical" size="large" requiredMark={false} onFinish={(v) => save.mutate(v)}>
        <Form.Item name="specialtyId" label="Chuyên khoa">
          <Select
            allowClear
            placeholder="Tất cả chuyên khoa"
            loading={specialtiesQ.isLoading}
            options={(specialtiesQ.data ?? []).map((s) => ({ value: s.id, label: s.name }))}
          />
        </Form.Item>
        <Form.Item name="date" label="Ngày khám" rules={[{ required: true, message: 'Chọn ngày khám' }]}>
          <Select
            options={days.map((d) => {
              const p = dayParts(d.format('YYYY-MM-DD'))
              return { value: d.format('YYYY-MM-DD'), label: `${p.weekday}, ${d.format('DD/MM/YYYY')}` }
            })}
          />
        </Form.Item>
        <Form.Item name="workShiftId" label="Buổi khám" rules={[{ required: true, message: 'Chọn buổi khám' }]}>
          <Select
            loading={shiftsQ.isLoading}
            options={(shiftsQ.data ?? []).map((s) => ({
              value: s.id,
              label: `${s.name} (${hm(s.startTime)} – ${hm(s.endTime)})`,
            }))}
          />
        </Form.Item>
        <Form.Item
          name="doctorUserId"
          label="Bác sĩ"
          validateStatus={doctorMissing ? 'warning' : undefined}
          help={doctorMissing
            ? `${missingName} không khám hoặc đã kín buổi này — chọn bác sĩ khác hoặc bỏ chọn để phòng khám xếp.`
            : undefined}
          extra="Không chọn: phòng khám xếp bác sĩ khi bạn check-in. Chọn bác sĩ: hệ thống xếp giờ trống sớm nhất."
        >
          <Select
            allowClear
            placeholder="Để phòng khám sắp xếp"
            loading={doctorsQ.isLoading}
            options={doctorOptions}
            notFoundContent={doctorsQ.isError ? 'Không tải được danh sách bác sĩ' : 'Chưa có bác sĩ trực buổi này'}
          />
        </Form.Item>
      </Form>
    </Modal>
  )
}
