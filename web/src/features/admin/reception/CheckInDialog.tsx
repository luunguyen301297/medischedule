import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Alert, App, Button, Empty, Form, Modal, Select, Spin, Tag } from 'antd'
import dayjs from 'dayjs'
import { useEffect, useMemo } from 'react'
import { errorMessage } from '@/shared/api/http'
import { receptionApi, type AppointmentRow, type AppointmentStatus } from '../booking/api'
import { receptionDeskApi } from './api'
import PatientFormFields, { buildPatientRequest, toPatientFields, type PatientFieldsModel } from './PatientFormFields'

interface FormValues extends PatientFieldsModel {
  specialtyId?: number
  doctorUserId?: number
}

const QUEUE_STATUS_META: Record<AppointmentStatus, { label: string; color: string }> = {
  BOOKED: { label: 'Đã đặt', color: 'default' },
  CHECKED_IN: { label: 'Đang chờ', color: 'blue' },
  IN_PROGRESS: { label: 'Đang khám', color: 'processing' },
  DONE: { label: 'Đã khám', color: 'success' },
  NO_SHOW: { label: 'Vắng mặt', color: 'orange' },
  CANCELLED: { label: 'Đã hủy', color: 'default' },
}

interface Props {
  appointment: AppointmentRow | null
  onClose: () => void
  onCheckedIn?: (appointment: AppointmentRow) => void
}

/** Hộp thoại Check-in lịch hẹn hôm nay: chọn bác sĩ theo tải ca & xem hàng đợi đã check-in, cập nhật hồ sơ và cấp STT tiếp theo. */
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
  const activeDoctorUserId = unassigned ? doctorUserId : appointment?.doctorUserId ?? undefined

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
    queryKey: ['reception', 'shift-doctors', appointment?.workShiftId, specialtyId],
    queryFn: () => receptionDeskApi.shiftDoctors(appointment!.workShiftId!, specialtyId),
    enabled: open && unassigned && !!appointment?.workShiftId,
  })

  const shiftQueue = useQuery({
    queryKey: ['reception', 'queue', appointment?.workShiftId],
    queryFn: () => receptionDeskApi.queue(appointment!.workShiftId!),
    enabled: open && !!appointment?.workShiftId,
  })

  const pickedDoctor = useMemo(
    () => doctors.data?.find((d) => d.userId === doctorUserId),
    [doctors.data, doctorUserId],
  )

  const doctorQueueCard = useMemo(
    () => shiftQueue.data?.find((c) => c.doctorUserId === activeDoctorUserId),
    [shiftQueue.data, activeDoctorUserId],
  )

  const checkedInItems = useMemo(() => {
    const items = doctorQueueCard?.items ?? []
    return [...items].sort((a, b) => (a.queueNumber ?? 9999) - (b.queueNumber ?? 9999))
  }, [doctorQueueCard])

  const nextQueueNumber = useMemo(() => {
    const maxQ = checkedInItems.reduce((acc, it) => Math.max(acc, it.queueNumber ?? 0), 0)
    return maxQ + 1
  }, [checkedInItems])

  useEffect(() => {
    form.resetFields()
    if (appointment) {
      form.setFieldsValue({
        specialtyId: appointment.specialtyId ?? undefined,
        doctorUserId: undefined,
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
      width={760}
      centered
      rootClassName="booking-modal"
      onCancel={handleClose}
      destroyOnClose
      footer={
        <div className="booking-footer">
          <span className="booking-footer-summary">
            {appointment?.doctorName
              ? `${appointment.doctorName}${appointment.roomName ? ` · Phòng ${appointment.roomName}` : ''} · Dự kiến STT #${nextQueueNumber}`
              : pickedDoctor
                ? `${pickedDoctor.fullName}${pickedDoctor.roomName ? ` · Phòng ${pickedDoctor.roomName}` : ''} · Dự kiến STT #${nextQueueNumber}`
                : 'Chọn bác sĩ trực ca bên dưới để xem hàng đợi và cấp STT tiếp theo'}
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
              form.setFieldsValue({ doctorUserId: undefined })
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
                <b>Bác sĩ chỉ định:</b> {appointment.doctorName}
                {appointment.specialtyName ? ` (${appointment.specialtyName})` : ''}
                {appointment.roomName ? ` · Phòng ${appointment.roomName}` : ''}
                {appointment.startAt ? ` · Giờ hẹn ${dayjs(appointment.startAt).format('HH:mm')}` : ''}
              </div>
            )}
          </div>

          {unassigned && (
            <section className="booking-section">
              <h3>Chọn bác sĩ trực ca & xem hàng đợi</h3>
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
                    placeholder="Chọn bác sĩ theo tải ca"
                    notFoundContent={doctors.isFetching ? <Spin size="small" /> : 'Không có bác sĩ trực buổi này'}
                    options={doctors.data?.map((d) => {
                      const specPart = d.specialtyName && !specialtyId ? ` (${d.specialtyName})` : ''
                      const roomPart = d.roomName ? ` · ${d.roomName}` : ''
                      const checkedInCount = d.waitingCount + d.inProgressCount + d.doneCount
                      return {
                        value: d.userId,
                        label: `${d.fullName}${specPart}${roomPart} — Đã check-in: ${checkedInCount} (Chờ ${d.waitingCount} · Khám ${d.inProgressCount}) · ${d.activeTotal}/${d.maxPatients}`,
                      }
                    })}
                  />
                </Form.Item>
              </div>

              {pickedDoctor && (pickedDoctor.overloaded || pickedDoctor.endingSoon) && (
                <Alert
                  type="warning"
                  showIcon
                  style={{ marginBottom: 12 }}
                  message={
                    pickedDoctor.overloaded
                      ? `Bác sĩ ${pickedDoctor.fullName} đã đạt hoặc vượt tải ca (${pickedDoctor.activeTotal}/${pickedDoctor.maxPatients} lượt). Bạn vẫn có thể xếp hoặc chọn bác sĩ khác ít chờ hơn.`
                      : `Ca khám của ${pickedDoctor.fullName} chỉ còn khoảng ${pickedDoctor.minutesRemaining} phút.`
                  }
                />
              )}
            </section>
          )}

          {activeDoctorUserId && (
            <section className="booking-section">
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8, flexWrap: 'wrap', marginBottom: 8 }}>
                <h3 style={{ margin: 0 }}>Danh sách đã check-in trong ca của bác sĩ</h3>
                <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                  <Tag color="blue">Đang chờ: {doctorQueueCard?.waitingCount ?? 0}</Tag>
                  <Tag color="processing">Đang khám: {doctorQueueCard?.inProgressCount ?? 0}</Tag>
                  <Tag color="success">Đã khám: {doctorQueueCard?.doneCount ?? 0}</Tag>
                  <Tag color="cyan">STT sẽ cấp: #{nextQueueNumber}</Tag>
                </div>
              </div>

              {shiftQueue.isFetching ? (
                <div className="booking-loading"><Spin size="small" /></div>
              ) : checkedInItems.length === 0 ? (
                <Empty
                  image={Empty.PRESENTED_IMAGE_SIMPLE}
                  description={`Chưa có bệnh nhân nào check-in trong ca này · Bệnh nhân này sẽ nhận STT #${nextQueueNumber}`}
                  style={{ margin: '8px 0' }}
                />
              ) : (
                <div
                  style={{
                    maxHeight: 180,
                    overflowY: 'auto',
                    border: '1px solid var(--ms-border, #e5e7eb)',
                    borderRadius: 8,
                    padding: '6px 10px',
                    background: 'var(--ms-surface-subtle, #f8fafc)',
                  }}
                >
                  {checkedInItems.map((item) => {
                    const meta = QUEUE_STATUS_META[item.status]
                    return (
                      <div
                        key={item.appointmentId}
                        style={{
                          display: 'flex',
                          alignItems: 'center',
                          justifyContent: 'space-between',
                          gap: 8,
                          padding: '5px 0',
                          borderBottom: '1px dashed var(--ms-border, #e5e7eb)',
                          fontSize: 13,
                        }}
                      >
                        <div style={{ display: 'flex', alignItems: 'center', gap: 8, minWidth: 0 }}>
                          <Tag color="geekblue" style={{ margin: 0, fontWeight: 600 }}>
                            #{item.queueNumber ?? '—'}
                          </Tag>
                          <span style={{ fontWeight: 500 }}>{item.patientName}</span>
                          <span style={{ color: 'var(--ms-text-muted, #64748b)' }}>({item.bookingCode})</span>
                        </div>
                        <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexShrink: 0 }}>
                          {item.checkedInAt && (
                            <span style={{ fontSize: 12, color: 'var(--ms-text-muted, #64748b)' }}>
                              {dayjs(item.checkedInAt).format('HH:mm')}
                              {item.status === 'CHECKED_IN' ? ` · chờ ${item.waitedMinutes}p` : ''}
                            </span>
                          )}
                          <Tag color={meta.color} style={{ margin: 0 }}>{meta.label}</Tag>
                        </div>
                      </div>
                    )
                  })}
                </div>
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
