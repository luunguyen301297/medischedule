import { useMutation, useQueryClient } from '@tanstack/react-query'
import { App, Form, Input, Modal, Rate } from 'antd'
import { errorMessage } from '@/shared/api/http'
import { patientApi, VISIT_REVIEWS_KEY, type HistoryVisit } from '../api'
import { dmy } from '../labels'

interface Values {
  serviceScore?: number
  doctorScore?: number
  comment?: string
}

const STAR_RULE = [{ required: true, message: 'Vui lòng chọn số sao' }]

/**
 * Đánh giá một lượt khám (visit-review AC-04…AC-07b): 1–5 sao dịch vụ + 1–5 sao bác sĩ, nhận xét tuỳ chọn ≤ 1000 ký tự.
 * Lỗi máy chủ: giữ hộp và giá trị đã nhập, tải lại danh sách đánh giá.
 */
export default function ReviewDialog({ visit, onClose }: { visit: HistoryVisit | null; onClose: () => void }) {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [form] = Form.useForm<Values>()

  const send = useMutation({
    mutationFn: (v: Values) => patientApi.createVisitReview({
      appointmentId: visit!.appointmentId,
      serviceScore: v.serviceScore!,
      doctorScore: v.doctorScore!,
      comment: v.comment?.trim() || undefined,
    }),
    onSuccess: () => {
      message.success('Cảm ơn bạn đã đánh giá')
      qc.invalidateQueries({ queryKey: VISIT_REVIEWS_KEY })
      onClose()
    },
    onError: (e) => {
      message.error(errorMessage(e))
      qc.invalidateQueries({ queryKey: VISIT_REVIEWS_KEY })
    },
  })

  // doctorName thường đã có tiền tố "BS." — không ghép thêm chữ "Bác sĩ" để khỏi lặp.
  const doctorLabel = !visit?.doctorName ? 'Bác sĩ đã khám'
    : /^(BS\.?|Bác sĩ)\s/i.test(visit.doctorName) ? visit.doctorName : `Bác sĩ ${visit.doctorName}`

  return (
    <Modal
      open={!!visit}
      title="Đánh giá lượt khám"
      okText="Gửi đánh giá"
      cancelText="Để sau"
      okButtonProps={{ loading: send.isPending, size: 'large' }}
      cancelButtonProps={{ size: 'large' }}
      onOk={() => form.submit()}
      onCancel={onClose}
      afterClose={() => form.resetFields()}
      destroyOnClose
    >
      {visit && (
        <p className="pt-muted" style={{ marginTop: 0 }}>
          {[`Ngày khám ${dmy(visit.visitDate)}`, visit.doctorName, visit.specialtyName].filter(Boolean).join(' · ')}
        </p>
      )}
      <Form form={form} layout="vertical" onFinish={(v) => send.mutate(v)} requiredMark={false}>
        <Form.Item name="serviceScore" label="Dịch vụ phòng khám" rules={STAR_RULE}>
          <Rate />
        </Form.Item>
        <Form.Item name="doctorScore" label={doctorLabel} rules={STAR_RULE}>
          <Rate />
        </Form.Item>
        <Form.Item name="comment" label="Nhận xét (không bắt buộc)">
          <Input.TextArea maxLength={1000} showCount autoSize={{ minRows: 3, maxRows: 6 }}
            placeholder="Chia sẻ trải nghiệm của bạn" />
        </Form.Item>
      </Form>
      <p className="pt-muted pt-small" style={{ marginBottom: 0 }}>Đánh giá gửi rồi sẽ không sửa được.</p>
    </Modal>
  )
}
