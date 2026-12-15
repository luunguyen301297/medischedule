import { CheckCircleOutlined, ExperimentOutlined, EyeOutlined, MinusCircleOutlined, PlusOutlined, ReloadOutlined, UploadOutlined } from '@ant-design/icons'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { App, Button, DatePicker, Form, Input, Modal, Select, Space, Table, Tag, Upload } from 'antd'
import dayjs, { type Dayjs } from 'dayjs'
import { useState } from 'react'
import { errorMessage } from '@/shared/api/http'
import { labTechApi, type LabTechOrderRow, type LabTechValue } from './api'

const STATUS_TAG: Record<LabTechOrderRow['status'], { color: string; label: string }> = {
  ORDERED: { color: 'warning', label: 'Chờ tiếp nhận' },
  IN_PROGRESS: { color: 'processing', label: 'Đang xét nghiệm' },
  DONE: { color: 'success', label: 'Đã trả kết quả' },
  CANCELLED: { color: 'default', label: 'Đã hủy' },
}

/** Màn hình Nhân viên xét nghiệm (/admin/lab): tiếp nhận chỉ định từ bác sĩ và trả kết quả về cho bác sĩ. */
export default function LabTechPage() {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [date, setDate] = useState<Dayjs | null>(() => dayjs())
  const [status, setStatus] = useState<string>('')
  const [q, setQ] = useState('')
  const [editing, setEditing] = useState<LabTechOrderRow | null>(null)
  const [form] = Form.useForm<{ resultText: string; values: LabTechValue[] }>()

  const ordersQuery = useQuery({
    queryKey: ['lab-orders', date?.format('YYYY-MM-DD') ?? '', status, q],
    queryFn: () =>
      labTechApi.orders({
        date: date ? date.format('YYYY-MM-DD') : undefined,
        status: status || undefined,
        q: q || undefined,
      }),
    refetchInterval: 15_000,
  })

  const refresh = () => qc.invalidateQueries({ queryKey: ['lab-orders'] })

  const receiveMut = useMutation({
    mutationFn: labTechApi.receive,
    onSuccess: () => {
      message.success('Đã tiếp nhận mẫu xét nghiệm')
      refresh()
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const submitMut = useMutation({
    mutationFn: (v: { resultText: string; values: LabTechValue[] }) =>
      labTechApi.submitResult(editing!.id, {
        resultText: v.resultText?.trim() || null,
        values: (v.values ?? []).filter((x) => x?.code && x?.value),
      }),
    onSuccess: () => {
      message.success('Đã trả kết quả xét nghiệm về cho Bác sĩ')
      setEditing(null)
      refresh()
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const uploadMut = useMutation({
    mutationFn: ({ id, file }: { id: number; file: File }) => labTechApi.uploadFile(id, file),
    onSuccess: () => {
      message.success('Đã tải lên tệp kết quả và chuyển trạng thái Đã trả kết quả')
      refresh()
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const openFile = async (id: number) => {
    try {
      const blob = await labTechApi.fileBlob(id)
      const url = URL.createObjectURL(blob)
      window.open(url, '_blank', 'noopener,noreferrer')
      setTimeout(() => URL.revokeObjectURL(url), 60_000)
    } catch (e) {
      message.error(errorMessage(e))
    }
  }

  return (
    <div className="admin-page">
      <div className="admin-head">
        <div>
          <h1>Phòng Xét nghiệm & Cận lâm sàng</h1>
          <p>Tiếp nhận phiếu chỉ định từ Bác sĩ, nhập chỉ số / tệp kết quả để gửi trả về hồ sơ khám</p>
        </div>
        <Button icon={<ReloadOutlined />} onClick={() => ordersQuery.refetch()}>
          Tải lại
        </Button>
      </div>

      <div className="admin-toolbar">
        <DatePicker
          allowClear
          format="DD/MM/YYYY"
          value={date}
          onChange={setDate}
          placeholder="Tất cả ngày"
        />
        <Select
          value={status}
          onChange={setStatus}
          style={{ width: 190 }}
          options={[
            { value: '', label: 'Tất cả trạng thái' },
            { value: 'ORDERED', label: 'Chờ tiếp nhận' },
            { value: 'IN_PROGRESS', label: 'Đang xét nghiệm' },
            { value: 'DONE', label: 'Đã trả kết quả' },
          ]}
        />
        <Input.Search
          allowClear
          placeholder="Tìm mã lịch, tên BN, tên dịch vụ..."
          style={{ width: 280 }}
          onSearch={(v) => setQ(v.trim())}
        />
      </div>

      <div className="admin-scroll">
        <Table<LabTechOrderRow>
          rowKey="id"
          loading={ordersQuery.isLoading}
          dataSource={ordersQuery.data ?? []}
          pagination={{ pageSize: 15, hideOnSinglePage: true }}
          scroll={{ x: 'max-content' }}
          columns={[
            { title: 'Mã lịch', dataIndex: 'bookingCode', width: 105 },
            {
              title: 'Bệnh nhân',
              key: 'pt',
              render: (_, r) => (
                <div>
                  <b>{r.patientName}</b> {r.patientCode ? `(${r.patientCode})` : ''}
                  <div style={{ fontSize: 12, color: 'var(--ms-ink-soft)' }}>Ngày khám: {r.visitDate}</div>
                </div>
              ),
            },
            { title: 'Dịch vụ chỉ định', dataIndex: 'serviceName', render: (v: string) => <b>{v}</b> },
            { title: 'Bác sĩ chỉ định', dataIndex: 'doctorName', render: (v: string | null) => v ?? '—' },
            {
              title: 'Trạng thái',
              dataIndex: 'status',
              width: 150,
              render: (s: LabTechOrderRow['status']) => <Tag color={STATUS_TAG[s].color}>{STATUS_TAG[s].label}</Tag>,
            },
            {
              title: 'Thao tác',
              key: 'act',
              width: 310,
              render: (_, r) => (
                <Space size={6} wrap>
                  {r.status === 'ORDERED' && (
                    <Button
                      size="small"
                      icon={<ExperimentOutlined />}
                      loading={receiveMut.isPending && receiveMut.variables === r.id}
                      onClick={() => receiveMut.mutate(r.id)}
                    >
                      Tiếp nhận
                    </Button>
                  )}
                  <Button
                    size="small"
                    type="primary"
                    icon={<CheckCircleOutlined />}
                    onClick={() => {
                      setEditing(r)
                      form.setFieldsValue({
                        resultText: r.resultText ?? '',
                        values: r.values?.length ? r.values : [{ code: '', value: '', unit: '', refLow: '', refHigh: '' }],
                      })
                    }}
                  >
                    {r.status === 'DONE' ? 'Sửa kết quả' : 'Nhập kết quả'}
                  </Button>
                  <Upload
                    showUploadList={false}
                    accept="image/png,image/jpeg,image/webp,application/pdf"
                    customRequest={({ file }) => uploadMut.mutate({ id: r.id, file: file as File })}
                  >
                    <Button size="small" icon={<UploadOutlined />} loading={uploadMut.isPending}>
                      Tải file
                    </Button>
                  </Upload>
                  {r.hasFile && (
                    <Button size="small" icon={<EyeOutlined />} onClick={() => openFile(r.id)}>
                      Xem file
                    </Button>
                  )}
                </Space>
              ),
            },
          ]}
        />
      </div>

      <Modal
        title={editing ? `Trả kết quả xét nghiệm · ${editing.serviceName} (${editing.patientName})` : 'Nhập kết quả'}
        open={!!editing}
        width={680}
        okText="Lưu & Gửi về Bác sĩ"
        cancelText="Đóng"
        confirmLoading={submitMut.isPending}
        onOk={() => form.submit()}
        onCancel={() => setEditing(null)}
        destroyOnClose
      >
        <Form form={form} layout="vertical" requiredMark={false} onFinish={(v) => submitMut.mutate(v)}>
          <Form.Item name="resultText" label="Kết luận cận lâm sàng">
            <Input.TextArea rows={3} placeholder="VD: Bạch cầu tăng nhẹ, các chỉ số còn lại trong giới hạn bình thường..." />
          </Form.Item>
          <Form.List name="values">
            {(fields, { add, remove }) => (
              <div style={{ display: 'grid', gap: 8 }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                  <b>Chỉ số xét nghiệm</b>
                  <Button size="small" icon={<PlusOutlined />} onClick={() => add({ code: '', value: '', unit: '', refLow: '', refHigh: '' })}>
                    Thêm chỉ số
                  </Button>
                </div>
                {fields.map((f) => (
                  <div key={f.key} style={{ display: 'grid', gridTemplateColumns: '1.2fr 1fr 0.8fr 0.8fr 0.8fr 32px', gap: 6 }}>
                    <Form.Item name={[f.name, 'code']} style={{ marginBottom: 0 }}>
                      <Input placeholder="Mã (WBC...)" />
                    </Form.Item>
                    <Form.Item name={[f.name, 'value']} style={{ marginBottom: 0 }}>
                      <Input placeholder="Giá trị" />
                    </Form.Item>
                    <Form.Item name={[f.name, 'unit']} style={{ marginBottom: 0 }}>
                      <Input placeholder="Đơn vị" />
                    </Form.Item>
                    <Form.Item name={[f.name, 'refLow']} style={{ marginBottom: 0 }}>
                      <Input placeholder="Min" />
                    </Form.Item>
                    <Form.Item name={[f.name, 'refHigh']} style={{ marginBottom: 0 }}>
                      <Input placeholder="Max" />
                    </Form.Item>
                    <Button type="text" danger icon={<MinusCircleOutlined />} onClick={() => remove(f.name)} />
                  </div>
                ))}
              </div>
            )}
          </Form.List>
        </Form>
      </Modal>
    </div>
  )
}
