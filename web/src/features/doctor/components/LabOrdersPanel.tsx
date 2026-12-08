import {
  DeleteOutlined,
  EditOutlined,
  FileSearchOutlined,
  MinusCircleOutlined,
  PlusOutlined,
  UploadOutlined,
} from '@ant-design/icons'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { App, Button, Empty, Form, Input, Modal, Popconfirm, Select, Space, Table, Tag, Upload } from 'antd'
import { useState } from 'react'
import { errorMessage } from '@/shared/api/http'
import { doctorApi, openDoctorLabFile, type LabResult, type LabResultRequest } from '../api'

interface Props {
  appointmentId: number
  labOrders: LabResult[]
  editable: boolean
  canRecordResult: boolean
}

export default function LabOrdersPanel({ appointmentId, labOrders, editable, canRecordResult }: Props) {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [selectedServiceId, setSelectedServiceId] = useState<number | undefined>()
  const [editingLab, setEditingLab] = useState<LabResult | null>(null)
  const [form] = Form.useForm<LabResultRequest>()

  const { data: services, isLoading: loadingServices } = useQuery({
    queryKey: ['doctor', 'lab-services'],
    queryFn: doctorApi.labServices,
  })

  const refreshVisit = () => qc.invalidateQueries({ queryKey: ['doctor', 'visit', appointmentId] })

  const createMut = useMutation({
    mutationFn: (serviceId: number) => doctorApi.createLabOrder(appointmentId, serviceId),
    onSuccess: () => {
      message.success('Đã tạo chỉ định cận lâm sàng')
      setSelectedServiceId(undefined)
      refreshVisit()
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const cancelMut = useMutation({
    mutationFn: (labId: number) => doctorApi.cancelLabOrder(labId),
    onSuccess: () => {
      message.success('Đã hủy chỉ định')
      refreshVisit()
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const resultMut = useMutation({
    mutationFn: ({ id, body }: { id: number; body: LabResultRequest }) => doctorApi.recordLabResult(id, body),
    onSuccess: () => {
      message.success('Đã lưu kết quả cận lâm sàng')
      setEditingLab(null)
      refreshVisit()
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const uploadMut = useMutation({
    mutationFn: ({ id, file }: { id: number; file: File }) => doctorApi.uploadLabFile(id, file),
    onSuccess: () => {
      message.success('Đã tải lên tệp kết quả cận lâm sàng')
      refreshVisit()
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const openResultModal = (lab: LabResult) => {
    setEditingLab(lab)
    form.setFieldsValue({
      resultText: lab.resultText ?? '',
      values: lab.values.map((v) => ({
        code: v.code,
        value: v.value,
        unit: v.unit ?? '',
        refLow: v.refLow ?? '',
        refHigh: v.refHigh ?? '',
      })),
    })
  }

  return (
    <div className="doc-card">
      <h2>Chỉ định & Kết quả Cận lâm sàng</h2>
      {editable && (
        <Space wrap style={{ marginBottom: 16 }}>
          <Select
            showSearch
            style={{ minWidth: 340 }}
            placeholder="Chọn dịch vụ xét nghiệm / chẩn đoán hình ảnh"
            loading={loadingServices}
            value={selectedServiceId}
            onChange={setSelectedServiceId}
            optionFilterProp="label"
            options={(services ?? []).map((s) => ({
              value: s.id,
              label: `${s.name} (${s.price.toLocaleString('vi-VN')} đ)`,
            }))}
          />
          <Button
            type="primary"
            icon={<PlusOutlined />}
            disabled={!selectedServiceId}
            loading={createMut.isPending}
            onClick={() => selectedServiceId && createMut.mutate(selectedServiceId)}
          >
            Chỉ định
          </Button>
        </Space>
      )}

      {labOrders.length === 0 ? (
        <Empty description="Chưa có chỉ định cận lâm sàng cho lượt khám này" />
      ) : (
        <Table
          rowKey="id"
          pagination={false}
          dataSource={labOrders}
          columns={[
            { title: 'Dịch vụ', dataIndex: 'serviceName', width: '28%' },
            {
              title: 'Trạng thái',
              width: 140,
              render: (_, r) =>
                r.status === 'DONE' ? <Tag color="success">Đã có kết quả</Tag> : <Tag color="processing">Đã chỉ định</Tag>,
            },
            {
              title: 'Kết luận & Chỉ số',
              render: (_, r) => (
                <div>
                  {r.resultText && <div style={{ marginBottom: 4 }}><b>Kết luận:</b> {r.resultText}</div>}
                  {r.values.length > 0 && (
                    <Space wrap size={[6, 6]}>
                      {r.values.map((v, i) => (
                        <Tag key={`${v.code}-${i}`} color={v.flag === 'HIGH' ? 'error' : v.flag === 'LOW' ? 'warning' : 'default'}>
                          {v.code}: {v.value}{v.unit ? ` ${v.unit}` : ''}
                        </Tag>
                      ))}
                    </Space>
                  )}
                  {!r.resultText && r.values.length === 0 && <span className="doc-muted">Chưa nhập kết quả</span>}
                </div>
              ),
            },
            {
              title: 'Thao tác',
              width: 300,
              render: (_, r) => (
                <Space wrap size="small">
                  {canRecordResult && (
                    <Button size="small" icon={<EditOutlined />} onClick={() => openResultModal(r)}>
                      Nhập KQ
                    </Button>
                  )}
                  {canRecordResult && (
                    <Upload
                      accept=".png,.jpg,.jpeg,.webp,.pdf"
                      showUploadList={false}
                      beforeUpload={(file) => {
                        uploadMut.mutate({ id: r.id, file })
                        return false
                      }}
                    >
                      <Button size="small" icon={<UploadOutlined />} loading={uploadMut.isPending}>
                        Tải tệp
                      </Button>
                    </Upload>
                  )}
                  {r.hasFile && (
                    <Button
                      size="small"
                      icon={<FileSearchOutlined />}
                      onClick={() => openDoctorLabFile(r.id).catch((e) => message.error(errorMessage(e)))}
                    >
                      Xem tệp
                    </Button>
                  )}
                  {editable && r.status === 'ORDERED' && (
                    <Popconfirm
                      title="Hủy chỉ định cận lâm sàng này?"
                      okText="Hủy chỉ định"
                      cancelText="Đóng"
                      onConfirm={() => cancelMut.mutate(r.id)}
                    >
                      <Button size="small" danger icon={<DeleteOutlined />} loading={cancelMut.isPending}>
                        Hủy
                      </Button>
                    </Popconfirm>
                  )}
                </Space>
              ),
            },
          ]}
        />
      )}

      <Modal
        open={editingLab != null}
        title={editingLab ? `Nhập kết quả — ${editingLab.serviceName}` : 'Nhập kết quả'}
        onCancel={() => setEditingLab(null)}
        onOk={() => form.submit()}
        okText="Lưu kết quả"
        cancelText="Đóng"
        confirmLoading={resultMut.isPending}
        width={720}
        destroyOnClose
      >
        <Form
          form={form}
          layout="vertical"
          onFinish={(vals) => editingLab && resultMut.mutate({ id: editingLab.id, body: vals })}
        >
          <Form.Item name="resultText" label="Kết luận cận lâm sàng">
            <Input.TextArea rows={3} maxLength={2000} placeholder="Nhập mô tả / kết luận kết quả xét nghiệm hoặc hình ảnh" />
          </Form.Item>

          <Form.List name="values">
            {(fields, { add, remove }) => (
              <div>
                <div style={{ fontWeight: 600, marginBottom: 8 }}>Bảng chỉ số chi tiết (tùy chọn)</div>
                {fields.map(({ key, name, ...rest }) => (
                  <Space key={key} align="baseline" wrap style={{ display: 'flex', marginBottom: 8 }}>
                    <Form.Item {...rest} name={[name, 'code']} rules={[{ required: true, message: 'Mã/tên' }]} style={{ marginBottom: 0 }}>
                      <Input placeholder="Mã (vd: WBC, GLU)" style={{ width: 130 }} />
                    </Form.Item>
                    <Form.Item {...rest} name={[name, 'value']} rules={[{ required: true, message: 'Giá trị' }]} style={{ marginBottom: 0 }}>
                      <Input placeholder="Giá trị" style={{ width: 100 }} />
                    </Form.Item>
                    <Form.Item {...rest} name={[name, 'unit']} style={{ marginBottom: 0 }}>
                      <Input placeholder="Đơn vị" style={{ width: 90 }} />
                    </Form.Item>
                    <Form.Item {...rest} name={[name, 'refLow']} style={{ marginBottom: 0 }}>
                      <Input placeholder="Ngưỡng dưới" style={{ width: 110 }} />
                    </Form.Item>
                    <Form.Item {...rest} name={[name, 'refHigh']} style={{ marginBottom: 0 }}>
                      <Input placeholder="Ngưỡng trên" style={{ width: 110 }} />
                    </Form.Item>
                    <Button type="text" danger icon={<MinusCircleOutlined />} onClick={() => remove(name)} />
                  </Space>
                ))}
                <Button type="dashed" icon={<PlusOutlined />} onClick={() => add({ code: '', value: '', unit: '', refLow: '', refHigh: '' })}>
                  Thêm dòng chỉ số
                </Button>
              </div>
            )}
          </Form.List>
        </Form>
      </Modal>
    </div>
  )
}
