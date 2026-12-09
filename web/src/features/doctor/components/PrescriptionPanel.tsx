import {
  CheckCircleOutlined,
  CopyOutlined,
  DeleteOutlined,
  PlusOutlined,
  SafetyCertificateOutlined,
  SaveOutlined,
} from '@ant-design/icons'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  Alert,
  App,
  Button,
  Empty,
  Input,
  InputNumber,
  Modal,
  Popconfirm,
  Select,
  Space,
  Table,
  Tag,
} from 'antd'
import dayjs from 'dayjs'
import { useEffect, useMemo, useRef, useState } from 'react'
import { errorMessage } from '@/shared/api/http'
import {
  doctorApi,
  type DoctorPrescriptionView,
  type DrugOption,
  type PrescriptionItemInput,
} from '../api'
import { computePrescriptionWarnings } from '../prescriptionSafety'

interface Props {
  appointmentId: number
  allergyNote: string | null
  prescription: DoctorPrescriptionView | null
  editable: boolean
}

interface DraftRow {
  key: string
  drugId: number
  drugName: string
  activeIngredient: string
  unit: string
  quantity: number
  dosage: string
  days: number
}

export default function PrescriptionPanel({ appointmentId, allergyNote, prescription, editable }: Props) {
  const { message } = App.useApp()
  const qc = useQueryClient()

  const isLocked = prescription != null && prescription.status !== 'DRAFT'
  const canEdit = editable && !isLocked
  const hasSavedDraftItems = prescription != null && prescription.status === 'DRAFT' && prescription.items.length > 0

  const [rows, setRows] = useState<DraftRow[]>([])
  const [dirty, setDirty] = useState(false)
  const dirtyRef = useRef(false)
  const hydratedApptId = useRef<number | null>(null)
  const [selectedDrugId, setSelectedDrugId] = useState<number | undefined>()
  const [overrideReason, setOverrideReason] = useState('')
  const [copyModalOpen, setCopyModalOpen] = useState(false)
  const [rejectItem, setRejectItem] = useState<{ rxId: number; itemId: number; approve: boolean } | null>(null)
  const [decisionNote, setDecisionNote] = useState('')

  const markDirty = (val: boolean) => {
    dirtyRef.current = val
    setDirty(val)
  }

  useEffect(() => {
    const switching = hydratedApptId.current !== appointmentId
    if (!switching && dirtyRef.current && !isLocked) {
      return
    }
    hydratedApptId.current = appointmentId
    markDirty(false)
    if (prescription) {
      setRows(
        prescription.items.map((i) => ({
          key: `${i.id}-${i.drugId}`,
          drugId: i.drugId,
          drugName: i.drugName,
          activeIngredient: i.activeIngredient,
          unit: i.unit,
          quantity: i.quantity,
          dosage: i.dosage,
          days: i.days,
        })),
      )
      setOverrideReason(prescription.allergyOverrideReason ?? '')
    } else {
      setRows([])
      setOverrideReason('')
    }
  }, [appointmentId, prescription, isLocked])

  const { data: drugs, isLoading: loadingDrugs } = useQuery({
    queryKey: ['doctor', 'drugs'],
    queryFn: () => doctorApi.drugs(),
  })

  const { data: historyRx, isLoading: loadingHistory } = useQuery({
    queryKey: ['doctor', 'rx-history', appointmentId],
    queryFn: () => doctorApi.prescriptionHistory(appointmentId),
    enabled: copyModalOpen,
  })

  const activeWarnings = useMemo(() => {
    if (!dirty && prescription && prescription.warnings) {
      return prescription.warnings
    }
    return computePrescriptionWarnings(rows, allergyNote)
  }, [dirty, prescription, rows, allergyNote])

  const refreshAll = () => {
    qc.invalidateQueries({ queryKey: ['doctor', 'visit', appointmentId] })
    qc.invalidateQueries({ queryKey: ['doctor', 'substitutions'] })
  }

  const saveMut = useMutation({
    mutationFn: (items: PrescriptionItemInput[]) =>
      items.length === 0
        ? doctorApi.clearPrescriptionDraft(appointmentId).then(() => null)
        : doctorApi.savePrescription(appointmentId, items),
    onSuccess: (res) => {
      markDirty(false)
      message.success(res == null ? 'Đã xóa đơn thuốc nháp' : 'Đã lưu nháp đơn thuốc')
      refreshAll()
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const copyMut = useMutation({
    mutationFn: (sourceId: number) => doctorApi.copyPrescription(appointmentId, sourceId),
    onSuccess: () => {
      markDirty(false)
      message.success('Đã sao chép thuốc từ đơn cũ vào đơn nháp')
      setCopyModalOpen(false)
      refreshAll()
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const signMut = useMutation({
    mutationFn: async () => {
      const payload: PrescriptionItemInput[] = rows.map((r) => ({
        drugId: r.drugId,
        quantity: r.quantity,
        dosage: r.dosage.trim(),
        days: r.days,
      }))
      await doctorApi.savePrescription(appointmentId, payload)
      return doctorApi.signPrescription(appointmentId, overrideReason.trim() || null)
    },
    onSuccess: (rx) => {
      markDirty(false)
      message.success(`Đã ký số đơn thuốc (${rx.nationalRxCode})`)
      refreshAll()
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const subDecisionMut = useMutation({
    mutationFn: ({ rxId, itemId, approve, note }: { rxId: number; itemId: number; approve: boolean; note?: string }) =>
      doctorApi.decideSubstitution(rxId, itemId, approve, note),
    onSuccess: (_, vars) => {
      message.success(vars.approve ? 'Đã duyệt thuốc thay thế' : 'Đã từ chối đề xuất thay thế')
      setRejectItem(null)
      setDecisionNote('')
      refreshAll()
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const addDrug = (d: DrugOption) => {
    markDirty(true)
    setRows((prev) => [
      ...prev,
      {
        key: `${Date.now()}-${d.id}`,
        drugId: d.id,
        drugName: d.name,
        activeIngredient: d.activeIngredient,
        unit: d.unit,
        quantity: 10,
        dosage: 'Sáng 1, tối 1 sau ăn',
        days: 5,
      },
    ])
    setSelectedDrugId(undefined)
  }

  const updateRow = (key: string, patch: Partial<DraftRow>) => {
    markDirty(true)
    setRows((prev) => prev.map((r) => (r.key === key ? { ...r, ...patch } : r)))
  }

  const removeRow = (key: string) => {
    markDirty(true)
    setRows((prev) => prev.filter((x) => x.key !== key))
  }

  return (
    <div className="doc-card">
      <div className="doc-toolbar" style={{ marginBottom: 12 }}>
        <Space wrap>
          <h2 style={{ margin: 0 }}>Đơn thuốc điện tử (D2)</h2>
          {prescription && (prescription.status !== 'DRAFT' || prescription.items.length > 0) && (
            <Tag color={prescription.status === 'DRAFT' ? 'warning' : 'success'}>
              {prescription.status === 'DRAFT'
                ? 'Đang kê nháp'
                : prescription.status === 'SIGNED'
                  ? `Đã ký số · ${prescription.nationalRxCode}`
                  : `Đã cấp phát · ${prescription.nationalRxCode}`}
            </Tag>
          )}
        </Space>
        {canEdit && (
          <Space wrap>
            <Button icon={<CopyOutlined />} onClick={() => setCopyModalOpen(true)}>
              Sao chép đơn cũ
            </Button>
            {(rows.length > 0 || hasSavedDraftItems) && (
              <Button
                icon={rows.length === 0 ? <DeleteOutlined /> : <SaveOutlined />}
                danger={rows.length === 0}
                loading={saveMut.isPending}
                onClick={() =>
                  saveMut.mutate(
                    rows.map((r) => ({
                      drugId: r.drugId,
                      quantity: r.quantity,
                      dosage: r.dosage.trim() || 'Theo chỉ dẫn',
                      days: r.days,
                    })),
                  )
                }
              >
                {rows.length === 0 ? 'Xóa đơn nháp' : 'Lưu nháp đơn'}
              </Button>
            )}
            <Popconfirm
              title="Ký số đơn thuốc và chuyển sang quầy dược?"
              description="Sau khi ký số, không thể thêm/xóa/sửa dòng thuốc gốc."
              okText="Ký số đơn thuốc"
              cancelText="Hủy"
              disabled={rows.length === 0 || (activeWarnings.length > 0 && !overrideReason.trim())}
              onConfirm={() => signMut.mutate()}
            >
              <Button
                type="primary"
                icon={<SafetyCertificateOutlined />}
                loading={signMut.isPending}
                disabled={rows.length === 0 || (activeWarnings.length > 0 && !overrideReason.trim())}
              >
                Ký số đơn thuốc
              </Button>
            </Popconfirm>
          </Space>
        )}
      </div>

      {activeWarnings.length > 0 && (
        <Alert
          type="error"
          showIcon
          style={{ marginBottom: 14 }}
          message="Phát hiện cảnh báo an toàn thuốc (Dị ứng / Trùng hoạt chất)"
          description={
            <div>
              <ul style={{ margin: '4px 0 8px', paddingLeft: 18 }}>
                {activeWarnings.map((w, idx) => (
                  <li key={`${w.drugId}-${idx}`}>{w.message}</li>
                ))}
              </ul>
              {canEdit ? (
                <Input
                  value={overrideReason}
                  onChange={(e) => {
                    markDirty(true)
                    setOverrideReason(e.target.value)
                  }}
                  maxLength={500}
                  placeholder="Bắt buộc gỡ thuốc gây cảnh báo HOẶC nhập lý do xác nhận ngoại lệ lâm sàng tại đây mới được ký số..."
                />
              ) : (
                prescription?.allergyOverrideReason && (
                  <div><b>Ghi chú xác nhận lâm sàng khi ký:</b> {prescription.allergyOverrideReason}</div>
                )
              )}
            </div>
          }
        />
      )}

      {canEdit && (
        <Space wrap style={{ marginBottom: 14 }}>
          <Select
            showSearch
            style={{ minWidth: 420 }}
            placeholder="Tìm thuốc theo biệt dược hoặc hoạt chất..."
            loading={loadingDrugs}
            value={selectedDrugId}
            optionFilterProp="label"
            onChange={(id) => {
              const found = drugs?.find((x) => x.id === id)
              if (found) addDrug(found)
            }}
            options={(drugs ?? []).map((d) => ({
              value: d.id,
              label: `${d.name} (${d.activeIngredient}) · Tồn khả dụng: ${d.availableQuantity} ${d.unit}`,
            }))}
          />
        </Space>
      )}

      {isLocked && prescription && prescription.id != null ? (
        <Table
          rowKey="id"
          pagination={false}
          dataSource={prescription.items}
          columns={[
            {
              title: 'Thuốc kê',
              render: (_, i) => (
                <div>
                  <b>{i.drugName}</b> <span className="doc-muted">({i.activeIngredient})</span>
                </div>
              ),
            },
            { title: 'Số lượng', render: (_, i) => `${i.quantity} ${i.unit}`, width: 120 },
            { title: 'Liều dùng', dataIndex: 'dosage' },
            { title: 'Số ngày', render: (_, i) => `${i.days} ngày`, width: 100 },
            {
              title: 'Đề xuất thay thế từ Dược sĩ',
              render: (_, i) => {
                if (!i.substituteStatus) return <span className="doc-muted">—</span>
                return (
                  <Space direction="vertical" size={4}>
                    <div>
                      Đề xuất: <b>{i.substituteDrugName}</b>{' '}
                      <Tag
                        color={
                          i.substituteStatus === 'APPROVED'
                            ? 'success'
                            : i.substituteStatus === 'REJECTED'
                              ? 'error'
                              : 'warning'
                        }
                      >
                        {i.substituteStatus === 'APPROVED'
                          ? 'Đã duyệt'
                          : i.substituteStatus === 'REJECTED'
                            ? 'Đã từ chối'
                            : 'Chờ bác sĩ duyệt'}
                      </Tag>
                    </div>
                    {i.substituteNote && <div className="doc-muted">Ghi chú: {i.substituteNote}</div>}
                    {i.substituteStatus === 'PENDING' && prescription.status === 'SIGNED' && prescription.id != null && (
                      <Space size="small">
                        <Button
                          size="small"
                          type="primary"
                          icon={<CheckCircleOutlined />}
                          onClick={() => {
                            setRejectItem({ rxId: prescription.id!, itemId: i.id, approve: true })
                            setDecisionNote('')
                          }}
                        >
                          Duyệt
                        </Button>
                        <Button
                          size="small"
                          danger
                          onClick={() => {
                            setRejectItem({ rxId: prescription.id!, itemId: i.id, approve: false })
                            setDecisionNote('')
                          }}
                        >
                          Từ chối
                        </Button>
                      </Space>
                    )}
                  </Space>
                )
              },
            },
          ]}
        />
      ) : rows.length === 0 ? (
        <Empty
          description={
            hasSavedDraftItems
              ? 'Đã xóa các thuốc trên màn hình — bấm "Xóa đơn nháp" ở góc phải để hủy đơn nháp hiện tại'
              : 'Chưa kê thuốc cho lượt khám này'
          }
        />
      ) : (
        <Table
          rowKey="key"
          pagination={false}
          dataSource={rows}
          columns={[
            {
              title: 'Thuốc & Hoạt chất',
              render: (_, r) => (
                <div>
                  <b>{r.drugName}</b> <span className="doc-muted">({r.activeIngredient})</span>
                </div>
              ),
            },
            {
              title: 'Số lượng',
              width: 150,
              render: (_, r) => (
                <Space size={6}>
                  <InputNumber
                    min={1}
                    value={r.quantity}
                    disabled={!canEdit}
                    onChange={(v) => updateRow(r.key, { quantity: Number(v) || 1 })}
                    style={{ width: 84 }}
                  />
                  <span>{r.unit}</span>
                </Space>
              ),
            },
            {
              title: 'Liều dùng / Cách dùng',
              render: (_, r) => (
                <Input
                  value={r.dosage}
                  maxLength={100}
                  disabled={!canEdit}
                  onChange={(e) => updateRow(r.key, { dosage: e.target.value })}
                  placeholder="Ví dụ: Sáng 1 viên, tối 1 viên sau ăn"
                />
              ),
            },
            {
              title: 'Số ngày',
              width: 120,
              render: (_, r) => (
                <InputNumber
                  min={1}
                  max={365}
                  value={r.days}
                  disabled={!canEdit}
                  onChange={(v) => updateRow(r.key, { days: Number(v) || 1 })}
                  addonAfter="ngày"
                />
              ),
            },
            ...(canEdit
              ? [
                  {
                    title: '',
                    width: 60,
                    render: (_: unknown, r: DraftRow) => (
                      <Button
                        type="text"
                        danger
                        icon={<DeleteOutlined />}
                        onClick={() => removeRow(r.key)}
                        aria-label="Xóa thuốc"
                      />
                    ),
                  },
                ]
              : []),
          ]}
        />
      )}

      <Modal
        open={copyModalOpen}
        title="Sao chép từ đơn thuốc cũ của bệnh nhân"
        onCancel={() => setCopyModalOpen(false)}
        footer={null}
        width={720}
      >
        {loadingHistory ? (
          <Empty description="Đang tải đơn thuốc cũ..." />
        ) : !historyRx || historyRx.length === 0 ? (
          <Empty description="Bệnh nhân chưa có đơn thuốc đã ký ở các lần khám trước" />
        ) : (
          <Table
            rowKey="id"
            size="small"
            pagination={false}
            dataSource={historyRx}
            columns={[
              { title: 'Ngày khám', render: (_, h) => dayjs(h.visitDate).format('DD/MM/YYYY'), width: 110 },
              { title: 'Bác sĩ kê', render: (_, h) => h.doctorName ?? '—', width: 150 },
              {
                title: 'Danh sách thuốc',
                render: (_, h) => h.items.map((i) => `${i.drugName} (${i.quantity} ${i.unit})`).join(', '),
              },
              {
                title: '',
                width: 120,
                render: (_, h) => (
                  <Button
                    size="small"
                    type="primary"
                    icon={<PlusOutlined />}
                    loading={copyMut.isPending}
                    onClick={() => copyMut.mutate(h.id)}
                  >
                    Áp dụng
                  </Button>
                ),
              },
            ]}
          />
        )}
      </Modal>

      <Modal
        open={rejectItem != null}
        title={rejectItem?.approve ? 'Xác nhận duyệt thuốc thay thế' : 'Từ chối thuốc thay thế'}
        onCancel={() => setRejectItem(null)}
        okText={rejectItem?.approve ? 'Duyệt thay thế' : 'Từ chối'}
        okButtonProps={{ danger: !rejectItem?.approve }}
        confirmLoading={subDecisionMut.isPending}
        onOk={() => {
          if (!rejectItem) return
          if (!rejectItem.approve && !decisionNote.trim()) {
            message.warning('Vui lòng nhập lý do từ chối')
            return
          }
          subDecisionMut.mutate({
            rxId: rejectItem.rxId,
            itemId: rejectItem.itemId,
            approve: rejectItem.approve,
            note: decisionNote.trim(),
          })
        }}
      >
        <Input.TextArea
          rows={3}
          maxLength={500}
          value={decisionNote}
          onChange={(e) => setDecisionNote(e.target.value)}
          placeholder={
            rejectItem?.approve
              ? 'Ghi chú cho dược sĩ (tùy chọn, hoặc bắt buộc nếu có cảnh báo dị ứng)...'
              : 'Nhập lý do từ chối thuốc thay thế (bắt buộc)...'
          }
        />
      </Modal>
    </div>
  )
}
