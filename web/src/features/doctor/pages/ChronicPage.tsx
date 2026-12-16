import { CheckCircleOutlined, EditOutlined, LineChartOutlined, PlusOutlined, ReloadOutlined } from '@ant-design/icons'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Alert, App, Badge, Button, Drawer, Empty, Form, Input, InputNumber, Modal, Radio, Select, Space, Spin, Table, Tag } from 'antd'
import dayjs from 'dayjs'
import { useMemo, useState } from 'react'
import { errorMessage } from '@/shared/api/http'
import {
  doctorApi,
  type CareMetric,
  type ChronicPlanSummary,
  type HealthMeasurementItem,
  type ThresholdRule,
} from '../api'

const METRIC_LABEL: Record<CareMetric, string> = {
  BP_SYS: 'Huyết áp tâm thu (mmHg)',
  BP_DIA: 'Huyết áp tâm trương (mmHg)',
  GLUCOSE: 'Đường huyết (mmol/L)',
  WEIGHT: 'Cân nặng (kg)',
}

/** Biểu đồ đường SVG nội bộ dùng biến màu --ms-*, không dùng thư viện ngoài hay mã màu cứng. */
function MetricChart({
  items,
  rule,
}: {
  items: HealthMeasurementItem[]
  rule?: ThresholdRule
}) {
  if (!items.length) {
    return <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Chưa có dữ liệu đo cho chỉ số này" />
  }
  const w = 560
  const h = 190
  const pad = 28
  const vals = items.map((i) => Number(i.value))
  if (rule) {
    vals.push(Number(rule.warn), Number(rule.critical))
  }
  const min = Math.min(...vals) * 0.92
  const max = Math.max(...vals) * 1.06 || 1
  const yOf = (v: number) => h - pad - ((v - min) / (max - min || 1)) * (h - pad * 2)
  const xOf = (idx: number) =>
    items.length === 1 ? w / 2 : pad + (idx / (items.length - 1)) * (w - pad * 2)
  const points = items.map((m, i) => `${xOf(i)},${yOf(Number(m.value))}`).join(' ')

  return (
    <svg viewBox={`0 0 ${w} ${h}`} style={{ width: '100%', height: 200, border: '1px solid var(--ms-border)', borderRadius: 8 }}>
      {rule && (
        <>
          <line x1={pad} y1={yOf(Number(rule.warn))} x2={w - pad} y2={yOf(Number(rule.warn))} stroke="var(--ms-warning)" strokeDasharray="4 4" />
          <line x1={pad} y1={yOf(Number(rule.critical))} x2={w - pad} y2={yOf(Number(rule.critical))} stroke="var(--ms-error)" strokeDasharray="4 4" />
        </>
      )}
      <polyline fill="none" stroke="var(--ms-primary)" strokeWidth="2.5" points={points} />
      {items.map((m, i) => (
        <circle
          key={m.id}
          cx={xOf(i)}
          cy={yOf(Number(m.value))}
          r={5}
          fill={
            m.alertLevel === 'CRITICAL'
              ? 'var(--ms-error)'
              : m.alertLevel === 'WARNING'
                ? 'var(--ms-warning)'
                : 'var(--ms-primary)'
          }
        >
          <title>{`${m.value} (${dayjs(m.measuredAt).format('DD/MM HH:mm')})`}</title>
        </circle>
      ))}
    </svg>
  )
}

/** Trang Giám sát bệnh nhân mạn tính (/doctor/chronic — D6). */
export default function ChronicPage() {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [statusFilter, setStatusFilter] = useState<string>('ACTIVE')
  const [selectedPlan, setSelectedPlan] = useState<ChronicPlanSummary | null>(null)
  const [selectedMetric, setSelectedMetric] = useState<CareMetric>('BP_SYS')
  const [handlingAlert, setHandlingAlert] = useState<HealthMeasurementItem | null>(null)
  const [editingPlan, setEditingPlan] = useState<ChronicPlanSummary | null>(null)
  const [measureForm] = Form.useForm<{ metric: CareMetric; value: number }>()
  const [handleForm] = Form.useForm<{ alertAction: 'CONTACTED' | 'FOLLOW_UP_BOOKED'; alertNote: string }>()
  const [editForm] = Form.useForm<{ status: 'ACTIVE' | 'ENDED'; thresholds: ThresholdRule[] }>()

  const plansQuery = useQuery({
    queryKey: ['doctor', 'chronic-plans', statusFilter],
    queryFn: () => doctorApi.chronicPlans(statusFilter || undefined),
  })

  const detailQuery = useQuery({
    queryKey: ['doctor', 'chronic-detail', selectedPlan?.id],
    queryFn: () => doctorApi.chronicPlanDetail(selectedPlan!.id),
    enabled: !!selectedPlan,
  })

  const refreshAll = () => {
    qc.invalidateQueries({ queryKey: ['doctor', 'chronic-plans'] })
    qc.invalidateQueries({ queryKey: ['doctor', 'chronic-detail'] })
  }

  const recordMut = useMutation({
    mutationFn: (v: { metric: CareMetric; value: number }) =>
      doctorApi.recordMeasurement(selectedPlan!.id, v),
    onSuccess: () => {
      message.success('Đã ghi nhận chỉ số đo mới')
      measureForm.resetFields(['value'])
      refreshAll()
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const handleMut = useMutation({
    mutationFn: (v: { alertAction: 'CONTACTED' | 'FOLLOW_UP_BOOKED'; alertNote: string }) =>
      doctorApi.handleChronicAlert(handlingAlert!.id, v),
    onSuccess: () => {
      message.success('Đã xử lý cảnh báo vượt ngưỡng')
      setHandlingAlert(null)
      handleForm.resetFields()
      refreshAll()
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const updatePlanMut = useMutation({
    mutationFn: (v: { status: 'ACTIVE' | 'ENDED'; thresholds: ThresholdRule[] }) =>
      doctorApi.updateChronicPlan(editingPlan!.id, {
        status: v.status,
        thresholds: v.thresholds,
        reminderTimes: editingPlan!.reminderTimes,
      }),
    onSuccess: (updated) => {
      message.success('Đã cập nhật kế hoạch theo dõi')
      setEditingPlan(null)
      if (selectedPlan?.id === updated.id) setSelectedPlan(updated)
      refreshAll()
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const chartItems = useMemo(
    () => (detailQuery.data?.measurements ?? []).filter((m) => m.metric === selectedMetric),
    [detailQuery.data?.measurements, selectedMetric],
  )
  const activeRule = useMemo(
    () => detailQuery.data?.plan.thresholds.find((t) => t.metric === selectedMetric),
    [detailQuery.data?.plan.thresholds, selectedMetric],
  )

  return (
    <div className="doc-page">
      <div className="doc-head">
        <div>
          <h1>Giám sát bệnh nhân mạn tính</h1>
          <p>Theo dõi biểu đồ chỉ số sức khỏe, xử lý cảnh báo vượt ngưỡng và điều chỉnh kế hoạch theo dõi</p>
        </div>
        <Button icon={<ReloadOutlined />} onClick={() => plansQuery.refetch()}>
          Tải lại
        </Button>
      </div>

      <div className="doc-toolbar">
        <Select
          value={statusFilter}
          onChange={setStatusFilter}
          style={{ width: 220 }}
          options={[
            { value: 'ACTIVE', label: 'Đang theo dõi (ACTIVE)' },
            { value: 'ENDED', label: 'Đã kết thúc (ENDED)' },
            { value: '', label: 'Tất cả kế hoạch' },
          ]}
        />
      </div>

      <div className="doc-card">
        <Table<ChronicPlanSummary>
          rowKey="id"
          loading={plansQuery.isLoading}
          dataSource={plansQuery.data ?? []}
          locale={{ emptyText: 'Chưa có bệnh nhân mạn tính nào được lập kế hoạch theo dõi' }}
          pagination={{ pageSize: 10, hideOnSinglePage: true }}
          columns={[
            {
              title: 'Bệnh nhân',
              key: 'pt',
              render: (_, p) => (
                <div>
                  <b>{p.patientName}</b> ({p.patientCode})
                  <div className="doc-muted" style={{ fontSize: 12 }}>{p.phone}</div>
                </div>
              ),
            },
            { title: 'Mã ICD-10', dataIndex: 'icd10Code', width: 110, render: (v: string) => <Tag>{v}</Tag> },
            {
              title: 'Chỉ số theo dõi',
              key: 'metrics',
              render: (_, p) => (
                <Space wrap size={4}>
                  {p.thresholds.map((t) => (
                    <Tag key={t.metric}>{t.metric}</Tag>
                  ))}
                </Space>
              ),
            },
            {
              title: 'Cảnh báo chưa xử lý',
              dataIndex: 'unhandledAlertCount',
              width: 170,
              align: 'center',
              render: (n: number) =>
                n > 0 ? <Badge count={n} showZero={false}><Tag color="error">{n} cảnh báo mới</Tag></Badge> : <Tag color="success">Ổn định</Tag>,
            },
            {
              title: 'Trạng thái',
              dataIndex: 'status',
              width: 120,
              render: (s: string) => <Tag color={s === 'ACTIVE' ? 'cyan' : 'default'}>{s}</Tag>,
            },
            {
              title: 'Thao tác',
              key: 'act',
              width: 210,
              render: (_, p) => (
                <Space>
                  <Button
                    size="small"
                    type="primary"
                    icon={<LineChartOutlined />}
                    onClick={() => {
                      setSelectedPlan(p)
                      const firstMetric = p.thresholds[0]?.metric ?? 'BP_SYS'
                      setSelectedMetric(firstMetric)
                      measureForm.setFieldsValue({ metric: firstMetric })
                    }}
                  >
                    Biểu đồ & Chỉ số
                  </Button>
                  <Button
                    size="small"
                    icon={<EditOutlined />}
                    onClick={() => {
                      setEditingPlan(p)
                      editForm.setFieldsValue({ status: p.status, thresholds: p.thresholds })
                    }}
                  >
                    Ngưỡng
                  </Button>
                </Space>
              ),
            },
          ]}
        />
      </div>

      <Drawer
        title={selectedPlan ? `Theo dõi chỉ số · ${selectedPlan.patientName} (${selectedPlan.icd10Code})` : 'Chi tiết'}
        open={!!selectedPlan}
        width={680}
        onClose={() => setSelectedPlan(null)}
      >
        {detailQuery.isLoading ? (
          <Spin />
        ) : (
          <div style={{ display: 'grid', gap: 16 }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 8 }}>
              <Select
                value={selectedMetric}
                onChange={setSelectedMetric}
                style={{ width: 260 }}
                options={(detailQuery.data?.plan.thresholds ?? []).map((t) => ({
                  value: t.metric,
                  label: METRIC_LABEL[t.metric],
                }))}
              />
              {activeRule && (
                <span className="doc-muted" style={{ fontSize: 13 }}>
                  Ngưỡng cảnh báo: <b>{activeRule.warn}</b> · Nguy hiểm: <b>{activeRule.critical}</b>
                </span>
              )}
            </div>

            <MetricChart items={chartItems} rule={activeRule} />

            {selectedPlan?.status === 'ACTIVE' && (
              <Form
                form={measureForm}
                layout="inline"
                onFinish={(v) => recordMut.mutate(v)}
                style={{ padding: 12, border: '1px solid var(--ms-border)', borderRadius: 8 }}
              >
                <Form.Item name="metric" rules={[{ required: true }]}>
                  <Select
                    style={{ width: 200 }}
                    options={(detailQuery.data?.plan.thresholds ?? []).map((t) => ({
                      value: t.metric,
                      label: METRIC_LABEL[t.metric],
                    }))}
                  />
                </Form.Item>
                <Form.Item name="value" rules={[{ required: true, message: 'Nhập giá trị' }]}>
                  <InputNumber min={0.1} max={9999} step={0.1} placeholder="Giá trị đo" />
                </Form.Item>
                <Form.Item>
                  <Button type="primary" htmlType="submit" icon={<PlusOutlined />} loading={recordMut.isPending}>
                    Ghi nhận chỉ số
                  </Button>
                </Form.Item>
              </Form>
            )}

            <Table<HealthMeasurementItem>
              rowKey="id"
              size="small"
              dataSource={[...(detailQuery.data?.measurements ?? [])].reverse()}
              pagination={{ pageSize: 6, hideOnSinglePage: true }}
              columns={[
                { title: 'Thời điểm', dataIndex: 'measuredAt', width: 130, render: (v: string) => dayjs(v).format('DD/MM HH:mm') },
                { title: 'Chỉ số', dataIndex: 'metric', width: 100 },
                { title: 'Giá trị', dataIndex: 'value', width: 85, render: (v: number) => <b>{v}</b> },
                {
                  title: 'Cảnh báo',
                  dataIndex: 'alertLevel',
                  width: 110,
                  render: (lvl: string | null) =>
                    lvl === 'CRITICAL' ? <Tag color="error">Nguy hiểm</Tag> : lvl === 'WARNING' ? <Tag color="warning">Cảnh báo</Tag> : <Tag color="success">Bình thường</Tag>,
                },
                {
                  title: 'Xử lý',
                  key: 'act',
                  render: (_, m) =>
                    !m.alertLevel ? (
                      '—'
                    ) : m.alertHandledAt ? (
                      <Tag icon={<CheckCircleOutlined />} color="cyan">
                        {m.alertAction === 'FOLLOW_UP_BOOKED' ? 'Đã hẹn tái khám' : 'Đã liên hệ'}
                      </Tag>
                    ) : (
                      <Button
                        size="small"
                        type="primary"
                        danger
                        onClick={() => {
                          setHandlingAlert(m)
                          handleForm.setFieldsValue({ alertAction: 'CONTACTED', alertNote: '' })
                        }}
                      >
                        Xử lý cảnh báo
                      </Button>
                    ),
                },
              ]}
            />
          </div>
        )}
      </Drawer>

      <Modal
        title="Xử lý cảnh báo vượt ngưỡng"
        open={!!handlingAlert}
        okText="Xác nhận đã xử lý"
        cancelText="Đóng"
        confirmLoading={handleMut.isPending}
        onOk={() => handleForm.submit()}
        onCancel={() => setHandlingAlert(null)}
        destroyOnClose
      >
        {handlingAlert && (
          <Form form={handleForm} layout="vertical" requiredMark={false} onFinish={(v) => handleMut.mutate(v)}>
            <Alert
              type={handlingAlert.alertLevel === 'CRITICAL' ? 'error' : 'warning'}
              showIcon
              style={{ marginBottom: 14 }}
              message={`Chỉ số ${handlingAlert.metric}: ${handlingAlert.value} (${dayjs(handlingAlert.measuredAt).format('DD/MM/YYYY HH:mm')})`}
            />
            <Form.Item name="alertAction" label="Hình thức xử lý" rules={[{ required: true }]}>
              <Radio.Group
                optionType="button"
                buttonStyle="solid"
                options={[
                  { value: 'CONTACTED', label: 'Đã liên hệ tư vấn' },
                  { value: 'FOLLOW_UP_BOOKED', label: 'Đã hẹn tái khám' },
                ]}
              />
            </Form.Item>
            <Form.Item name="alertNote" label="Ghi chú xử lý" rules={[{ required: true, whitespace: true, message: 'Nhập ghi chú' }]}>
              <Input.TextArea rows={3} maxLength={500} placeholder="VD: Đã gọi điện hướng dẫn điều chỉnh liều thuốc và hẹn tái khám sau 3 ngày" />
            </Form.Item>
          </Form>
        )}
      </Modal>

      <Modal
        title={editingPlan ? `Điều chỉnh kế hoạch · ${editingPlan.patientName}` : 'Điều chỉnh kế hoạch'}
        open={!!editingPlan}
        okText="Lưu thay đổi"
        cancelText="Hủy"
        confirmLoading={updatePlanMut.isPending}
        onOk={() => editForm.submit()}
        onCancel={() => setEditingPlan(null)}
        destroyOnClose
      >
        {editingPlan && (
          <Form form={editForm} layout="vertical" requiredMark={false} onFinish={(v) => updatePlanMut.mutate(v)}>
            <Form.Item name="status" label="Trạng thái kế hoạch" rules={[{ required: true }]}>
              <Select options={[{ value: 'ACTIVE', label: 'Đang theo dõi (ACTIVE)' }, { value: 'ENDED', label: 'Kết thúc theo dõi (ENDED)' }]} />
            </Form.Item>
            <Form.List name="thresholds">
              {(fields) => (
                <div style={{ display: 'grid', gap: 10 }}>
                  {fields.map((f) => {
                    const rule = editingPlan.thresholds[f.name]
                    return (
                      <div key={f.key} style={{ display: 'grid', gridTemplateColumns: '1fr 110px 110px', gap: 8, alignItems: 'center' }}>
                        <span>{rule ? METRIC_LABEL[rule.metric] : ''}</span>
                        <Form.Item name={[f.name, 'warn']} label="Cảnh báo" style={{ marginBottom: 0 }}>
                          <InputNumber min={0.1} step={0.1} style={{ width: '100%' }} />
                        </Form.Item>
                        <Form.Item name={[f.name, 'critical']} label="Nguy hiểm" style={{ marginBottom: 0 }}>
                          <InputNumber min={0.1} step={0.1} style={{ width: '100%' }} />
                        </Form.Item>
                      </div>
                    )
                  })}
                </div>
              )}
            </Form.List>
          </Form>
        )}
      </Modal>
    </div>
  )
}
