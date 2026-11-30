import { useMutation, useQueryClient } from '@tanstack/react-query'
import { App, Form, Input, Modal, Radio } from 'antd'
import { errorCode, errorMessage } from '@/shared/api/http'
import { APPOINTMENTS_KEY, patientApi, type MyAppointment } from '../api'
import { dmy, hhmm } from '../labels'

const OTHER = 'Khác'
const REASONS = ['Bận việc đột xuất', 'Đã khỏi bệnh', 'Muốn đổi ngày khác', OTHER]
/** Lịch đã đổi trạng thái / quá hạn / không còn: tải lại danh sách và đóng hộp (AC-16, AC-20). */
const STALE = ['CANCEL_TOO_LATE', 'NOT_CANCELLABLE', 'APPOINTMENT_NOT_FOUND']

/** Xác nhận tự hủy lịch: chọn lý do gợi ý hoặc nhập (tối đa 200 ký tự — AC-19). */
export default function CancelDialog({ appointment, onClose }: { appointment: MyAppointment | null; onClose: () => void }) {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [form] = Form.useForm<{ choice: string; other?: string }>()
  const choice = Form.useWatch('choice', form)

  const cancel = useMutation({
    mutationFn: (reason: string) => patientApi.cancel(appointment!.id, reason),
    onSuccess: () => {
      message.success('Đã hủy lịch hẹn')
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

  const submit = ({ choice, other }: { choice: string; other?: string }) =>
    cancel.mutate(choice === OTHER ? (other ?? '').trim() : choice)

  return (
    <Modal
      open={!!appointment}
      title="Hủy lịch hẹn"
      okText="Xác nhận hủy"
      cancelText="Giữ lịch"
      okButtonProps={{ danger: true, loading: cancel.isPending, size: 'large' }}
      cancelButtonProps={{ size: 'large' }}
      onOk={() => form.submit()}
      onCancel={onClose}
      afterClose={() => form.resetFields()}
      destroyOnClose
    >
      {appointment && (
        <p className="pt-muted" style={{ marginTop: 0 }}>
          Lịch <b>{appointment.bookingCode}</b> ngày {dmy(appointment.visitDate)}
          {appointment.startAt ? ` lúc ${hhmm(appointment.startAt)}` : ` · buổi ${appointment.workShiftName?.toLowerCase() ?? ''}`}
          {' '}của {appointment.patientName}. Giờ khám sẽ trả lại cho người khác đặt.
        </p>
      )}
      <Form form={form} layout="vertical" onFinish={submit} requiredMark={false} initialValues={{ choice: REASONS[0] }}>
        <Form.Item name="choice" label="Lý do hủy" rules={[{ required: true, message: 'Chọn lý do hủy' }]}>
          <Radio.Group className="pt-reasons">
            {REASONS.map((r) => <Radio key={r} value={r}>{r}</Radio>)}
          </Radio.Group>
        </Form.Item>
        {choice === OTHER && (
          <Form.Item
            name="other"
            label="Lý do khác"
            rules={[{ required: true, whitespace: true, message: 'Nhập lý do hủy' }]}
          >
            <Input.TextArea maxLength={200} showCount autoSize={{ minRows: 2, maxRows: 4 }} placeholder="Nhập lý do" />
          </Form.Item>
        )}
      </Form>
    </Modal>
  )
}
