import {
  CheckCircleOutlined,
  CopyOutlined,
  DeleteOutlined,
  PlusOutlined,
  SafetyCertificateOutlined,
  SaveOutlined,
  SyncOutlined,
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
  Spin,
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
  type Intake,
  type IntakeSlot,
  type MealRelation,
  type PrescriptionItemInput,
} from '../api'
import { computePrescriptionWarnings } from '../prescriptionSafety'

interface Props {
  appointmentId: number
  allergyNote: string | null
  dateOfBirth: string | null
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
  slots: IntakeSlot[]
  relation: MealRelation | null
  minutes: number
}

const SLOT_OPTIONS: { value: IntakeSlot; label: string }[] = [
  { value: 'MORNING', label: 'Sáng' },
  { value: 'NOON', label: 'Trưa' },
  { value: 'EVENING', label: 'Tối' },
  { value: 'BEDTIME', label: 'Trước khi ngủ' },
]
const RELATION_OPTIONS: { value: MealRelation; label: string }[] = [
  { value: 'BEFORE_MEAL', label: 'Trước ăn' },
  { value: 'WITH_MEAL', label: 'Trong bữa ăn' },
  { value: 'AFTER_MEAL', label: 'Sau ăn' },
  { value: 'ANY', label: 'Không phụ thuộc bữa ăn' },
]
const hasMinutes = (r: MealRelation | null) => r === 'BEFORE_MEAL' || r === 'AFTER_MEAL'
const bedtimeOnly = (r: DraftRow) => r.slots.length === 1 && r.slots[0] === 'BEDTIME'

/** Chọn buổi mà thiếu cách uống (hoặc ngược lại): không tự đoán thay bác sĩ */
const intakeError = (r: DraftRow) =>
  bedtimeOnly(r) || (r.slots.length > 0) === (r.relation != null)
    ? null
    : r.slots.length === 0
      ? `Chọn buổi uống cho ${r.drugName}, hoặc xóa cách uống`
      : `Chọn cách uống theo bữa ăn cho ${r.drugName}`

const toIntake = (r: DraftRow): Intake | null => {
  if (bedtimeOnly(r)) return { slots: r.slots, relation: 'ANY', minutes: 0 }
  return r.slots.length > 0 && r.relation
    ? { slots: r.slots, relation: r.relation, minutes: hasMinutes(r.relation) ? r.minutes : 0 }
    : null
}

const toPayload = (rows: DraftRow[]): PrescriptionItemInput[] =>
  rows.map((r) => ({
    drugId: r.drugId,
    quantity: r.quantity,
    dosage: r.dosage.trim() || 'Theo chỉ dẫn',
    days: r.days,
    intake: toIntake(r),
  }))

export default function PrescriptionPanel({ appointmentId, allergyNote, dateOfBirth, prescription, editable }: Props) {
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
          slots: i.intake?.slots ?? [],
          relation: i.intake?.relation ?? null,
          minutes: i.intake?.minutes ?? 0,
        })),
      )
    } else {
      setRows([])
    }
    // Refetch (AI soát xong) không được xóa lý do bác sĩ đang gõ
    if (switching || isLocked) setOverrideReason(prescription?.allergyOverrideReason ?? '')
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

  const review = prescription?.aiReview
  const aiDone = !dirty && review?.status === 'DONE'
  const isChild = dateOfBirth != null && dayjs().diff(dayjs(dateOfBirth), 'year') < 18

  // Đang soát: hỏi trạng thái mỗi 4 giây, xong thì tải lại lượt khám để lấy cảnh báo
  useQuery({
    queryKey: ['doctor', 'rx-review', appointmentId],
    queryFn: async () => {
      const r = await doctorApi.prescriptionReview(appointmentId)
      if (r.status !== 'PENDING') void qc.invalidateQueries({ queryKey: ['doctor', 'visit', appointmentId] })
      return r
    },
    enabled: review?.status === 'PENDING',
    refetchInterval: 4000,
    gcTime: 0,
  })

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

  const rerunMut = useMutation({
    mutationFn: () => doctorApi.rerunPrescriptionReview(appointmentId),
    onSuccess: refreshAll,
    onError: (e) => message.error(errorMessage(e)),
  })

  // Ghi chú dị ứng đổi sau khi AI soát: tự soát lại (AC-10)
  const stale = canEdit && !dirty && review?.status === 'STALE'
  const { mutate: rerun } = rerunMut
  useEffect(() => {
    if (stale) rerun()
  }, [stale, rerun])

  /** Báo lỗi cách uống ghi dở; true = được lưu / ký */
  const intakeOk = () => {
    const err = rows.map(intakeError).find(Boolean)
    if (err) message.warning(err)
    return !err
  }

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
      const confirmWithoutAi = !aiDone
      const seenWarnings = activeWarnings.map((w) => w.message)
      if (dirtyRef.current) {
        await doctorApi.savePrescription(appointmentId, toPayload(rows))
        markDirty(false)
      }
      return doctorApi.signPrescription(appointmentId, {
        overrideReason: overrideReason.trim() || null,
        confirmWithoutAi,
        seenWarnings,
      })
    },
    onSuccess: (rx) => {
      markDirty(false)
      message.success(`Đã ký số đơn thuốc (${rx.nationalRxCode})`)
      refreshAll()
    },
    onError: (e) => {
      message.error(errorMessage(e))
      refreshAll() // backend có thể vừa thêm cảnh báo mới
    },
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
        dosage: /viên/i.test(d.unit) ? 'Mỗi lần 1 viên' : '',
        days: 5,
        slots: d.suggestedIntake?.slots ?? [],
        relation: d.suggestedIntake?.relation ?? null,
        minutes: d.suggestedIntake?.minutes ?? 0,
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
                onClick={() => intakeOk() && saveMut.mutate(toPayload(rows))}
              >
                {rows.length === 0 ? 'Xóa đơn nháp' : 'Lưu nháp đơn'}
              </Button>
            )}
            <Popconfirm
              title={aiDone ? 'Ký số đơn thuốc và chuyển sang quầy dược?' : 'AI chưa soát xong đơn này. Vẫn ký?'}
              description={
                aiDone
                  ? 'Sau khi ký số, không thể thêm/xóa/sửa dòng thuốc gốc.'
                  : 'Đơn sẽ ghi "AI chưa soát" và dược sĩ thấy ghi chú này. Sau khi ký số, không thể sửa dòng thuốc gốc.'
              }
              okText={aiDone ? 'Ký số đơn thuốc' : 'Ký khi AI chưa soát'}
              cancelText="Hủy"
              disabled={rows.length === 0 || (activeWarnings.length > 0 && !overrideReason.trim())}
              onConfirm={() => {
                const noDose = rows.find((r) => !r.dosage.trim())
                if (noDose) message.warning(`Nhập liều dùng cho ${noDose.drugName} trước khi ký`)
                else if (intakeOk()) signMut.mutate()
              }}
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
          message={isLocked ? 'Cảnh báo an toàn thuốc tại lúc ký' : 'Phát hiện cảnh báo an toàn thuốc'}
          description={
            <div>
              <ul style={{ margin: '4px 0 8px', paddingLeft: 18 }}>
                {activeWarnings.map((w, idx) => (
                  <li key={`${w.drugId}-${idx}`}>
                    {w.type === 'AI' && <Tag color="processing">AI gợi ý</Tag>}
                    {w.message}
                  </li>
                ))}
              </ul>
              {canEdit ? (
                <Input
                  value={overrideReason}
                  onChange={(e) => setOverrideReason(e.target.value)}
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

      {review && review.lateFindings.length > 0 && (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 14 }}
          message="AI phát hiện sau khi ký"
          description={
            <ul style={{ margin: 0, paddingLeft: 18 }}>
              {review.lateFindings.map((w) => <li key={w.message}>{w.message}</li>)}
            </ul>
          }
        />
      )}
      {isLocked && review?.signedWithoutAi && review.lateFindings.length === 0 && (
        <Alert
          type="info"
          showIcon
          style={{ marginBottom: 14 }}
          message={
            review.status === 'DONE'
              ? 'Đơn ký khi AI chưa soát; AI soát sau đó không phát hiện thêm vấn đề'
              : 'Đơn ký khi AI chưa soát'
          }
        />
      )}
      {canEdit && rows.length > 0 && (
        <div className="doc-muted" role="status" style={{ marginBottom: 14 }}>
          <Space wrap>
            {dirty || !review || review.status === 'NONE' ? (
              'Lưu nháp để kiểm tra tương tác, liều dùng và để AI soát đơn.'
            ) : review.status === 'PENDING' ? (
              <><Spin size="small" /> AI đang soát đơn, thường mất 1–2 phút. Bạn có thể làm việc khác.</>
            ) : (
              <>
                {review.status !== 'DONE'
                  ? review.status === 'STALE'
                    ? 'Ghi chú dị ứng đã đổi, AI chưa soát lại đơn.'
                    : 'AI chưa soát được đơn.'
                  : activeWarnings.some((w) => w.type === 'AI')
                    ? 'AI đã soát đơn.'
                    : 'AI không phát hiện thêm vấn đề. Bác sĩ vẫn cần tự kiểm tra đơn.'}
                <Button size="small" icon={<SyncOutlined />} loading={rerunMut.isPending} onClick={() => rerunMut.mutate()}>
                  Soát lại
                </Button>
              </>
            )}
          </Space>
          {isChild && <div>Bệnh nhân dưới 18 tuổi: hệ thống chưa kiểm liều trẻ em, bác sĩ tự kiểm tra liều.</div>}
        </div>
      )}

      {canEdit && (
        <Space wrap style={{ marginBottom: 14 }}>
          <Select
            showSearch
            style={{ minWidth: 420 }}
            placeholder="Tìm thuốc theo biệt dược hoặc hoạt chất..."
            loading={loadingDrugs}
            value={selectedDrugId ?? null}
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
            { title: 'Liều dùng', render: (_, i) => <>{i.dosage}{i.intakeText && <div>{i.intakeText}</div>}</> },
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
          scroll={{ x: 960 }}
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
                  placeholder="Ví dụ: Mỗi lần 1 viên"
                />
              ),
            },
            {
              title: 'Buổi và cách uống',
              width: 290,
              render: (_, r) => (
                <Space direction="vertical" size={6} style={{ width: '100%' }}>
                  <Select
                    mode="multiple"
                    style={{ width: '100%' }}
                    aria-label={`Buổi uống ${r.drugName}`}
                    placeholder="Buổi uống"
                    optionFilterProp="label"
                    options={SLOT_OPTIONS}
                    value={r.slots}
                    disabled={!canEdit}
                    onChange={(slots) => updateRow(r.key, { slots })}
                  />
                  {!bedtimeOnly(r) && (
                    <Space.Compact style={{ width: '100%' }}>
                      <Select
                        allowClear
                        style={{ flex: 1, minWidth: 0 }}
                        aria-label={`Cách uống ${r.drugName}`}
                        placeholder="Theo bữa ăn"
                        options={RELATION_OPTIONS}
                        value={r.relation}
                        disabled={!canEdit}
                        onChange={(v) => updateRow(r.key, { relation: v ?? null })}
                      />
                      {hasMinutes(r.relation) && (
                        <InputNumber
                          min={0}
                          max={120}
                          step={5}
                          style={{ width: 120 }}
                          aria-label={`Số phút ${r.drugName}`}
                          addonAfter="phút"
                          value={r.minutes}
                          disabled={!canEdit}
                          onChange={(v) => updateRow(r.key, { minutes: Number(v) || 0 })}
                        />
                      )}
                    </Space.Compact>
                  )}
                </Space>
              ),
            },
            {
              title: 'Số ngày',
              width: 160,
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
              ? 'Ghi chú cho dược sĩ (tùy chọn, hoặc bắt buộc nếu có cảnh báo an toàn)...'
              : 'Nhập lý do từ chối thuốc thay thế (bắt buộc)...'
          }
        />
      </Modal>
    </div>
  )
}
