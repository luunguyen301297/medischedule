import {
  ArrowLeftOutlined,
  CheckCircleOutlined,
  HeartOutlined,
  LockOutlined,
  SaveOutlined,
  SwapOutlined,
} from '@ant-design/icons'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  Alert,
  App,
  AutoComplete,
  Button,
  DatePicker,
  Empty,
  Form,
  Input,
  Popconfirm,
  Result,
  Space,
  Spin,
  Table,
  Tabs,
  Tag,
} from 'antd'
import dayjs, { type Dayjs } from 'dayjs'
import { useEffect, useRef, useState } from 'react'
import { useNavigate, useParams } from 'react-router'
import { authApi } from '@/features/auth'
import { errorMessage, fieldErrors } from '@/shared/api/http'
import { doctorApi, type DoctorSignedRecord, type SaveRecordRequest } from '../api'
import CarePlanModal from '../components/CarePlanModal'
import LabOrdersPanel from '../components/LabOrdersPanel'
import PrescriptionPanel from '../components/PrescriptionPanel'
import RecordTranscriptModal from '../components/RecordTranscriptModal'
import TransferModal from '../components/TransferModal'
import { CARE_METRIC_LABEL, ICD10_CATALOG } from '../icd10'

interface ClinicalFormValues {
  bp?: string
  pulse?: string
  temp?: string
  spo2?: string
  weight?: string
  symptoms?: string
  medicalHistory?: string
  icd10Code?: string
  diagnosis?: string
  advice?: string
  followUpDate?: Dayjs | null
}

export default function VisitPage() {
  const { appointmentId } = useParams()
  const id = Number(appointmentId)
  const navigate = useNavigate()
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [form] = Form.useForm<ClinicalFormValues>()

  const [carePlanOpen, setCarePlanOpen] = useState(false)
  const [transferOpen, setTransferOpen] = useState(false)
  const [previewRecord, setPreviewRecord] = useState<DoctorSignedRecord | null>(null)
  const hydratedVisitId = useRef<number | null>(null)
  const dirtyRecord = useRef(false)

  const { data: me } = useQuery({ queryKey: ['me'], queryFn: authApi.me })
  const { data, isLoading, isError, error } = useQuery({
    queryKey: ['doctor', 'visit', id],
    queryFn: () => doctorApi.visit(id),
    enabled: Number.isInteger(id) && id > 0,
  })

  useEffect(() => {
    if (!data) return
    const switchingVisit = hydratedVisitId.current !== id
    const lockedOnServer = data.record.signedAt != null
    // Không ghi đè dữ liệu lâm sàng bác sĩ đang gõ dở khi các tab CLS / Đơn thuốc / CarePlan refetch
    if (!switchingVisit && dirtyRecord.current && !lockedOnServer) {
      return
    }
    hydratedVisitId.current = id
    dirtyRecord.current = false
    const r = data.record
    form.setFieldsValue({
      bp: r.vitals.bp ?? '',
      pulse: r.vitals.pulse ?? '',
      temp: r.vitals.temp ?? '',
      spo2: r.vitals.spo2 ?? '',
      weight: r.vitals.weight ?? '',
      symptoms: r.symptoms ?? data.visit.symptoms ?? '',
      medicalHistory: r.medicalHistory ?? '',
      icd10Code: r.icd10Code ?? '',
      diagnosis: r.diagnosis ?? '',
      advice: r.advice ?? '',
      followUpDate: r.followUpDate ? dayjs(r.followUpDate) : null,
    })
  }, [data, id, form])

  const buildPayload = (vals: ClinicalFormValues): SaveRecordRequest => ({
    symptoms: vals.symptoms?.trim() || null,
    medicalHistory: vals.medicalHistory?.trim() || null,
    vitals: {
      bp: vals.bp?.trim() || null,
      pulse: vals.pulse?.trim() || null,
      temp: vals.temp?.trim() || null,
      spo2: vals.spo2?.trim() || null,
      weight: vals.weight?.trim() || null,
    },
    icd10Code: vals.icd10Code?.trim().toUpperCase() || null,
    diagnosis: vals.diagnosis?.trim() || null,
    advice: vals.advice?.trim() || null,
    followUpDate: vals.followUpDate ? vals.followUpDate.format('YYYY-MM-DD') : null,
  })

  const applyBackendFieldErrors = (e: unknown) => {
    const fe = fieldErrors(e)
    if (fe) {
      form.setFields(
        Object.entries(fe).map(([name, msg]) => ({
          name: name as keyof ClinicalFormValues,
          errors: [msg],
        })),
      )
    }
  }

  const saveDraftMut = useMutation({
    mutationFn: async () => {
      const vals = await form.validateFields()
      return doctorApi.saveRecord(id, buildPayload(vals))
    },
    onSuccess: () => {
      dirtyRecord.current = false
      message.success('Đã lưu nháp bệnh án')
      qc.invalidateQueries({ queryKey: ['doctor', 'visit', id] })
    },
    onError: (e) => {
      if (e && typeof e === 'object' && 'errorFields' in e) return
      applyBackendFieldErrors(e)
      message.error(errorMessage(e))
    },
  })

  const completeMut = useMutation({
    mutationFn: async () => {
      const vals = await form.validateFields()
      const missing: { name: keyof ClinicalFormValues; errors: string[] }[] = []
      if (!vals.icd10Code?.trim()) missing.push({ name: 'icd10Code', errors: ['Bắt buộc nhập mã ICD-10 khi ký bệnh án'] })
      if (!vals.diagnosis?.trim()) missing.push({ name: 'diagnosis', errors: ['Bắt buộc nhập chẩn đoán khi ký bệnh án'] })
      if (missing.length > 0) {
        form.setFields(missing)
        throw new Error('Vui lòng nhập đầy đủ Mã ICD-10 và Chẩn đoán trước khi ký bệnh án')
      }
      await doctorApi.saveRecord(id, buildPayload(vals))
      return doctorApi.completeVisit(id)
    },
    onSuccess: () => {
      message.success('Đã ký bệnh án và hoàn tất lượt khám')
      qc.invalidateQueries({ queryKey: ['doctor', 'visit', id] })
      qc.invalidateQueries({ queryKey: ['doctor', 'queue'] })
      navigate('/doctor/queue')
    },
    onError: (e) => {
      if (e && typeof e === 'object' && 'errorFields' in e) return
      applyBackendFieldErrors(e)
      if (e instanceof Error && !(e as { response?: unknown }).response) {
        message.error(e.message)
      } else {
        message.error(errorMessage(e))
      }
    },
  })

  if (!Number.isInteger(id) || id <= 0 || isError) {
    return (
      <div className="doc-page">
        <Result
          status="error"
          title={!Number.isInteger(id) || id <= 0 ? 'Mã lượt khám không hợp lệ' : errorMessage(error)}
          extra={<Button onClick={() => navigate('/doctor/queue')}>Về Hàng đợi</Button>}
        />
      </div>
    )
  }

  if (isLoading || !data) {
    return (
      <div className="doc-page" style={{ alignItems: 'center', paddingTop: 64 }}>
        <Spin size="large" />
      </div>
    )
  }

  const { visit, patient, record, labOrders, prescription, carePlans, previousVisits } = data
  const isOwnerDoctor = me?.role === 'DOCTOR' && me.id === visit.doctorUserId
  const isInProgress = visit.status === 'IN_PROGRESS'
  const isSigned = record.signedAt != null
  const editable = isOwnerDoctor && isInProgress && !isSigned
  const hasSignedPrescription = prescription != null && prescription.status !== 'DRAFT'
  const isTodayVisit = dayjs(visit.visitDate).isSame(dayjs(), 'day')
  const canTransfer = editable && !hasSignedPrescription && isTodayVisit
  const canRecordLab = (isOwnerDoctor || me?.role === 'ADMIN') && !isSigned && visit.status !== 'CANCELLED'
  const bhytExpired = patient.bhytValidTo != null && dayjs(patient.bhytValidTo).isBefore(dayjs(), 'day')

  return (
    <div className="doc-page">
      <div className="doc-head">
        <Space wrap>
          <Button icon={<ArrowLeftOutlined />} onClick={() => navigate('/doctor/queue')}>
            Hàng đợi
          </Button>
          <div>
            <h1 style={{ margin: 0 }}>
              Phiên khám bệnh — {patient.fullName} ({patient.patientCode})
            </h1>
            <p>
              Mã lịch {visit.bookingCode} · Ngày {dayjs(visit.visitDate).format('DD/MM/YYYY')} ·{' '}
              {visit.workShiftName ?? '—'} · {visit.roomName ?? '—'} · STT {visit.queueNumber ?? '—'}
            </p>
          </div>
        </Space>

        <Space wrap>
          {isSigned ? (
            <Tag color="success" icon={<LockOutlined />}>
              Đã ký bệnh án ({dayjs(record.signedAt).format('DD/MM/YYYY HH:mm')})
            </Tag>
          ) : (
            <Tag color={isInProgress ? 'processing' : 'default'}>
              {isInProgress ? 'Đang khám' : visit.status}
            </Tag>
          )}
          {editable && (
            <>
              {canTransfer && (
                <Button icon={<SwapOutlined />} onClick={() => setTransferOpen(true)}>
                  Chuyển phòng
                </Button>
              )}
              <Button
                icon={<SaveOutlined />}
                loading={saveDraftMut.isPending}
                onClick={() => saveDraftMut.mutate()}
              >
                Lưu nháp
              </Button>
              <Popconfirm
                title="Ký xác nhận bệnh án và kết thúc lượt khám?"
                description="Sau khi ký, bệnh án sẽ khóa sửa và mở cho bệnh nhân xem trên hồ sơ."
                okText="Hoàn tất & Ký bệnh án"
                cancelText="Hủy"
                onConfirm={() => completeMut.mutate()}
              >
                <Button type="primary" icon={<CheckCircleOutlined />} loading={completeMut.isPending}>
                  Hoàn tất & Ký bệnh án
                </Button>
              </Popconfirm>
            </>
          )}
        </Space>
      </div>

      {patient.allergyNote && (
        <Alert
          type="error"
          showIcon
          message={`CẢNH BÁO DỊ ỨNG CỦA BỆNH NHÂN: ${patient.allergyNote}`}
        />
      )}

      <div className="doc-patient-strip">
        <Space wrap size={[20, 8]}>
          <span><b>Ngày sinh / Giới tính:</b> {patient.dateOfBirth ? dayjs(patient.dateOfBirth).format('DD/MM/YYYY') : '—'} · {patient.gender ?? '—'}</span>
          <span><b>SĐT:</b> {patient.phone}</span>
          {patient.nationalId && <span><b>CCCD:</b> {patient.nationalId}</span>}
          <span>
            <b>BHYT:</b>{' '}
            {patient.bhytNumber
              ? `${patient.bhytNumber} (${patient.bhytRate ?? '—'}%)`
              : 'Không có'}
            {bhytExpired && <Tag color="warning" style={{ marginLeft: 6 }}>Thẻ hết hạn</Tag>}
          </span>
        </Space>
        {editable && (
          <Button size="small" icon={<HeartOutlined />} onClick={() => setCarePlanOpen(true)}>
            Lập kế hoạch theo dõi mạn tính
          </Button>
        )}
      </div>

      <Tabs
        defaultActiveKey="clinical"
        items={[
          {
            key: 'clinical',
            label: '1. Khám lâm sàng & Chẩn đoán (D1)',
            children: (
              <div style={{ display: 'grid', gap: 16 }}>
                <div className="doc-card">
                  <h2>Sinh hiệu & Bệnh án lâm sàng</h2>
                  <Form
                    form={form}
                    layout="vertical"
                    disabled={!editable}
                    onValuesChange={() => {
                      dirtyRecord.current = true
                    }}
                  >
                    <div className="doc-vitals-grid">
                      <Form.Item
                        name="bp"
                        label="Huyết áp (mmHg)"
                        rules={[{ pattern: /^(\d{2,3}\/\d{2,3})?$/, message: 'Nhập dạng 120/80' }]}
                      >
                        <Input placeholder="120/80" />
                      </Form.Item>
                      <Form.Item
                        name="pulse"
                        label="Mạch (lần/phút)"
                        rules={[
                          {
                            validator: async (_, v) => {
                              if (!v || !String(v).trim()) return
                              const n = Number(String(v).trim().replace(',', '.'))
                              if (!Number.isFinite(n) || n < 20 || n > 250) throw new Error('Mạch từ 20–250')
                            },
                          },
                        ]}
                      >
                        <Input placeholder="76" />
                      </Form.Item>
                      <Form.Item
                        name="temp"
                        label="Nhiệt độ (°C)"
                        rules={[
                          {
                            validator: async (_, v) => {
                              if (!v || !String(v).trim()) return
                              const n = Number(String(v).trim().replace(',', '.'))
                              if (!Number.isFinite(n) || n < 30 || n > 45) throw new Error('Nhiệt độ từ 30–45 °C')
                            },
                          },
                        ]}
                      >
                        <Input placeholder="36.8" />
                      </Form.Item>
                      <Form.Item
                        name="spo2"
                        label="SpO2 (%)"
                        rules={[
                          {
                            validator: async (_, v) => {
                              if (!v || !String(v).trim()) return
                              const n = Number(String(v).trim().replace(',', '.'))
                              if (!Number.isFinite(n) || n < 0 || n > 100) throw new Error('SpO2 từ 0–100%')
                            },
                          },
                        ]}
                      >
                        <Input placeholder="98" />
                      </Form.Item>
                      <Form.Item
                        name="weight"
                        label="Cân nặng (kg)"
                        rules={[
                          {
                            validator: async (_, v) => {
                              if (!v || !String(v).trim()) return
                              const n = Number(String(v).trim().replace(',', '.'))
                              if (!Number.isFinite(n) || n < 0.5 || n > 500) throw new Error('Cân nặng từ 0.5–500 kg')
                            },
                          },
                        ]}
                      >
                        <Input placeholder="60" />
                      </Form.Item>
                    </div>

                    <div className="doc-two-col">
                      <Form.Item name="symptoms" label="Triệu chứng & Lý do đến khám">
                        <Input.TextArea rows={3} maxLength={2000} placeholder="Mô tả triệu chứng lâm sàng..." />
                      </Form.Item>
                      <Form.Item name="medicalHistory" label="Tiền sử bệnh lý">
                        <Input.TextArea rows={3} maxLength={2000} placeholder="Tiền sử bản thân, gia đình, bệnh nền..." />
                      </Form.Item>
                    </div>

                    <div className="doc-two-col">
                      <Form.Item name="icd10Code" label="Mã chẩn đoán ICD-10 (bắt buộc khi ký)">
                        <AutoComplete
                          placeholder="Tìm mã hoặc tên bệnh ICD-10 (vd: J00, I10)"
                          options={ICD10_CATALOG.map((i) => ({
                            value: i.code,
                            label: `${i.code} — ${i.name}`,
                          }))}
                          onSelect={(val) => {
                            const found = ICD10_CATALOG.find((x) => x.code === val)
                            if (found && !form.getFieldValue('diagnosis')) {
                              dirtyRecord.current = true
                              form.setFieldValue('diagnosis', found.name)
                            }
                          }}
                          filterOption={(input, opt) =>
                            (opt?.label ?? '').toLowerCase().includes(input.toLowerCase())
                          }
                        />
                      </Form.Item>
                      <Form.Item name="diagnosis" label="Chẩn đoán xác định (bắt buộc khi ký)">
                        <Input maxLength={1000} placeholder="Nhập kết luận chẩn đoán lâm sàng" />
                      </Form.Item>
                    </div>

                    <div className="doc-two-col">
                      <Form.Item name="advice" label="Hướng điều trị & Lời dặn bác sĩ">
                        <Input.TextArea rows={2} maxLength={2000} placeholder="Chế độ ăn uống, sinh hoạt, theo dõi..." />
                      </Form.Item>
                      <Form.Item name="followUpDate" label="Ngày hẹn tái khám (nếu cần)">
                        <DatePicker
                          style={{ width: '100%' }}
                          format="DD/MM/YYYY"
                          placeholder="Chọn ngày sau hôm nay"
                          disabledDate={(current) => current && !current.isAfter(dayjs(visit.visitDate), 'day')}
                        />
                      </Form.Item>
                    </div>
                  </Form>
                </div>

                {carePlans.length > 0 && (
                  <div className="doc-card">
                    <h2>Kế hoạch theo dõi bệnh mạn tính đang áp dụng ({carePlans.length})</h2>
                    <Space direction="vertical" style={{ width: '100%' }}>
                      {carePlans.map((cp) => (
                        <div key={cp.id} style={{ padding: '8px 12px', border: '1px solid var(--ms-border)', borderRadius: 8 }}>
                          <Space wrap>
                            <Tag color={cp.status === 'ACTIVE' ? 'success' : 'default'}>{cp.status}</Tag>
                            <b>ICD-10: {cp.icd10Code}</b>
                            {cp.thresholds.map((t) => (
                              <Tag key={t.metric}>
                                {CARE_METRIC_LABEL[t.metric]?.label ?? t.metric}: Cảnh báo {t.warn} / Nguy hiểm {t.critical}
                              </Tag>
                            ))}
                            {cp.reminderTimes.length > 0 && (
                              <span className="doc-muted">Giờ nhắc: {cp.reminderTimes.join(', ')}</span>
                            )}
                          </Space>
                        </div>
                      ))}
                    </Space>
                  </div>
                )}
              </div>
            ),
          },
          {
            key: 'labs',
            label: `2. Cận lâm sàng (${labOrders.length})`,
            children: (
              <LabOrdersPanel
                appointmentId={id}
                labOrders={labOrders}
                editable={editable}
                canRecordResult={canRecordLab}
              />
            ),
          },
          {
            key: 'rx',
            label: `3. Đơn thuốc điện tử (${prescription ? prescription.items.length : 0})`,
            children: (
              <PrescriptionPanel
                appointmentId={id}
                allergyNote={patient.allergyNote}
                dateOfBirth={patient.dateOfBirth}
                prescription={prescription}
                editable={editable}
              />
            ),
          },
          {
            key: 'history',
            label: `4. Lịch sử khám trước (${previousVisits.length})`,
            children: (
              <div className="doc-card">
                <h2>Các lượt khám đã ký trước đây của bệnh nhân</h2>
                {previousVisits.length === 0 ? (
                  <Empty description="Bệnh nhân chưa có bệnh án đã ký trước đó" />
                ) : (
                  <Table
                    rowKey="appointmentId"
                    pagination={false}
                    dataSource={previousVisits}
                    columns={[
                      { title: 'Ngày khám', render: (_, v) => dayjs(v.visitDate).format('DD/MM/YYYY'), width: 120 },
                      { title: 'Chuyên khoa / Bác sĩ', render: (_, v) => `${v.specialtyName ?? '—'} · ${v.doctorName ?? '—'}` },
                      { title: 'Chẩn đoán', render: (_, v) => <><Tag color="cyan">{v.icd10Code}</Tag> {v.diagnosis}</> },
                      { title: 'CLS / Thuốc', render: (_, v) => `${v.labCount} CLS · ${v.rxItemCount} thuốc`, width: 150 },
                      {
                        title: '',
                        width: 120,
                        render: (_, v) => (
                          <Button
                            size="small"
                            onClick={() =>
                              doctorApi
                                .signedRecord(v.appointmentId)
                                .then(setPreviewRecord)
                                .catch((e) => message.error(errorMessage(e)))
                            }
                          >
                            Xem bệnh án
                          </Button>
                        ),
                      },
                    ]}
                  />
                )}
              </div>
            ),
          },
        ]}
      />

      <CarePlanModal
        open={carePlanOpen}
        patientId={patient.id}
        appointmentId={id}
        defaultIcd10={form.getFieldValue('icd10Code')}
        onClose={() => setCarePlanOpen(false)}
      />

      <TransferModal
        appointmentId={transferOpen ? id : null}
        patientName={patient.fullName}
        onClose={() => setTransferOpen(false)}
        onTransferred={() => navigate('/doctor/queue')}
      />

      <RecordTranscriptModal
        record={previewRecord}
        title="Chi tiết bệnh án lượt khám trước"
        onClose={() => setPreviewRecord(null)}
      />
    </div>
  )
}
