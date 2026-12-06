import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Alert, App, Button, Empty, Form, Modal, Radio, Select, Spin } from 'antd'
import dayjs from 'dayjs'
import { useEffect } from 'react'
import { useDesignationFee, vnd } from '@/features/landing'
import { errorCode, errorMessage } from '@/shared/api/http'
import { receptionApi, type AppointmentRow } from './api'

const DAYS_AHEAD = 6
const WEEKDAY = ['CN', 'T2', 'T3', 'T4', 'T5', 'T6', 'T7']
const hm = (t: string) => t.slice(0, 5)

interface FormValues {
  date?: string
  workShiftId?: number
  specialtyId?: number
  doctorUserId?: number
  startTime?: string
}

interface Props {
  appointment: AppointmentRow | null
  onClose: () => void
}

/**
 * Hộp thoại Lễ tân đổi lịch hẹn hộ khách (trạng thái BOOKED): đổi ngày (7 ngày tới), buổi, chuyên khoa, bác sĩ &
 * khung giờ cụ thể (hoặc bỏ chọn bác sĩ về chờ xếp ca). Không bị chặn mốc 2 giờ hay trần 2 lần của khách.
 */
export default function BookingRescheduleDialog({ appointment, onClose }: Props) {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [form] = Form.useForm<FormValues>()
  const open = !!appointment

  const date = Form.useWatch('date', form)
  const workShiftId = Form.useWatch('workShiftId', form)
  const specialtyId = Form.useWatch('specialtyId', form)
  const doctorUserId = Form.useWatch('doctorUserId', form)
  const startTime = Form.useWatch('startTime', form)

  const today = dayjs().startOf('day')
  const todayStr = today.format('YYYY-MM-DD')
  const maxDateStr = today.add(DAYS_AHEAD, 'day').format('YYYY-MM-DD')
  const days = Array.from({ length: DAYS_AHEAD + 1 }, (_, i) => today.add(i, 'day'))

  const shifts = useQuery({ queryKey: ['reception', 'shifts'], queryFn: receptionApi.shifts, enabled: open, staleTime: 60_000 })
  const specialties = useQuery({
    queryKey: ['reception', 'specialties'],
    queryFn: receptionApi.specialties,
    enabled: open,
    staleTime: 60_000,
  })
  const doctors = useQuery({
    queryKey: ['reception', 'doctors-on-shift', date, workShiftId, specialtyId],
    queryFn: () => receptionApi.doctorsOnShift(date!, workShiftId!, specialtyId),
    enabled: open && !!date && !!workShiftId,
  })
  const isPickedDoctorOnShift = !!doctorUserId && !!doctors.data?.some((d) => d.userId === doctorUserId)
  const slots = useQuery({
    queryKey: ['reception', 'slots', date, workShiftId, doctorUserId],
    queryFn: () => receptionApi.slots(date!, workShiftId!, doctorUserId!),
    enabled: open && !!date && !!workShiftId && isPickedDoctorOnShift,
    retry: false,
  })

  useEffect(() => {
    form.resetFields()
    if (!appointment) return
    const validDate = appointment.visitDate >= todayStr && appointment.visitDate <= maxDateStr
      ? appointment.visitDate
      : todayStr
    form.setFieldsValue({
      date: validDate,
      workShiftId: appointment.workShiftId ?? undefined,
      specialtyId: appointment.specialtyId ?? undefined,
      doctorUserId: appointment.doctorUserId ?? undefined,
      startTime: undefined,
    })
  }, [appointment, form, todayStr, maxDateStr])

  const fee = useDesignationFee(doctors.data?.find((d) => d.userId === doctorUserId)?.specialtyId)
  const shift = shifts.data?.find((s) => s.id === workShiftId)
  const doctorName = doctors.data?.find((d) => d.userId === doctorUserId)?.fullName
  const specialtyName = specialties.data?.find((s) => s.id === specialtyId)?.name
  const dayLabel = date ? dayjs(date).format('DD/MM') : ''

  const summary = !shift
    ? 'Chọn ngày và buổi khám mới'
    : doctorUserId
      ? `${startTime ? hm(startTime) : 'Chưa chọn giờ'} · ${dayLabel} · ${doctorName ?? ''}`
      : `${shift.name} ${dayLabel} · ${specialtyName ?? 'Chưa chọn khoa'} · chờ xếp bác sĩ`

  const handleClose = () => {
    form.resetFields()
    onClose()
  }

  const rescheduleMut = useMutation({
    mutationFn: (v: FormValues) =>
      receptionApi.reschedule(appointment!.id, {
        date: v.date!,
        workShiftId: v.workShiftId!,
        specialtyId: v.doctorUserId ? undefined : v.specialtyId,
        doctorUserId: v.doctorUserId,
        startTime: v.doctorUserId && v.startTime ? hm(v.startTime) : undefined,
      }),
    onSuccess: (a) => {
      const when = a.startAt
        ? dayjs(a.startAt).format('HH:mm DD/MM/YYYY')
        : `${a.workShiftName ? `${a.workShiftName} ` : ''}${dayjs(a.visitDate).format('DD/MM/YYYY')}`
      message.success(`Đã đổi lịch ${a.bookingCode} sang ${when}`)
      qc.invalidateQueries({ queryKey: ['reception'] })
      handleClose()
    },
    onError: (e) => {
      message.error(errorMessage(e))
      if (errorCode(e) === 'SLOT_TAKEN' || errorCode(e) === 'SLOT_INVALID') {
        form.setFieldValue('startTime', undefined)
        slots.refetch()
      }
    },
  })

  const doctorOptions = [
    ...(appointment?.doctorUserId && appointment.doctorName && !doctors.data?.some((d) => d.userId === appointment.doctorUserId)
      ? [{
          value: appointment.doctorUserId,
          disabled: true,
          label: doctors.data
            ? `${appointment.doctorName} (không trực buổi này)`
            : appointment.doctorName,
        }]
      : []),
    ...(doctors.data ?? []).map((d) => ({
      value: d.userId,
      label: d.specialtyName && !specialtyId ? `${d.fullName} — ${d.specialtyName}` : d.fullName,
    })),
  ]

  const invalidDoctorSelected = !!doctorUserId && (doctors.isFetching || !isPickedDoctorOnShift)

  return (
    <Modal
      title={appointment ? `Đổi lịch hẹn · ${appointment.bookingCode}` : 'Đổi lịch hẹn'}
      open={open}
      width={720}
      centered
      rootClassName="booking-modal"
      onCancel={handleClose}
      destroyOnClose
      footer={
        <div className="booking-footer">
          <span className="booking-footer-summary">{summary}</span>
          <Button onClick={handleClose}>Đóng</Button>
          <Button
            type="primary"
            loading={rescheduleMut.isPending}
            disabled={invalidDoctorSelected}
            onClick={() => form.submit()}
          >
            Xác nhận đổi lịch
          </Button>
        </div>
      }
    >
      {appointment && (
        <Form
          form={form}
          layout="vertical"
          requiredMark={false}
          onValuesChange={(changed) => {
            if ('date' in changed || 'workShiftId' in changed || 'specialtyId' in changed) {
              form.setFieldsValue({ doctorUserId: undefined, startTime: undefined })
            }
            if ('doctorUserId' in changed) {
              form.setFieldValue('startTime', undefined)
            }
          }}
          onFinish={(v) => {
            if (invalidDoctorSelected) return
            rescheduleMut.mutate(v)
          }}
        >
          <div className="booking-summary-box">
            <div>
              <b>Bệnh nhân:</b> {appointment.patientName} · {appointment.phone}
            </div>
            <div>
              <b>Lịch hiện tại:</b>{' '}
              {appointment.startAt
                ? `${dayjs(appointment.startAt).format('HH:mm')} `
                : appointment.workShiftName
                  ? `${appointment.workShiftName} `
                  : ''}
              {dayjs(appointment.visitDate).format('DD/MM/YYYY')}
              {appointment.doctorName ? ` · ${appointment.doctorName}` : ' · Chờ xếp bác sĩ'}
              {appointment.specialtyName ? ` (${appointment.specialtyName})` : ''}
            </div>
          </div>

          <section className="booking-section">
            <h3>Thời gian khám mới</h3>
            <Form.Item name="date" rules={[{ required: true, message: 'Chọn ngày khám' }]}>
              <Radio.Group
                id="reschedule-date"
                aria-label="Ngày khám mới"
                optionType="button"
                className="booking-chips booking-days"
                options={days.map((d, i) => ({
                  value: d.format('YYYY-MM-DD'),
                  label: (
                    <span className="booking-chip-2l">
                      <small>{i === 0 ? 'Hôm nay' : WEEKDAY[d.day()]}</small>
                      {d.format('DD/MM')}
                    </span>
                  ),
                }))}
              />
            </Form.Item>

            <Form.Item name="workShiftId" rules={[{ required: true, message: 'Chọn buổi khám' }]}>
              <Radio.Group
                id="reschedule-shift"
                aria-label="Buổi khám mới"
                optionType="button"
                className="booking-chips booking-shifts"
                options={shifts.data?.map((s) => ({
                  value: s.id,
                  label: (
                    <span className="booking-chip-2l">
                      <small>{hm(s.startTime)}–{hm(s.endTime)}</small>
                      {s.name}
                    </span>
                  ),
                }))}
              />
            </Form.Item>

            <div className="booking-form-row booking-form-row-2">
              <Form.Item name="specialtyId" label="Chuyên khoa">
                <Select
                  id="reschedule-specialty"
                  allowClear
                  showSearch
                  optionFilterProp="label"
                  placeholder="Chưa chọn"
                  options={specialties.data?.map((s) => ({ value: s.id, label: s.name }))}
                />
              </Form.Item>
              <Form.Item
                name="doctorUserId"
                label="Bác sĩ khách chỉ định"
                extra={fee > 0 ? `Phụ phí chỉ định: ${vnd(fee)}` : undefined}
              >
                <Select
                  id="reschedule-doctor"
                  allowClear
                  showSearch
                  optionFilterProp="label"
                  disabled={!workShiftId}
                  loading={doctors.isFetching}
                  placeholder={workShiftId ? 'Không chỉ định (chờ xếp)' : 'Chọn buổi trước'}
                  notFoundContent={doctors.isFetching ? <Spin size="small" /> : 'Không có bác sĩ trực buổi này'}
                  options={doctorOptions}
                />
              </Form.Item>
            </div>

            {doctorUserId && !doctors.isFetching && doctors.data && !isPickedDoctorOnShift && (
              <Alert
                type="warning"
                showIcon
                style={{ marginBottom: 12 }}
                message="Bác sĩ hiện tại không trực buổi/ngày vừa chọn. Vui lòng chọn bác sĩ khác hoặc bỏ chọn bác sĩ."
              />
            )}

            {isPickedDoctorOnShift && (
              <Form.Item
                name="startTime"
                label={
                  slots.data
                    ? `Giờ khám mới · ${slots.data.slotMinutes} phút/lượt${slots.data.roomName ? ` · phòng ${slots.data.roomName}` : ''}`
                    : 'Giờ khám mới'
                }
                rules={[{ required: true, message: 'Chọn giờ khám' }]}
              >
                {slots.isFetching ? (
                  <div className="booking-loading"><Spin size="small" /></div>
                ) : slots.isError ? (
                  <Alert type="warning" showIcon message={errorMessage(slots.error)} />
                ) : slots.data?.slots.length ? (
                  <Radio.Group
                    id="reschedule-time"
                    optionType="button"
                    className="booking-chips booking-slots"
                    options={slots.data.slots.map((s) => ({ value: s.time, label: hm(s.time), disabled: !s.available }))}
                  />
                ) : (
                  <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Buổi này không còn giờ trống" />
                )}
              </Form.Item>
            )}
          </section>
        </Form>
      )}
    </Modal>
  )
}
