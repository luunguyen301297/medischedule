import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Alert, App, Empty, Form, Input, Modal, Select, Spin, Tag } from 'antd'
import { useEffect } from 'react'
import { errorMessage } from '@/shared/api/http'
import { doctorApi, type DoctorTransferRequest } from '../api'

interface Props {
  appointmentId: number | null
  patientName?: string
  onClose: () => void
  onTransferred?: () => void
}

export default function TransferModal({ appointmentId, patientName, onClose, onTransferred }: Props) {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [form] = Form.useForm<DoctorTransferRequest>()
  const selectedDoctorId = Form.useWatch('doctorUserId', form)

  const { data, isLoading, isError, error } = useQuery({
    queryKey: ['doctor', 'transfer-options', appointmentId],
    queryFn: () => doctorApi.transferOptions(appointmentId!),
    enabled: appointmentId != null,
  })

  useEffect(() => {
    if (appointmentId != null) {
      form.resetFields()
    }
  }, [appointmentId, form])

  const selectedOption = data?.doctors.find((d) => d.doctor.userId === selectedDoctorId)
  const isWalkIn = data?.channel === 'WALK_IN'

  const mut = useMutation({
    mutationFn: (values: DoctorTransferRequest) => doctorApi.transfer(appointmentId!, values),
    onSuccess: (res) => {
      message.success(`Đã chuyển bệnh nhân sang ${res.roomName ?? 'phòng mới'} (STT ${res.queueNumber ?? '-'})`)
      qc.invalidateQueries({ queryKey: ['doctor', 'queue'] })
      qc.invalidateQueries({ queryKey: ['doctor', 'visit', appointmentId] })
      onClose()
      onTransferred?.()
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  return (
    <Modal
      open={appointmentId != null}
      title={patientName ? `Chuyển phòng khám — ${patientName}` : 'Chuyển phòng khám khác'}
      onCancel={onClose}
      onOk={() => form.submit()}
      okText="Xác nhận chuyển phòng"
      cancelText="Hủy"
      confirmLoading={mut.isPending}
      okButtonProps={{ disabled: !data || data.doctors.length === 0 }}
      destroyOnClose
    >
      {isLoading ? (
        <div style={{ padding: 24, textAlign: 'center' }}><Spin /></div>
      ) : isError ? (
        <Alert type="error" showIcon message={errorMessage(error)} />
      ) : !data || data.doctors.length === 0 ? (
        <Empty description="Không có bác sĩ khác đang trực cùng buổi hôm nay để chuyển sang" />
      ) : (
        <Form
          form={form}
          layout="vertical"
          onFinish={(vals) => mut.mutate({
            doctorUserId: vals.doctorUserId,
            startTime: vals.startTime || null,
            reason: vals.reason.trim(),
          })}
        >
          <Alert
            type="info"
            showIcon
            style={{ marginBottom: 16 }}
            message={`Buổi ${data.workShiftName}: bệnh nhân sẽ vào cuối hàng đợi chờ khám của bác sĩ đích`}
          />
          <Form.Item
            name="doctorUserId"
            label="Bác sĩ / Phòng khám đích"
            rules={[{ required: true, message: 'Vui lòng chọn bác sĩ đích' }]}
          >
            <Select
              placeholder="Chọn bác sĩ đang trực"
              onChange={() => form.setFieldValue('startTime', undefined)}
              options={data.doctors.map((o) => {
                const d = o.doctor
                const noSlots = !isWalkIn && o.availableSlots.length === 0
                return {
                  value: d.userId,
                  disabled: noSlots,
                  label: `${d.fullName} — ${d.specialtyName ?? 'Chưa gán khoa'} (${d.roomName ?? 'Chưa gán phòng'}) · Đang chờ: ${d.waitingCount}${noSlots ? ' [Kín giờ]' : ''}`,
                }
              })}
            />
          </Form.Item>

          {selectedOption && (selectedOption.doctor.overloaded || selectedOption.doctor.endingSoon) && (
            <div style={{ marginBottom: 12 }}>
              {selectedOption.doctor.overloaded && <Tag color="warning">Ca bác sĩ đích đã chạm ngưỡng tối đa</Tag>}
              {selectedOption.doctor.endingSoon && <Tag color="warning">Ca trực còn {selectedOption.doctor.minutesRemaining} phút</Tag>}
            </div>
          )}

          {!isWalkIn && selectedOption && (
            <Form.Item
              name="startTime"
              label="Giờ hẹn ở ca mới (để trống = tự chọn giờ trống sớm nhất)"
            >
              <Select
                allowClear
                placeholder="Tự động xếp giờ trống sớm nhất"
                options={selectedOption.availableSlots.map((s) => ({
                  value: s.time.slice(0, 5),
                  label: s.time.slice(0, 5),
                }))}
              />
            </Form.Item>
          )}

          <Form.Item
            name="reason"
            label="Lý do chuyển phòng / chuyên khoa"
            rules={[
              { required: true, whitespace: true, message: 'Vui lòng nhập lý do chuyển phòng' },
              { max: 255, message: 'Tối đa 255 ký tự' },
            ]}
          >
            <Input.TextArea rows={3} maxLength={255} showCount placeholder="Ví dụ: Cần khám chuyên khoa Tim mạch..." />
          </Form.Item>
        </Form>
      )}
    </Modal>
  )
}
