import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Alert, App, DatePicker, Form, Input, Modal, Radio, Select, Spin } from 'antd'
import dayjs, { type Dayjs } from 'dayjs'
import { useEffect } from 'react'
import { errorMessage } from '@/shared/api/http'
import { doctorApi, type DoctorShiftAssignmentItem, type DoctorWorkShift } from '../api'

interface FormValues {
  targetDate: Dayjs
  targetWorkShiftId: number
  mode: 'EMPTY' | 'PEER'
  targetDoctorUserId?: number
  reason: string
}

const hm = (t: string | null) => (t ? t.slice(0, 5) : '')

export default function SwapRequestModal({
  source,
  workShifts,
  onClose,
}: {
  source: DoctorShiftAssignmentItem | null
  workShifts: DoctorWorkShift[]
  onClose: () => void
}) {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [form] = Form.useForm<FormValues>()
  const open = !!source

  const targetDate = Form.useWatch('targetDate', form)
  const targetWorkShiftId = Form.useWatch('targetWorkShiftId', form)
  const mode = Form.useWatch('mode', form)

  useEffect(() => {
    if (open && source) {
      form.resetFields()
      form.setFieldsValue({
        targetDate: dayjs(source.date).add(1, 'day'),
        mode: 'EMPTY',
      })
    }
  }, [open, source, form])

  const targetDateIso = targetDate ? targetDate.format('YYYY-MM-DD') : ''

  const candidates = useQuery({
    queryKey: ['doctor', 'swap-candidates', targetDateIso, targetWorkShiftId],
    queryFn: () => doctorApi.swapCandidates(targetDateIso, targetWorkShiftId),
    enabled: open && mode === 'PEER' && !!targetDateIso && !!targetWorkShiftId,
  })

  const createSwap = useMutation({
    mutationFn: (v: FormValues) =>
      doctorApi.createSwapRequest({
        sourceDate: source!.date,
        sourceWorkShiftId: source!.workShiftId,
        targetDate: v.targetDate.format('YYYY-MM-DD'),
        targetWorkShiftId: v.targetWorkShiftId,
        targetDoctorUserId: v.mode === 'PEER' ? v.targetDoctorUserId ?? null : null,
        reason: v.reason.trim(),
      }),
    onSuccess: () => {
      message.success('Đã gửi yêu cầu đổi ca, chờ Quản trị viên phê duyệt')
      qc.invalidateQueries({ queryKey: ['doctor', 'schedule'] })
      onClose()
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  return (
    <Modal
      title={
        source
          ? `Đăng ký đổi ca · ${source.workShiftName} (${dayjs(source.date).format('DD/MM/YYYY')})`
          : 'Đăng ký đổi ca'
      }
      open={open}
      okText="Gửi yêu cầu đổi ca"
      cancelText="Hủy"
      confirmLoading={createSwap.isPending}
      onOk={() => form.submit()}
      onCancel={onClose}
      destroyOnClose
    >
      {source && (
        <Form
          form={form}
          layout="vertical"
          requiredMark={false}
          onValuesChange={(c) => {
            if ('targetDate' in c || 'targetWorkShiftId' in c || 'mode' in c) {
              form.setFieldValue('targetDoctorUserId', undefined)
            }
          }}
          onFinish={(v) => createSwap.mutate(v)}
        >
          {source.activeAppointmentCount > 0 && (
            <Alert
              type="warning"
              showIcon
              style={{ marginBottom: 14 }}
              message={`Buổi trực gốc đang có ${source.activeAppointmentCount} lịch hẹn bệnh nhân. Khi Quản trị viên duyệt đổi ca, Lễ tân sẽ phối hợp điều phối các lịch này.`}
            />
          )}

          <div className="doc-two-col" style={{ gridTemplateColumns: '1fr 1fr' }}>
            <Form.Item
              name="targetDate"
              label="Ngày muốn chuyển sang"
              rules={[{ required: true, message: 'Chọn ngày đích' }]}
            >
              <DatePicker
                style={{ width: '100%' }}
                format="DD/MM/YYYY"
                disabledDate={(d) => d && d.isBefore(dayjs().startOf('day'))}
              />
            </Form.Item>

            <Form.Item
              name="targetWorkShiftId"
              label="Ca làm việc đích"
              rules={[{ required: true, message: 'Chọn ca đích' }]}
            >
              <Select
                placeholder="Chọn ca"
                options={workShifts.map((ws) => ({
                  value: ws.id,
                  label: `${ws.name} (${hm(ws.startTime)}–${hm(ws.endTime)})`,
                }))}
              />
            </Form.Item>
          </div>

          <Form.Item name="mode" label="Hình thức đổi ca" rules={[{ required: true }]}>
            <Radio.Group
              optionType="button"
              buttonStyle="solid"
              options={[
                { value: 'EMPTY', label: 'Chuyển sang ca trống' },
                { value: 'PEER', label: 'Hoán đổi với bác sĩ khác' },
              ]}
            />
          </Form.Item>

          {mode === 'PEER' && (
            <Form.Item
              name="targetDoctorUserId"
              label="Chọn bác sĩ đang trực ở ca đích để hoán đổi"
              rules={[{ required: true, message: 'Chọn bác sĩ hoán đổi' }]}
            >
              <Select
                placeholder={!targetDateIso || !targetWorkShiftId ? 'Chọn ngày và ca đích trước' : 'Chọn bác sĩ đối ứng'}
                disabled={!targetDateIso || !targetWorkShiftId}
                loading={candidates.isFetching}
                notFoundContent={
                  candidates.isFetching ? <Spin size="small" /> : 'Không có bác sĩ nào khác đang trực ở ca đích này'
                }
                options={(candidates.data ?? []).map((c) => ({
                  value: c.userId,
                  label: `${c.fullName}${c.specialtyName ? ` (${c.specialtyName})` : ''}`,
                }))}
              />
            </Form.Item>
          )}

          <Form.Item
            name="reason"
            label="Lý do xin đổi ca"
            rules={[{ required: true, whitespace: true, message: 'Nhập lý do xin đổi ca' }]}
          >
            <Input.TextArea rows={3} maxLength={255} placeholder="VD: Bận lịch hội chẩn chuyên môn, đã trao đổi trước với đồng nghiệp..." />
          </Form.Item>
        </Form>
      )}
    </Modal>
  )
}
