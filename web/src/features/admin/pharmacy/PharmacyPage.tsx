import { App, Alert, Button, DatePicker, Empty, Form, Input, InputNumber, Modal, Select, Space, Table, Tabs, Tag, Typography } from 'antd'
import type { ColumnsType } from 'antd/es/table'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { errorMessage } from '@/shared/api/http'
import { pharmacyApi, type DrugRow, type PrescriptionDetail, type PrescriptionRow } from './api'
import './pharmacy.css'

const money = (v: number) => new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND' }).format(v)

export default function PharmacyPage() {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [search, setSearch] = useState('')
  const [selectedPrescription, setSelectedPrescription] = useState<number | null>(null)
  const [batchDrug, setBatchDrug] = useState<DrugRow | null>(null)
  const [adjustDrug, setAdjustDrug] = useState<DrugRow | null>(null)

  const drugsQ = useQuery({ queryKey: ['pharmacy', 'drugs', search], queryFn: () => pharmacyApi.drugs(search) })
  const alertsQ = useQuery({ queryKey: ['pharmacy', 'alerts'], queryFn: pharmacyApi.alerts })
  const prescriptionsQ = useQuery({ queryKey: ['pharmacy', 'prescriptions', search], queryFn: () => pharmacyApi.prescriptions(search, 'SIGNED') })
  const historyQ = useQuery({ queryKey: ['pharmacy', 'history'], queryFn: pharmacyApi.dispensingHistory })
  const detailQ = useQuery({
    queryKey: ['pharmacy', 'prescription', selectedPrescription],
    queryFn: () => pharmacyApi.prescription(selectedPrescription!),
    enabled: selectedPrescription !== null,
  })
  const adjustBatchesQ = useQuery({
    queryKey: ['pharmacy', 'batches', adjustDrug?.id],
    queryFn: () => pharmacyApi.batches(adjustDrug!.id),
    enabled: adjustDrug !== null,
  })

  const dispenseM = useMutation({
    mutationFn: (id: number) => pharmacyApi.dispense(id),
    onSuccess: () => {
      message.success('Đã cấp phát đơn thuốc')
      qc.invalidateQueries({ queryKey: ['pharmacy'] })
      setSelectedPrescription(null)
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const batchM = useMutation({
    mutationFn: (body: { drugId: number; batchNo: string; expiryDate: string; quantity: number; importPrice: number; supplier?: string }) => pharmacyApi.addBatch(body.drugId, body),
    onSuccess: () => {
      message.success('Đã nhập lô thuốc')
      qc.invalidateQueries({ queryKey: ['pharmacy'] })
      setBatchDrug(null)
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const adjustM = useMutation({
    mutationFn: (body: { drugId: number; batchId: number; changeQuantity: number; reason: string }) => pharmacyApi.adjust(body),
    onSuccess: () => {
      message.success('Đã điều chỉnh tồn kho')
      qc.invalidateQueries({ queryKey: ['pharmacy'] })
      setAdjustDrug(null)
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const prescriptionColumns: ColumnsType<PrescriptionRow> = [
    { title: 'Mã đơn', dataIndex: 'nationalRxCode', render: v => v || 'Chưa có mã liên thông' },
    { title: 'Lượt khám', dataIndex: 'appointmentId' },
    { title: 'Số dòng thuốc', dataIndex: 'itemCount' },
    { title: 'Trạng thái', dataIndex: 'status', render: v => <Tag color={v === 'SIGNED' ? 'blue' : v === 'DISPENSED' ? 'green' : 'default'}>{v}</Tag> },
    { title: '', key: 'action', render: (_, r) => <Button onClick={() => setSelectedPrescription(r.id)}>Mở đơn</Button> },
  ]

  const drugColumns: ColumnsType<DrugRow> = [
    { title: 'Tên thuốc', dataIndex: 'name' },
    { title: 'Hoạt chất', dataIndex: 'activeIngredient' },
    { title: 'Đơn vị', dataIndex: 'unit' },
    { title: 'Tồn khả dụng', dataIndex: 'availableQuantity', render: (v, r) => <span className={r.lowStock ? 'pharmacy-low' : ''}>{v}</span> },
    { title: 'Tồn tối thiểu', dataIndex: 'minStock' },
    { title: 'Giá bán', dataIndex: 'salePrice', render: v => money(v) },
    { title: '', key: 'action', render: (_, r) => <Space><Button onClick={() => setBatchDrug(r)}>Nhập lô</Button><Button onClick={() => setAdjustDrug(r)}>Kiểm kê</Button></Space> },
  ]

  const prescriptionsTab = (
    <div>
      <div className="pharmacy-toolbar"><Input.Search allowClear placeholder="Tìm mã đơn" value={search} onChange={e => setSearch(e.target.value)} style={{ maxWidth: 360 }} /></div>
      <Table rowKey="id" loading={prescriptionsQ.isFetching} dataSource={prescriptionsQ.data ?? []} columns={prescriptionColumns} locale={{ emptyText: <Empty description="Không có đơn chờ cấp phát" /> }} />
    </div>
  )

  const stockTab = (
    <div>
      {alertsQ.data && (
        <Space direction="vertical" style={{ width: '100%', marginBottom: 16 }}>
          {alertsQ.data.lowStock.length > 0 && <Alert type="warning" showIcon message={`${alertsQ.data.lowStock.length} thuốc dưới/ngang ngưỡng tồn tối thiểu`} />}
          {alertsQ.data.expired.length > 0 && <Alert type="error" showIcon message={`${alertsQ.data.expired.length} lô thuốc đã hết hạn`} />}
        </Space>
      )}
      <Table rowKey="id" loading={drugsQ.isFetching} dataSource={drugsQ.data ?? []} columns={drugColumns} locale={{ emptyText: <Empty description="Không có thuốc" /> }} />
    </div>
  )

  const historyTab = (
    <Table rowKey="id" loading={historyQ.isFetching} dataSource={historyQ.data ?? []} columns={prescriptionColumns.map(c => c.key === 'action' ? { ...c, render: undefined } : c)} />
  )

  return (
    <div className="admin-page">
      <header className="admin-head">
        <div><h1>Dược sĩ</h1><p>Cấp phát đơn, quản lý tồn kho theo lô và bán thuốc không kê đơn.</p></div>
      </header>
      <div className="admin-fill">
        <Tabs items={[
          { key: 'prescriptions', label: 'Đơn chờ cấp', children: prescriptionsTab },
          { key: 'stock', label: 'Tồn kho', children: stockTab },
          { key: 'otc', label: 'Bán không kê đơn', children: <OverTheCounterPanel drugs={drugsQ.data ?? []} /> },
          { key: 'history', label: 'Lịch sử cấp phát', children: historyTab },
          { key: 'purchase', label: 'Đề nghị mua hàng', children: <PurchasePanel /> },
        ]} />
      </div>

      <Modal open={selectedPrescription !== null} title="Chi tiết đơn thuốc" width={760} onCancel={() => setSelectedPrescription(null)} footer={[
        <Button key="close" onClick={() => setSelectedPrescription(null)}>Đóng</Button>,
        <Button key="dispense" type="primary" loading={dispenseM.isPending} disabled={!detailQ.data || detailQ.data.status !== 'SIGNED'} onClick={() => selectedPrescription !== null && dispenseM.mutate(selectedPrescription)}>Xác nhận cấp phát</Button>,
      ]}>
        {detailQ.isLoading ? <Typography.Text>Đang tải...</Typography.Text> : detailQ.data ? <PrescriptionDetailView detail={detailQ.data} /> : <Empty />}
      </Modal>

      <BatchModal drug={batchDrug} onClose={() => setBatchDrug(null)} onSubmit={(body) => batchM.mutate(body)} loading={batchM.isPending} />
      <AdjustModal drug={adjustDrug} batches={adjustBatchesQ.data ?? []} onClose={() => setAdjustDrug(null)} onSubmit={(body) => adjustM.mutate(body)} loading={adjustM.isPending} />
    </div>
  )
}

function PrescriptionDetailView({ detail }: { detail: PrescriptionDetail }) {
  const columns: ColumnsType<PrescriptionDetail['items'][number]> = [
    { title: 'Thuốc', dataIndex: 'drugName' },
    { title: 'Số lượng', dataIndex: 'quantity' },
    { title: 'Liều dùng', render: (_, r) => <>{r.dosage}{r.intakeText && <div>{r.intakeText}</div>}</> },
    { title: 'Số ngày', dataIndex: 'days' },
    { title: 'Thay thế', render: (_, r) => r.substituteDrugName ? `${r.substituteDrugName} — ${r.substituteStatus}` : 'Không' },
  ]
  const { warnings, overrideReason, aiReview } = detail
  const list = (ws: typeof warnings) => (
    <ul style={{ margin: 0, paddingLeft: 18 }}>
      {ws.map((w) => <li key={w.message}>{w.type === 'AI' && 'AI gợi ý: '}{w.message}</li>)}
    </ul>
  )
  return (
    <Space direction="vertical" style={{ width: '100%' }}>
      {warnings.length > 0 && (
        <Alert type="warning" showIcon message="Đơn được ký kèm cảnh báo an toàn thuốc"
          description={<>{list(warnings)}{overrideReason && <div><b>Lý do của bác sĩ:</b> {overrideReason}</div>}</>} />
      )}
      {aiReview.lateFindings.length > 0 ? (
        <Alert type="warning" showIcon message="AI phát hiện sau khi ký" description={list(aiReview.lateFindings)} />
      ) : aiReview.signedWithoutAi && aiReview.status !== 'DONE' && (
        <Alert type="info" showIcon message="AI chưa soát đơn này" />
      )}
      <Table rowKey="id" size="small" pagination={false} dataSource={detail.items} columns={columns} />
    </Space>
  )
}

function BatchModal({ drug, onClose, onSubmit, loading }: { drug: DrugRow | null; onClose: (body?: never) => void; onSubmit: (body: { drugId: number; batchNo: string; expiryDate: string; quantity: number; importPrice: number; supplier?: string }) => void; loading: boolean }) {
  const [form] = Form.useForm()
  return <Modal open={!!drug} title={drug ? `Nhập lô — ${drug.name}` : ''} onCancel={() => onClose()} onOk={() => form.validateFields().then(v => onSubmit({ drugId: drug!.id, batchNo: v.batchNo, expiryDate: v.expiryDate.format('YYYY-MM-DD'), quantity: v.quantity, importPrice: v.importPrice, supplier: v.supplier }))} confirmLoading={loading}>
    <Form form={form} layout="vertical">
      <Form.Item name="batchNo" label="Số lô" rules={[{ required: true }]}><Input maxLength={30} /></Form.Item>
      <Form.Item name="expiryDate" label="Hạn dùng" rules={[{ required: true }]}><DatePicker style={{ width: '100%' }} /></Form.Item>
      <Form.Item name="quantity" label="Số lượng" rules={[{ required: true }]}><InputNumber min={0} style={{ width: '100%' }} /></Form.Item>
      <Form.Item name="importPrice" label="Giá nhập" rules={[{ required: true }]}><InputNumber min={0} style={{ width: '100%' }} /></Form.Item>
      <Form.Item name="supplier" label="Nhà cung cấp"><Input maxLength={200} /></Form.Item>
    </Form>
  </Modal>
}

function AdjustModal({ drug, batches, onClose, onSubmit, loading }: { drug: DrugRow | null; batches: import('./api').BatchRow[]; onClose: () => void; onSubmit: (body: { drugId: number; batchId: number; changeQuantity: number; reason: string }) => void; loading: boolean }) {
  const [form] = Form.useForm()
  return <Modal open={!!drug} title={drug ? `Kiểm kê — ${drug.name}` : ''} onCancel={onClose} onOk={() => form.validateFields().then(v => onSubmit({ drugId: drug!.id, batchId: v.batchId, changeQuantity: v.changeQuantity, reason: v.reason }))} confirmLoading={loading}>
    <Form form={form} layout="vertical">
      <Form.Item name="batchId" label="Lô thuốc" rules={[{ required: true, message: 'Chọn lô' }]}>
        <Select options={batches.map(b => ({ value: b.id, label: `${b.batchNo} — tồn ${b.quantity} — hết hạn ${b.expiryDate}` }))} />
      </Form.Item>
      <Form.Item name="changeQuantity" label="Chênh lệch (+/−)" rules={[{ required: true, message: 'Nhập chênh lệch' }]}>
        <InputNumber style={{ width: '100%' }} />
      </Form.Item>
      <Form.Item name="reason" label="Lý do" rules={[{ required: true, whitespace: true, message: 'Nhập lý do' }]}>
        <Input.TextArea maxLength={255} />
      </Form.Item>
    </Form>
  </Modal>
}

function OverTheCounterPanel({ drugs }: { drugs: DrugRow[] }) {
  const [form] = Form.useForm()
  const { message } = App.useApp()
  const mutation = useMutation({ mutationFn: pharmacyApi.overTheCounterSale, onSuccess: r => { message.success(`Đã tạo hóa đơn ${r.invoiceNo} — trạng thái UNPAID`); form.resetFields() }, onError: e => message.error(errorMessage(e)) })
  return <Form form={form} layout="vertical" onFinish={v => mutation.mutate({ patientId: v.patientId || undefined, items: v.items })}>
    <Form.Item name="patientId" label="Mã bệnh nhân (tùy chọn)"><InputNumber min={1} style={{ width: 240 }} /></Form.Item>
    <Form.List name="items" initialValue={[{ quantity: 1 }]}>
      {(fields, operations) => (
        <>
          <Space direction="vertical" style={{ width: '100%' }}>
            {fields.map(field => (
              <Space key={field.key} align="baseline">
                <Form.Item name={[field.name, 'drugId']} rules={[{ required: true, message: 'Chọn thuốc' }]}>
                  <Select style={{ width: 300 }} options={drugs.map(d => ({ value: d.id, label: `${d.name} — tồn ${d.availableQuantity}` }))} showSearch optionFilterProp="label" />
                </Form.Item>
                <Form.Item name={[field.name, 'quantity']} rules={[{ required: true }]}><InputNumber min={1} /></Form.Item>
                <Button danger onClick={() => operations.remove(field.name)}>Xóa</Button>
              </Space>
            ))}
          </Space>
          <Button onClick={() => operations.add({ quantity: 1 })}>Thêm thuốc</Button>
        </>
      )}
    </Form.List>
    <Button type="primary" htmlType="submit" loading={mutation.isPending}>Tạo hóa đơn bán lẻ</Button>
  </Form>
}

function PurchasePanel() {
  const [form] = Form.useForm()
  const qc = useQueryClient()
  const { message } = App.useApp()
  const drugsQ = useQuery({ queryKey: ['pharmacy', 'drugs-all'], queryFn: () => pharmacyApi.drugs('', undefined) })
  const purchaseQ = useQuery({ queryKey: ['pharmacy', 'purchases'], queryFn: pharmacyApi.purchases })
  const mutation = useMutation({ mutationFn: pharmacyApi.purchase, onSuccess: () => { message.success('Đã lưu đề nghị mua hàng'); qc.invalidateQueries({ queryKey: ['pharmacy', 'purchases'] }); form.resetFields() }, onError: e => message.error(errorMessage(e)) })
  const columns: ColumnsType<{ id: number; drugName: string; quantity: number; status: string; note: string | null }> = [
    { title: 'Thuốc', dataIndex: 'drugName' }, { title: 'Số lượng', dataIndex: 'quantity' }, { title: 'Trạng thái', dataIndex: 'status' }, { title: 'Ghi chú', dataIndex: 'note' },
  ]
  return <><Form form={form} layout="inline" onFinish={v => mutation.mutate(v)}><Form.Item name="drugId" rules={[{ required: true }]}><Select style={{ width: 260 }} placeholder="Chọn thuốc" options={(drugsQ.data ?? []).map(d => ({ value: d.id, label: d.name }))} /></Form.Item><Form.Item name="quantity" rules={[{ required: true }]}><InputNumber min={1} placeholder="Số lượng" /></Form.Item><Form.Item name="note"><Input maxLength={255} placeholder="Ghi chú" /></Form.Item><Button type="primary" htmlType="submit" loading={mutation.isPending}>Tạo đề nghị</Button></Form><Table rowKey="id" style={{ marginTop: 16 }} loading={purchaseQ.isFetching} dataSource={purchaseQ.data ?? []} columns={columns} /></>
}
