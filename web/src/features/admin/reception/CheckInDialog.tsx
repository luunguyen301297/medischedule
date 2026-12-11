import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Alert, App, Button, Empty, Form, Modal, Radio, Select, Spin } from 'antd'
import dayjs from 'dayjs'
import { useEffect } from 'react'
import { errorCode, errorMessage } from '@/shared/api/http'
import { receptionApi, type AppointmentRow } from '../booking/api'
import { receptionDeskApi } from './api'
import PatientFormFields, { buildPatientRequest, toPatientFields, type PatientFieldsModel } from './PatientFormFields'

interface FormValues extends PatientFieldsModel {
  specialtyId?: number
  doctorUserId?: number
  startTime?: string
}

const hm = (t: string) => t.slice(0, 5)

interface Props {
  appointment: AppointmentRow | null
  onClose: () => void
  onCheckedIn?: (appointment: AppointmentRow) => void
}

/** Hộp thoại Check-in lịch hẹn hôm nay: gán bác sĩ + giờ nếu chưa chỉ định, kiểm tra/cập nhật hồ sơ và cấp STT (AC-04..08, AC-11). */
export default function CheckInDialog({ appointment, onClose, onCheckedIn }: Props) {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [form] = Form.useForm<FormValues>()
  const open = !!appointment
  const unassigned = !!appointment && !appointment.doctorUserId
  // Lịch đặt hộ không SĐT: chưa có hồ sơ, lễ tân nhập thông tin để tạo (hoặc dùng lại hồ sơ cùng SĐT + họ tên)
  const noProfile = !!appointment && appointment.patientId == null

  const specialtyId = Form.useWatch('specialtyId', form)
  const doctorUserId = Form.useWatch('doctorUserId', form)
  const today = dayjs().format('YYYY-MM-DD')

  const patientDetail = useQuery({
    queryKey: ['reception', 'patient-detail', appointment?.patientId],
    queryFn: () => receptionDeskApi.getPatient(appointment!.patientId!),
    enabled: open && !!appointment?.patientId,
  })

  const specialties = useQuery({
    queryKey: ['reception', 'specialties'],
    queryFn: receptionApi.specialties,
    enabled: open && unassigned,
    staleTime: 60_000,
  })

  const doctors = useQuery({
    queryKey: ['reception', 'doctors-on-shift', today, appointment?.workShiftId, specialtyId],
    queryFn: () => receptionApi.doctorsOnShift(today, appointment!.workShiftId!, specialtyId),
    enabled: open && unassigned && !!appointment?.workShiftId,
  })

  const slots = useQuery({
    queryKey: ['reception', 'slots-current', today, appointment?.workShiftId, doctorUserId],
    queryFn: () => receptionApi.slots(today, appointment!.workShiftId!, doctorUserId!, true),
    enabled: open && unassigned && !!appointment?.workShiftId && !!doctorUserId,
    retry: false,
  })

  useEffect(() => {
    form.resetFields()
    if (appointment) {
      form.setFieldsValue({
        specialtyId: appointment.specialtyId ?? undefined,
        doctorUserId: undefined,
        startTime: undefined,
        ...(appointment.patientId == null ? { fullName: appointment.patientName, phone: appointment.phone } : {}),
      })
    }
  }, [appointment, form])

  useEffect(() => {
    if (patientDetail.data) {
      form.setFieldsValue(toPatientFields(patientDetail.data))
    }
  }, [patientDetail.data, form])

  const checkIn = useMutation({
    mutationFn: (v: FormValues) =>
      receptionDeskApi.checkIn(appointment!.id, {
        doctorUserId: unassigned ? v.doctorUserId : undefined,
        startTime: unassigned && v.startTime ? hm(v.startTime) : undefined,
        patient: buildPatientRequest(v, noProfile ? appointment!.phone : patientDetail.data!.phone),
      }),
    onSuccess: (a) => {
      message.success(
        `Check-in thành công ${a.patientName} · STT #${a.queueNumber ?? '—'}${a.roomName ? ` · Phòng ${a.roomName}` : ''}`,
      )
      qc.invalidateQueries({ queryKey: ['reception'] })
      handleClose()
      onCheckedIn?.(a)
    },
    onError: (e) => {
      message.error(errorMessage(e))
      if (errorCode(e) === 'SLOT_TAKEN' || errorCode(e) === 'SLOT_INVALID') {
        form.setFieldValue('startTime', undefined)
        slots.refetch()
      }
    },
  })

  const handleClose = () => {
    form.resetFields()
    onClose()
  }

  return (
    <Modal
      title={appointment ? `Check-in tiếp đón · ${appointment.bookingCode}` : 'Check-in'}
      open={open}
      width={720}
      centered
      rootClassName="booking-modal"
      onCancel={handleClose}
      destroyOnClose
      footer={
        <div className="booking-footer">
          <span className="booking-footer-summary">
            {appointment?.doctorName
              ? `${appointment.doctorName}${appointment.roomName ? ` · Phòng ${appointment.roomName}` : ''}`
              : 'Lịch chưa chỉ định bác sĩ — chọn bác sĩ và giờ bên dưới'}
          </span>
          <Button onClick={handleClose}>Đóng</Button>
          <Button
            type="primary"
            loading={checkIn.isPending}
            disabled={!noProfile && (patientDetail.isFetching || patientDetail.isError || !patientDetail.data)}
            onClick={() => form.submit()}
          >
            Xác nhận Check-in & Cấp STT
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
            if ('specialtyId' in changed) {
              form.setFieldsValue({ doctorUserId: undefined, startTime: undefined })
            }
            if ('doctorUserId' in changed) {
              form.setFieldValue('startTime', undefined)
            }
          }}
          onFinish={(v) => checkIn.mutate(v)}
        >
          <div className="rcp-summary-box">
            <div>
              <b>Buổi khám:</b> {appointment.workShiftName ?? '—'} ({appointment.workShiftStart ?? ''}–{appointment.workShiftEnd ?? ''}) · {dayjs(appointment.visitDate).format('DD/MM/YYYY')}
            </div>
            {appointment.doctorName && (
              <div>
                <b>Bác sĩ & Giờ hẹn:</b> {appointment.doctorName}
                {appointment.specialtyName ? ` (${appointment.specialtyName})` : ''}
                {appointment.roomName ? ` · Phòng ${appointment.roomName}` : ''}
                {appointment.startAt ? ` · ${dayjs(appointment.startAt).format('HH:mm')}` : ''}
              </div>
            )}
          </div>

          {unassigned && (
            <section className="booking-section">
              <h3>Xếp bác sĩ & khung giờ khám</h3>
              <div className="rcp-form-grid-2">
                <Form.Item name="specialtyId" label="Chuyên khoa (có thể đổi nếu khách yêu cầu)">
                  <Select
                    id="checkin-specialty"
                    allowClear
                    showSearch
                    optionFilterProp="label"
                    placeholder="Tất cả chuyên khoa"
                    options={specialties.data?.map((s) => ({ value: s.id, label: s.name }))}
                  />
                </Form.Item>

                <Form.Item
                  name="doctorUserId"
                  label="Bác sĩ đang trực buổi này"
                  rules={[{ required: true, message: 'Chọn bác sĩ khám' }]}
                >
                  <Select
                    id="checkin-doctor"
                    showSearch
                    optionFilterProp="label"
                    loading={doctors.isFetching}
                    placeholder="Chọn bác sĩ"
                    notFoundContent={doctors.isFetching ? <Spin size="small" /> : 'Không có bác sĩ trực buổi này'}
                    options={doctors.data?.map((d) => ({
                      value: d.userId,
                      label: d.specialtyName && !specialtyId ? `${d.fullName} — ${d.specialtyName}` : d.fullName,
                    }))}
                  />
                </Form.Item>
              </div>

              {doctorUserId && (
                <Form.Item
                  name="startTime"
                  label={
                    slots.data
                      ? `Chọn giờ khám · ${slots.data.slotMinutes} phút/lượt${slots.data.roomName ? ` · Phòng ${slots.data.roomName}` : ''}`
                      : 'Chọn giờ khám'
                  }
                  rules={[{ required: true, message: 'Chọn giờ khám trống' }]}
                >
                  {slots.isFetching ? (
                    <div className="booking-loading"><Spin size="small" /></div>
                  ) : slots.isError ? (
                    <Alert type="warning" showIcon message={errorMessage(slots.error)} />
                  ) : slots.data?.slots.length ? (
                    <Radio.Group
                      id="checkin-slot"
                      optionType="button"
                      className="booking-chips booking-slots"
                      options={slots.data.slots.map((s) => ({ value: s.time, label: hm(s.time), disabled: !s.available }))}
                    />
                  ) : (
                    <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Bác sĩ này không còn giờ trống trong buổi" />
                  )}
                </Form.Item>
              )}
            </section>
          )}

          <section className="booking-section">
            <h3>{noProfile ? 'Tạo hồ sơ bệnh nhân' : 'Kiểm tra & bổ sung hồ sơ bệnh nhân'}</h3>
            {noProfile && (
              <Alert
                type="info"
                showIcon
                style={{ marginBottom: 12 }}
                message="Lịch đặt hộ chưa có hồ sơ. Nhập thông tin người khám; trùng SĐT và họ tên với hồ sơ có sẵn thì dùng lại hồ sơ đó."
              />
            )}
            {patientDetail.isFetching ? (
              <div className="booking-loading"><Spin size="small" /></div>
            ) : patientDetail.isError ? (
              <Alert
                type="error"
                showIcon
                message={errorMessage(patientDetail.error)}
                action={<Button size="small" onClick={() => patientDetail.refetch()}>Thử lại</Button>}
              />
            ) : (
              <PatientFormFields form={form} prefix="checkin-pt" />
            )}
          </section>
        </Form>
      )}
    </Modal>
  )
}
