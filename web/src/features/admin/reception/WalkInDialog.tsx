import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Alert, App, Button, Form, Input, Modal, Radio, Select, Spin } from 'antd'
import dayjs from 'dayjs'
import { useEffect, useRef, useState } from 'react'
import { errorMessage } from '@/shared/api/http'
import { receptionApi, type AppointmentRow } from '../booking/api'
import { receptionDeskApi } from './api'
import PatientFormFields, { buildPatientRequest, toPatientFields, type PatientFieldsModel } from './PatientFormFields'

const PHONE_RE = /^0\d{9}$/
const hm = (t: string) => t.slice(0, 5)

interface FormValues extends PatientFieldsModel {
  workShiftId?: number
  specialtyId?: number
  doctorUserId?: number
  searchPhone?: string
  symptoms?: string
}

export interface WalkInPrefill {
  workShiftId?: number | null
  specialtyId?: number | null
  doctorUserId?: number | null
  phone?: string | null
  patientId?: number | null
  symptoms?: string | null
}

interface Props {
  open: boolean
  onClose: () => void
  onCreated?: (appointment: AppointmentRow) => void
  initial?: WalkInPrefill | null
}

/**
 * Tiếp nhận khách vãng lai (Walk-in): chọn buổi chưa kết thúc → chọn bác sĩ (hiện tải ca + cảnh báo quá tải/cuối ca) →
 * tìm SĐT liệt kê hồ sơ để chọn đúng người hoặc chọn "Người khác — tạo hồ sơ mới" (không tự ghi đè hồ sơ cũ — AC-09..12).
 */
export default function WalkInDialog({ open, onClose, onCreated, initial }: Props) {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [form] = Form.useForm<FormValues>()
  const [selectedProfile, setSelectedProfile] = useState<number | 'NEW'>('NEW')

  const workShiftId = Form.useWatch('workShiftId', form)
  const specialtyId = Form.useWatch('specialtyId', form)
  const doctorUserId = Form.useWatch('doctorUserId', form)
  const searchPhone = Form.useWatch('searchPhone', form)
  const phoneOk = !!searchPhone && PHONE_RE.test(searchPhone)
  const nowHm = dayjs().format('HH:mm')

  const shifts = useQuery({
    queryKey: ['reception', 'shifts'],
    queryFn: receptionApi.shifts,
    enabled: open,
    staleTime: 60_000,
  })
  const specialties = useQuery({
    queryKey: ['reception', 'specialties'],
    queryFn: receptionApi.specialties,
    enabled: open,
    staleTime: 60_000,
  })
  const doctors = useQuery({
    queryKey: ['reception', 'shift-doctors', workShiftId, specialtyId],
    queryFn: () => receptionDeskApi.shiftDoctors(workShiftId!, specialtyId),
    enabled: open && !!workShiftId,
  })
  const patients = useQuery({
    queryKey: ['reception', 'patients', searchPhone],
    queryFn: () => receptionApi.patients(searchPhone!),
    enabled: open && phoneOk,
  })

  const pickedDoctor = doctors.data?.find((d) => d.userId === doctorUserId)
  const basePrefilledRef = useRef(false)
  const shiftPrefilledRef = useRef(false)
  const profilePrefilledRef = useRef(false)

  useEffect(() => {
    if (!open) {
      basePrefilledRef.current = false
      shiftPrefilledRef.current = false
      profilePrefilledRef.current = false
      return
    }
    if (!initial || basePrefilledRef.current) return
    basePrefilledRef.current = true
    form.setFieldsValue({
      specialtyId: initial.specialtyId ?? undefined,
      searchPhone: initial.phone ?? undefined,
      phone: initial.phone ?? undefined,
      symptoms: initial.symptoms ?? undefined,
    })
  }, [open, initial, form])

  const openShifts = shifts.data?.filter((s) => hm(s.endTime) > nowHm) ?? []
  const currentActiveShift =
    openShifts.find((s) => hm(s.startTime) <= nowHm) ?? openShifts[0] ?? null
  const pickedShift = shifts.data?.find((s) => s.id === workShiftId) ?? currentActiveShift

  // Tự động chọn ca đang diễn ra (hoặc ca mở tiếp theo nếu đang giờ nghỉ) — không bắt lễ tân chọn khung giờ
  useEffect(() => {
    if (!open || !shifts.data) return
    if (initial?.workShiftId && !shiftPrefilledRef.current) {
      shiftPrefilledRef.current = true
      const shiftStillOpen = shifts.data.some(
        (s) => s.id === initial.workShiftId && hm(s.endTime) > nowHm,
      )
      if (shiftStillOpen) {
        form.setFieldsValue({
          workShiftId: initial.workShiftId!,
          doctorUserId: initial.doctorUserId ?? undefined,
        })
        return
      }
    }
    if (!form.getFieldValue('workShiftId') && currentActiveShift) {
      form.setFieldValue('workShiftId', currentActiveShift.id)
    }
  }, [open, initial, shifts.data, nowHm, currentActiveShift, form])

  // Tự chọn đúng hồ sơ bệnh nhân 1 lần duy nhất sau khi tra cứu SĐT xong ở chế độ prefill
  useEffect(() => {
    if (!open || !initial?.patientId || profilePrefilledRef.current || !patients.data?.length) return
    profilePrefilledRef.current = true
    const found = patients.data.find((p) => p.id === initial.patientId)
    if (found) {
      setSelectedProfile(found.id)
      form.setFieldsValue(toPatientFields(found))
    }
  }, [open, initial?.patientId, patients.data, form])

  const handleClose = () => {
    form.resetFields()
    setSelectedProfile('NEW')
    onClose()
  }

  const handleSelectProfile = (val: number | 'NEW') => {
    setSelectedProfile(val)
    if (val === 'NEW') {
      form.setFieldsValue({
        fullName: '',
        phone: searchPhone,
        dateOfBirth: undefined,
        gender: undefined,
        nationalId: undefined,
        address: undefined,
        bhytNumber: undefined,
        bhytValidTo: undefined,
        bhytRate: undefined,
        allergyNote: undefined,
      })
      return
    }
    const found = patients.data?.find((p) => p.id === val)
    if (found) {
      form.setFieldsValue(toPatientFields(found))
    }
  }

  const createWalkIn = useMutation({
    mutationFn: (v: FormValues) => {
      const phone = (v.searchPhone ?? '').trim()
      const patientPayload = buildPatientRequest({ ...v, phone }, phone)
      return receptionDeskApi.walkIn({
        workShiftId: v.workShiftId!,
        doctorUserId: v.doctorUserId!,
        phone,
        patientId: selectedProfile === 'NEW' ? undefined : selectedProfile,
        newPatient: selectedProfile === 'NEW' ? patientPayload : undefined,
        patientPatch: selectedProfile === 'NEW' ? undefined : patientPayload,
        symptoms: v.symptoms?.trim() || undefined,
      })
    },
    onSuccess: (a) => {
      message.success(
        `Đã tiếp nhận vãng lai ${a.patientName} · STT #${a.queueNumber ?? '—'}${a.roomName ? ` · Phòng ${a.roomName}` : ''}`,
      )
      qc.invalidateQueries({ queryKey: ['reception'] })
      handleClose()
      onCreated?.(a)
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  return (
    <Modal
      title="Tiếp nhận khách vãng lai (Tại quầy)"
      open={open}
      width={740}
      centered
      rootClassName="booking-modal"
      onCancel={handleClose}
      destroyOnClose
      footer={
        <div className="booking-footer">
          <span className="booking-footer-summary">
            {pickedDoctor
              ? `${pickedDoctor.fullName}${pickedDoctor.roomName ? ` · Phòng ${pickedDoctor.roomName}` : ''} · Đang chờ: ${pickedDoctor.waitingCount}`
              : 'Chọn buổi và bác sĩ trực để tiếp nhận vào hàng đợi'}
          </span>
          <Button onClick={handleClose}>Đóng</Button>
          <Button type="primary" loading={createWalkIn.isPending} onClick={() => form.submit()}>
            Tiếp nhận & Cấp STT ngay
          </Button>
        </div>
      }
    >
      <Form
        form={form}
        layout="vertical"
        requiredMark={false}
        onValuesChange={(changed) => {
          if ('workShiftId' in changed || 'specialtyId' in changed) {
            form.setFieldValue('doctorUserId', undefined)
          }
          if ('searchPhone' in changed) {
            if (selectedProfile !== 'NEW') {
              form.setFieldsValue({
                fullName: '',
                dateOfBirth: undefined,
                gender: undefined,
                nationalId: undefined,
                address: undefined,
                bhytNumber: undefined,
                bhytValidTo: undefined,
                bhytRate: undefined,
                allergyNote: undefined,
              })
            }
            setSelectedProfile('NEW')
            form.setFieldValue('phone', changed.searchPhone)
          }
        }}
        onFinish={(v) => createWalkIn.mutate(v)}
      >
        <section className="booking-section">
          <h3>
            Ca tiếp nhận hôm nay ({dayjs().format('DD/MM/YYYY')})
            {pickedShift ? ` · ${pickedShift.name}` : ''}
          </h3>
          <Form.Item name="workShiftId" hidden rules={[{ required: true, message: 'Tất cả ca khám hôm nay đã kết thúc' }]}>
            <Input />
          </Form.Item>
          {shifts.isSuccess && !pickedShift && (
            <Alert
              type="warning"
              showIcon
              className="rcp-alert-gap"
              message="Tất cả ca khám hôm nay đã kết thúc, không thể tiếp nhận khách vãng lai."
            />
          )}

          <div className="rcp-form-grid-2">
            <Form.Item name="specialtyId" label="Lọc chuyên khoa">
              <Select
                id="walkin-specialty"
                allowClear
                showSearch
                optionFilterProp="label"
                placeholder="Tất cả chuyên khoa"
                options={specialties.data?.map((s) => ({ value: s.id, label: s.name }))}
              />
            </Form.Item>

            <Form.Item
              name="doctorUserId"
              label="Bác sĩ khám"
              rules={[{ required: true, message: 'Chọn bác sĩ đang trực' }]}
            >
              <Select
                id="walkin-doctor"
                showSearch
                optionFilterProp="label"
                disabled={!workShiftId}
                loading={doctors.isFetching}
                placeholder={workShiftId ? 'Chọn bác sĩ trực' : 'Chọn buổi trước'}
                notFoundContent={doctors.isFetching ? <Spin size="small" /> : 'Không có bác sĩ trực buổi này'}
                options={doctors.data?.map((d) => ({
                  value: d.userId,
                  label: `${d.fullName}${d.roomName ? ` (${d.roomName})` : ''} · Chờ: ${d.waitingCount}`,
                }))}
              />
            </Form.Item>
          </div>

          {pickedDoctor && (
            <Alert
              type={pickedDoctor.endingSoon || pickedDoctor.overloaded ? 'warning' : 'info'}
              showIcon
              className="rcp-alert-gap"
              message={
                pickedDoctor.endingSoon || pickedDoctor.overloaded
                  ? [
                      pickedDoctor.endingSoon ? `Ca trực chỉ còn ${pickedDoctor.minutesRemaining} phút nữa kết thúc` : null,
                      pickedDoctor.overloaded
                        ? `Tổng lượt khám trong ca (${pickedDoctor.activeTotal}/${pickedDoctor.maxPatients}) đã chạm/vượt sức chứa dự kiến`
                        : null,
                    ].filter(Boolean).join(' · ') + ' — cân nhắc tư vấn khách sang bác sĩ khác hoặc ca sau'
                  : `Tải hiện tại của ${pickedDoctor.fullName}: ${pickedDoctor.waitingCount} đang chờ · ${pickedDoctor.inProgressCount} đang khám · Tổng ${pickedDoctor.activeTotal}/${pickedDoctor.maxPatients} lượt`
              }
            />
          )}
        </section>

        <section className="booking-section">
          <h3>Tra cứu SĐT & Hồ sơ người đi khám</h3>
          <Form.Item
            name="searchPhone"
            label="Số điện thoại liên hệ"
            rules={[
              { required: true, message: 'Nhập số điện thoại' },
              { pattern: PHONE_RE, message: 'Số điện thoại gồm 10 số, bắt đầu bằng 0' },
            ]}
          >
            <Input id="walkin-phone" inputMode="numeric" maxLength={10} placeholder="Nhập đủ 10 số để tìm hồ sơ đã có" />
          </Form.Item>

          {phoneOk && patients.isFetching && <div className="booking-loading"><Spin size="small" /></div>}
          {phoneOk && !!patients.data?.length && (
            <div className="booking-existing">
              <div className="booking-hint">
                Số điện thoại này có {patients.data.length} hồ sơ — chọn đúng người đi khám hoặc chọn tạo hồ sơ mới:
              </div>
              <Radio.Group
                id="walkin-profile-pick"
                className="booking-patients"
                value={selectedProfile}
                onChange={(e) => handleSelectProfile(e.target.value)}
                options={[
                  ...patients.data.map((p) => ({
                    value: p.id,
                    label: (
                      <span className="booking-patient">
                        <b>{p.fullName}</b>
                        <span>
                          {[p.patientCode, p.dateOfBirth && dayjs(p.dateOfBirth).format('DD/MM/YYYY'), p.gender, p.allergyNote && `Dị ứng: ${p.allergyNote}`]
                            .filter(Boolean)
                            .join(' · ')}
                        </span>
                      </span>
                    ),
                  })),
                  {
                    value: 'NEW' as const,
                    label: (
                      <span className="booking-patient">
                        <b>Người khác — tạo hồ sơ bệnh nhân mới</b>
                        <span>Giữ nguyên hồ sơ cũ, tạo mã bệnh nhân mới cho người thân đi khám cùng SĐT</span>
                      </span>
                    ),
                  },
                ]}
              />
            </div>
          )}

          <PatientFormFields form={form} prefix="walkin-pt" hidePhone />
          <Form.Item
            name="symptoms"
            label="Mô tả triệu chứng / Lý do khám (tùy chọn)"
            rules={[{ max: 500, message: 'Mô tả triệu chứng tối đa 500 ký tự' }]}
          >
            <Input.TextArea
              id="walkin-symptoms"
              rows={2}
              maxLength={500}
              showCount
              placeholder="Ví dụ: Đau bụng âm ỉ từ sáng, buồn nôn..."
            />
          </Form.Item>
        </section>
      </Form>
    </Modal>
  )
}
