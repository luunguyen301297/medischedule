import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Alert, App, Button, Empty, Form, Modal, Radio, Select, Spin } from 'antd'
import dayjs from 'dayjs'
import { useEffect } from 'react'
import { errorCode, errorMessage } from '@/shared/api/http'
import { receptionApi } from '../booking/api'
import { receptionDeskApi, type DoctorQueueCard, type QueueItem } from './api'

interface FormValues {
  doctorUserId?: number
  startTime?: string
}

const hm = (t: string) => t.slice(0, 5)

interface Props {
  target: { card: DoctorQueueCard; item: QueueItem } | null
  onClose: () => void
}

/** Đổi bác sĩ cùng buổi hôm nay cho bệnh nhân đang CHECKED_IN; cấp STT mới ở cuối hàng đợi bác sĩ mới (AC-19, AC-20). */
export default function ReassignDoctorDialog({ target, onClose }: Props) {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [form] = Form.useForm<FormValues>()
  const open = !!target
  const isWalkIn = target?.item.channel === 'WALK_IN'
  const doctorUserId = Form.useWatch('doctorUserId', form)
  const today = dayjs().format('YYYY-MM-DD')

  useEffect(() => {
    if (open) form.resetFields()
  }, [open, form])

  const doctors = useQuery({
    queryKey: ['reception', 'shift-doctors', target?.card.workShiftId],
    queryFn: () => receptionDeskApi.shiftDoctors(target!.card.workShiftId),
    enabled: open && !!target?.card.workShiftId,
  })

  const slots = useQuery({
    queryKey: ['reception', 'slots-current', today, target?.card.workShiftId, doctorUserId],
    queryFn: () => receptionApi.slots(today, target!.card.workShiftId, doctorUserId!, true),
    enabled: open && !isWalkIn && !!target?.card.workShiftId && !!doctorUserId,
    retry: false,
  })

  const otherDoctors = (doctors.data ?? []).filter((d) => d.userId !== target?.card.doctorUserId)

  const reassign = useMutation({
    mutationFn: (v: FormValues) =>
      receptionDeskApi.reassign(target!.item.appointmentId, {
        doctorUserId: v.doctorUserId!,
        startTime: !isWalkIn && v.startTime ? hm(v.startTime) : undefined,
      }),
    onSuccess: (a) => {
      message.success(
        `Đã chuyển ${a.patientName} sang ${a.doctorName ?? ''} · STT mới #${a.queueNumber ?? '—'}${a.roomName ? ` · Phòng ${a.roomName}` : ''}`,
      )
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
    onClose()
  }

  return (
    <Modal
      title={target ? `Đổi bác sĩ khám · ${target.item.patientName} (STT cũ #${target.item.queueNumber ?? '—'})` : 'Đổi bác sĩ'}
      open={open}
      width={600}
      centered
      onCancel={handleClose}
      destroyOnClose
      footer={
        <div className="booking-footer">
          <span className="booking-footer-summary">Nhận số thứ tự mới ở cuối hàng đợi bác sĩ được chọn</span>
          <Button onClick={handleClose}>Đóng</Button>
          <Button type="primary" loading={reassign.isPending} onClick={() => form.submit()}>
            Xác nhận đổi bác sĩ
          </Button>
        </div>
      }
    >
      {target && (
        <Form
          form={form}
          layout="vertical"
          requiredMark={false}
          onValuesChange={(c) => {
            if ('doctorUserId' in c) form.setFieldValue('startTime', undefined)
          }}
          onFinish={(v) => reassign.mutate(v)}
        >
          <div className="rcp-summary-box">
            <div><b>Hiện tại:</b> {target.card.doctorName} · Phòng {target.card.roomName ?? '—'} · Buổi {target.card.workShiftName}</div>
            <div><b>Loại lượt khám:</b> {isWalkIn ? 'Tại quầy (chuyển thẳng vào cuối hàng đợi, không cần chọn ô giờ)' : 'Lịch đặt trước (chọn 1 ô giờ trống của bác sĩ mới)'}</div>
          </div>

          <Form.Item
            name="doctorUserId"
            label="Chọn bác sĩ mới cùng buổi trực hôm nay"
            rules={[{ required: true, message: 'Chọn bác sĩ đích' }]}
          >
            <Select
              id="reassign-doctor"
              showSearch
              optionFilterProp="label"
              loading={doctors.isFetching}
              placeholder="Chọn bác sĩ khác đang trực"
              notFoundContent={doctors.isFetching ? <Spin size="small" /> : 'Không có bác sĩ nào khác trực buổi này'}
              options={otherDoctors.map((d) => ({
                value: d.userId,
                label: `${d.fullName}${d.specialtyName ? ` (${d.specialtyName})` : ''}${d.roomName ? ` · Phòng ${d.roomName}` : ''} · Chờ: ${d.waitingCount}`,
              }))}
            />
          </Form.Item>

          {!isWalkIn && doctorUserId && (
            <Form.Item
              name="startTime"
              label={slots.data ? `Ô giờ còn trống · ${slots.data.slotMinutes} phút/lượt` : 'Ô giờ còn trống'}
              rules={[{ required: true, message: 'Chọn một ô giờ trống' }]}
            >
              {slots.isFetching ? (
                <div className="booking-loading"><Spin size="small" /></div>
              ) : slots.isError ? (
                <Alert type="warning" showIcon message={errorMessage(slots.error)} />
              ) : slots.data?.slots.length ? (
                <Radio.Group
                  id="reassign-slot"
                  optionType="button"
                  className="booking-chips booking-slots"
                  options={slots.data.slots.map((s) => ({ value: s.time, label: hm(s.time), disabled: !s.available }))}
                />
              ) : (
                <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Bác sĩ này không còn ô giờ trống trong buổi" />
              )}
            </Form.Item>
          )}
        </Form>
      )}
    </Modal>
  )
}
