import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Alert, App, Form, Input, Modal } from 'antd'
import dayjs from 'dayjs'
import { useEffect } from 'react'
import { errorMessage } from '@/shared/api/http'
import { doctorApi, type DoctorShiftAssignmentItem } from '../api'

export default function UnavailableModal({
  source,
  onClose,
}: {
  source: DoctorShiftAssignmentItem | null
  onClose: () => void
}) {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [form] = Form.useForm<{ reason: string }>()
  const open = !!source

  useEffect(() => {
    if (open) form.resetFields()
  }, [open, form])

  const reportUnavailable = useMutation({
    mutationFn: (v: { reason: string }) =>
      doctorApi.createUnavailableRequest({
        workDate: source!.date,
        workShiftId: source!.workShiftId,
        reason: v.reason.trim(),
      }),
    onSuccess: () => {
      message.success('Đã gửi báo bận đột xuất sang bộ phận Lễ tân điều phối (R3)')
      qc.invalidateQueries({ queryKey: ['doctor', 'schedule'] })
      onClose()
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  return (
    <Modal
      title={
        source
          ? `Báo bận đột xuất · ${source.workShiftName} (${dayjs(source.date).format('DD/MM/YYYY')})`
          : 'Báo bận đột xuất'
      }
      open={open}
      okText="Xác nhận báo bận & Báo Lễ tân"
      okButtonProps={{ danger: true }}
      cancelText="Đóng"
      confirmLoading={reportUnavailable.isPending}
      onOk={() => form.submit()}
      onCancel={onClose}
      destroyOnClose
    >
      {source && (
        <Form form={form} layout="vertical" requiredMark={false} onFinish={(v) => reportUnavailable.mutate(v)}>
          <Alert
            type={source.activeAppointmentCount > 0 ? 'warning' : 'info'}
            showIcon
            style={{ marginBottom: 14 }}
            message={
              source.activeAppointmentCount > 0
                ? `Có ${source.activeAppointmentCount} lịch hẹn bệnh nhân trong ca này sẽ được đẩy ngay sang màn Lễ tân điều phối (R3).`
                : 'Hệ thống sẽ khóa nhận lịch hẹn mới vào buổi này và thông báo ngay cho Lễ tân & Quản trị viên.'
            }
          />
          <Form.Item
            name="reason"
            label="Lý do báo bận khẩn cấp"
            rules={[{ required: true, whitespace: true, message: 'Nhập lý do báo bận đột xuất' }]}
          >
            <Input.TextArea
              rows={3}
              maxLength={255}
              placeholder="VD: Cấp cứu ngoại viện / sự cố sức khỏe đột xuất không thể kịp về phòng khám..."
            />
          </Form.Item>
        </Form>
      )}
    </Modal>
  )
}
