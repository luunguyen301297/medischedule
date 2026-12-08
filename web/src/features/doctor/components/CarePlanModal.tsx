import { MinusCircleOutlined, PlusOutlined } from '@ant-design/icons'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { App, AutoComplete, Button, Form, InputNumber, Modal, Select, Space } from 'antd'
import { useEffect } from 'react'
import { errorMessage } from '@/shared/api/http'
import { doctorApi, type CareMetric, type CreateCarePlanRequest } from '../api'
import { CARE_METRIC_LABEL, ICD10_CATALOG } from '../icd10'

interface Props {
  open: boolean
  patientId: number
  appointmentId: number
  defaultIcd10?: string | null
  onClose: () => void
}

const REMINDER_OPTIONS = ['06:30', '07:00', '08:00', '12:00', '18:00', '19:00', '20:00', '21:00'].map((t) => ({
  value: t,
  label: t,
}))

export default function CarePlanModal({ open, patientId, appointmentId, defaultIcd10, onClose }: Props) {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [form] = Form.useForm<CreateCarePlanRequest>()

  useEffect(() => {
    if (open) {
      form.setFieldsValue({
        icd10Code: defaultIcd10 || 'I10',
        thresholds: [{ metric: 'BP_SYS', warn: 140, critical: 160 }],
        reminderTimes: ['07:00', '19:00'],
      })
    }
  }, [open, defaultIcd10, form])

  const mut = useMutation({
    mutationFn: (vals: CreateCarePlanRequest) => doctorApi.createCarePlan(patientId, vals),
    onSuccess: () => {
      message.success('Đã lập kế hoạch theo dõi bệnh mạn tính')
      qc.invalidateQueries({ queryKey: ['doctor', 'visit', appointmentId] })
      qc.invalidateQueries({ queryKey: ['doctor', 'emr', patientId] })
      onClose()
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  return (
    <Modal
      open={open}
      title="Lập kế hoạch theo dõi bệnh mạn tính (D1)"
      onCancel={onClose}
      onOk={() => form.submit()}
      okText="Lưu kế hoạch"
      cancelText="Đóng"
      confirmLoading={mut.isPending}
      width={620}
      destroyOnClose
    >
      <Form form={form} layout="vertical" onFinish={(vals) => mut.mutate(vals)}>
        <Form.Item
          name="icd10Code"
          label="Mã ICD-10 bệnh mạn tính"
          rules={[{ required: true, message: 'Nhập mã ICD-10' }]}
        >
          <AutoComplete
            placeholder="Chọn hoặc nhập mã ICD-10 (vd: I10, E11.9)"
            options={ICD10_CATALOG.filter((i) => i.chronic).map((i) => ({
              value: i.code,
              label: `${i.code} — ${i.name}`,
            }))}
            filterOption={(input, option) =>
              (option?.label ?? '').toLowerCase().includes(input.toLowerCase())
            }
          />
        </Form.Item>

        <Form.List name="thresholds">
          {(fields, { add, remove }) => (
            <div style={{ marginBottom: 16 }}>
              <div style={{ fontWeight: 600, marginBottom: 8 }}>Chỉ số & Ngưỡng cảnh báo</div>
              {fields.map(({ key, name, ...rest }) => (
                <Space key={key} align="baseline" wrap style={{ display: 'flex', marginBottom: 8 }}>
                  <Form.Item
                    {...rest}
                    name={[name, 'metric']}
                    rules={[{ required: true, message: 'Chọn chỉ số' }]}
                    style={{ marginBottom: 0, minWidth: 200 }}
                  >
                    <Select
                      placeholder="Chỉ số"
                      options={(Object.keys(CARE_METRIC_LABEL) as CareMetric[]).map((m) => ({
                        value: m,
                        label: `${CARE_METRIC_LABEL[m].label} (${CARE_METRIC_LABEL[m].unit})`,
                      }))}
                    />
                  </Form.Item>
                  <Form.Item
                    {...rest}
                    name={[name, 'warn']}
                    rules={[{ required: true, message: 'Ngưỡng cảnh báo' }]}
                    style={{ marginBottom: 0 }}
                  >
                    <InputNumber placeholder="Cảnh báo" step={0.5} style={{ width: 130 }} />
                  </Form.Item>
                  <Form.Item
                    {...rest}
                    name={[name, 'critical']}
                    rules={[{ required: true, message: 'Ngưỡng nguy hiểm' }]}
                    style={{ marginBottom: 0 }}
                  >
                    <InputNumber placeholder="Nguy hiểm" step={0.5} style={{ width: 130 }} />
                  </Form.Item>
                  {fields.length > 1 && (
                    <Button type="text" danger icon={<MinusCircleOutlined />} onClick={() => remove(name)} />
                  )}
                </Space>
              ))}
              <Button type="dashed" icon={<PlusOutlined />} onClick={() => add({ metric: 'GLUCOSE', warn: 7.0, critical: 11.1 })}>
                Thêm chỉ số theo dõi
              </Button>
            </div>
          )}
        </Form.List>

        <Form.Item name="reminderTimes" label="Khung giờ nhắc đo / uống thuốc hằng ngày">
          <Select mode="tags" placeholder="Chọn hoặc nhập giờ dạng HH:mm" options={REMINDER_OPTIONS} />
        </Form.Item>
      </Form>
    </Modal>
  )
}
