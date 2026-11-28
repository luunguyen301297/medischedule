import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Alert, App, Button, Empty, Form, Input, Modal, Radio, Select, Spin } from 'antd'
import dayjs from 'dayjs'
import { useEffect, useState } from 'react'
import { errorCode, errorMessage } from '@/shared/api/http'
import { receptionApi } from '../booking/api'
import { receptionDeskApi, type StaffDoctorRequestRow } from './api'

const DAYS_AHEAD = 6
const WEEKDAY = ['CN', 'T2', 'T3', 'T4', 'T5', 'T6', 'T7']
const hm = (t: string) => t.slice(0, 5)
const normalizeName = (s?: string | null) => (s ?? '').normalize('NFC').trim().replace(/\s+/g, ' ').toLocaleLowerCase('vi')

interface FormValues {
  date?: string
  workShiftId?: number
  doctorUserId?: number
  startTime?: string
  fullName?: string
  dateOfBirth?: string
  gender?: string
}

interface Props {
  request: StaffDoctorRequestRow | null
  onClose: () => void
}

/**
 * Hộp thoại Xếp lịch từ yêu cầu đặt bác sĩ (AC-22, AC-23): điền mặc định ngày/buổi/bác sĩ khách chọn nhưng cho phép
 * đổi ngày/buổi/bác sĩ khác theo thỏa thuận điện thoại, chọn đúng hồ sơ SĐT hoặc tạo hồ sơ mới độc lập.
 */
export default function ScheduleRequestDialog({ request, onClose }: Props) {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [form] = Form.useForm<FormValues>()
  const [selectedProfile, setSelectedProfile] = useState<number | 'NEW'>('NEW')
  const open = !!request

  const date = Form.useWatch('date', form)
  const workShiftId = Form.useWatch('workShiftId', form)
  const doctorUserId = Form.useWatch('doctorUserId', form)

  const today = dayjs().startOf('day')
  const todayStr = today.format('YYYY-MM-DD')
  const days = Array.from({ length: DAYS_AHEAD + 1 }, (_, i) => today.add(i, 'day'))

  const shifts = useQuery({ queryKey: ['reception', 'shifts'], queryFn: receptionApi.shifts, enabled: open, staleTime: 60_000 })
  const doctors = useQuery({
    queryKey: ['reception', 'doctors-on-shift', date, workShiftId],
    queryFn: () => receptionApi.doctorsOnShift(date!, workShiftId!),
    enabled: open && !!date && !!workShiftId,
  })
  const isPickedDoctorOnShift = !!doctorUserId && !!doctors.data?.some((d) => d.userId === doctorUserId)
  const slots = useQuery({
    queryKey: ['reception', 'slots', date, workShiftId, doctorUserId],
    queryFn: () => receptionApi.slots(date!, workShiftId!, doctorUserId!),
    enabled: open && !!date && !!workShiftId && isPickedDoctorOnShift,
    retry: false,
  })
  const patients = useQuery({
    queryKey: ['reception', 'patients', request?.phone],
    queryFn: () => receptionApi.patients(request!.phone),
    enabled: open && !!request?.phone,
  })

  useEffect(() => {
    if (!request) return
    const validDate = request.requestedDate >= todayStr && request.requestedDate <= today.add(DAYS_AHEAD, 'day').format('YYYY-MM-DD')
      ? request.requestedDate
      : todayStr
    form.setFieldsValue({
      date: validDate,
      workShiftId: request.workShiftId,
      doctorUserId: request.doctorUserId,
      startTime: undefined,
      fullName: request.fullName,
      dateOfBirth: undefined,
      gender: undefined,
    })
    setSelectedProfile('NEW')
  }, [request, form, todayStr])

  useEffect(() => {
    if (!request || !patients.data?.length) return
    const exact = patients.data.find((p) => normalizeName(p.fullName) === normalizeName(request.fullName))
    if (exact) {
      setSelectedProfile(exact.id)
      form.setFieldValue('fullName', exact.fullName)
    }
  }, [patients.data, request, form])

  const requestedDoctorOnShift = !!doctors.data?.some((d) => d.userId === request?.doctorUserId)
  const pastRequestedDate = !!request && request.requestedDate < todayStr
  const doctorOptions = [
    ...(request && doctorUserId === request.doctorUserId && (!doctors.data || !requestedDoctorOnShift)
      ? [{
          value: request.doctorUserId,
          label: doctors.data ? `${request.doctorName} (chưa phân ca buổi này)` : request.doctorName,
        }]
      : []),
    ...(doctors.data ?? []).map((d) => ({
      value: d.userId,
      label: d.specialtyName ? `${d.fullName} — ${d.specialtyName}` : d.fullName,
    })),
  ]

  const scheduleMut = useMutation({
    mutationFn: (v: FormValues) =>
      receptionDeskApi.scheduleDoctorRequest(request!.id, {
        date: v.date!,
        workShiftId: v.workShiftId!,
        doctorUserId: v.doctorUserId!,
        startTime: hm(v.startTime!),
        phone: request!.phone,
        patientId: selectedProfile === 'NEW' ? undefined : selectedProfile,
        newPatient: selectedProfile === 'NEW'
          ? { fullName: v.fullName!.trim(), dateOfBirth: v.dateOfBirth || null, gender: v.gender || null }
          : undefined,
      }),
    onSuccess: (r) => {
      message.success(`Đã xếp lịch ${r.bookingCode ?? ''} thành công cho ${r.fullName}`)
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

  const handleClose = () => {
    form.resetFields()
    setSelectedProfile('NEW')
    onClose()
  }

  return (
    <Modal
      title={request ? `Xếp lịch từ yêu cầu · ${request.fullName}` : 'Xếp lịch'}
      open={open}
      width={720}
      centered
      rootClassName="booking-modal"
      onCancel={handleClose}
      destroyOnClose
      footer={
        <div className="booking-footer">
          <span className="booking-footer-summary">Tạo lịch hẹn chỉ định bác sĩ (Đã đặt) & đóng yêu cầu</span>
          <Button onClick={handleClose}>Đóng</Button>
          <Button type="primary" loading={scheduleMut.isPending} onClick={() => form.submit()}>
            Xác nhận xếp lịch
          </Button>
        </div>
      }
    >
      {request && (
        <Form
          form={form}
          layout="vertical"
          requiredMark={false}
          onValuesChange={(c) => {
            if ('date' in c || 'workShiftId' in c) {
              form.setFieldsValue({ doctorUserId: undefined, startTime: undefined })
            }
            if ('doctorUserId' in c) form.setFieldValue('startTime', undefined)
          }}
          onFinish={(v) => scheduleMut.mutate(v)}
        >
          <div className="rcp-summary-box">
            <div>
              <b>Yêu cầu gốc:</b> {request.doctorName}{request.specialtyName ? ` (${request.specialtyName})` : ''} · Buổi {request.workShiftName} ({request.workShiftStart}–{request.workShiftEnd}) · {dayjs(request.requestedDate).format('DD/MM/YYYY')}
            </div>
            <div><b>Khách:</b> {request.fullName} · {request.phone}</div>
            {request.symptoms && <div><b>Triệu chứng:</b> {request.symptoms}</div>}
          </div>

          {pastRequestedDate && (
            <Alert
              type="warning"
              showIcon
              className="rcp-alert-gap"
              message={`Ngày khách mong muốn (${dayjs(request.requestedDate).format('DD/MM/YYYY')}) đã qua — hãy chọn ngày mới bên dưới (nếu khách đồng ý) hoặc đóng và Từ chối yêu cầu.`}
            />
          )}

          {!doctors.isFetching && doctors.data && !requestedDoctorOnShift && date === request.requestedDate && workShiftId === request.workShiftId && (
            <Alert
              type="warning"
              showIcon
              className="rcp-alert-gap"
              message={`${request.doctorName} hiện chưa được phân ca vào buổi này. Bạn có thể chọn bác sĩ khác đang trực hoặc đổi ngày/buổi nếu khách đồng ý.`}
            />
          )}

          <section className="booking-section">
            <h3>Chọn ngày, buổi, bác sĩ và ô giờ</h3>
            <Form.Item name="date" rules={[{ required: true, message: 'Chọn ngày khám' }]}>
              <Radio.Group
                id="req-date"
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
                id="req-shift"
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

            <Form.Item
              name="doctorUserId"
              label="Bác sĩ trực buổi đã chọn"
              rules={[
                { required: true, message: 'Chọn bác sĩ trực' },
                {
                  validator: async (_, val) => {
                    if (val && doctors.data && !doctors.data.some((d) => d.userId === val)) {
                      throw new Error('Bác sĩ này chưa được phân ca buổi đã chọn, hãy chọn bác sĩ khác hoặc đổi ngày/buổi')
                    }
                  },
                },
              ]}
            >
              <Select
                id="req-doctor"
                showSearch
                optionFilterProp="label"
                loading={doctors.isFetching}
                placeholder="Chọn bác sĩ trực"
                notFoundContent={doctors.isFetching ? <Spin size="small" /> : 'Không có bác sĩ trực buổi này'}
                options={doctorOptions}
              />
            </Form.Item>

            {isPickedDoctorOnShift && (
              <Form.Item
                name="startTime"
                label={slots.data ? `Giờ khám · ${slots.data.slotMinutes} phút/lượt${slots.data.roomName ? ` · Phòng ${slots.data.roomName}` : ''}` : 'Giờ khám'}
                rules={[{ required: true, message: 'Chọn một ô giờ trống' }]}
              >
                {slots.isFetching ? (
                  <div className="booking-loading"><Spin size="small" /></div>
                ) : slots.isError ? (
                  <Alert type="warning" showIcon message={errorMessage(slots.error)} />
                ) : slots.data?.slots.length ? (
                  <Radio.Group
                    id="req-slot"
                    optionType="button"
                    className="booking-chips booking-slots"
                    options={slots.data.slots.map((s) => ({ value: s.time, label: hm(s.time), disabled: !s.available }))}
                  />
                ) : (
                  <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Không còn giờ trống trong buổi này" />
                )}
              </Form.Item>
            )}
          </section>

          <section className="booking-section">
            <h3>Hồ sơ bệnh nhân ({request.phone})</h3>
            {patients.isFetching ? (
              <div className="booking-loading"><Spin size="small" /></div>
            ) : !!patients.data?.length && (
              <div className="booking-existing">
                <div className="booking-hint">Chọn đúng hồ sơ người đi khám hoặc tạo hồ sơ mới:</div>
                <Radio.Group
                  id="req-patient-pick"
                  className="booking-patients"
                  value={selectedProfile}
                  onChange={(e) => {
                    const v = e.target.value as number | 'NEW'
                    setSelectedProfile(v)
                    if (v === 'NEW') {
                      form.setFieldValue('fullName', request.fullName)
                    } else {
                      const p = patients.data?.find((x) => x.id === v)
                      if (p) form.setFieldValue('fullName', p.fullName)
                    }
                  }}
                  options={[
                    ...patients.data.map((p) => ({
                      value: p.id,
                      label: (
                        <span className="booking-patient">
                          <b>{p.fullName}</b>
                          <span>{[p.patientCode, p.dateOfBirth && dayjs(p.dateOfBirth).format('DD/MM/YYYY'), p.gender].filter(Boolean).join(' · ')}</span>
                        </span>
                      ),
                    })),
                    {
                      value: 'NEW' as const,
                      label: (
                        <span className="booking-patient">
                          <b>Người khác — tạo hồ sơ mới</b>
                          <span>Tạo mã bệnh nhân mới mà không ghi đè hồ sơ cũ</span>
                        </span>
                      ),
                    },
                  ]}
                />
              </div>
            )}

            {selectedProfile === 'NEW' && (
              <div className="rcp-form-grid-3">
                <Form.Item
                  name="fullName"
                  label="Họ và tên người khám"
                  rules={[{ required: true, whitespace: true, message: 'Nhập họ tên' }, { max: 120 }]}
                >
                  <Input id="req-fullName" maxLength={120} />
                </Form.Item>
                <Form.Item name="dateOfBirth" label="Ngày sinh">
                  <Input id="req-dob" type="date" />
                </Form.Item>
                <Form.Item name="gender" label="Giới tính">
                  <Select id="req-gender" allowClear options={['Nam', 'Nữ', 'Khác'].map((g) => ({ value: g, label: g }))} />
                </Form.Item>
              </div>
            )}
          </section>
        </Form>
      )}
    </Modal>
  )
}
