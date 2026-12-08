import { EyeOutlined, PrinterOutlined, SafetyOutlined, SearchOutlined } from '@ant-design/icons'
import { useMutation, useQuery } from '@tanstack/react-query'
import { Alert, App, Button, Empty, Input, Result, Space, Spin, Table, Tag } from 'antd'
import dayjs from 'dayjs'
import { useState } from 'react'
import { useNavigate, useParams } from 'react-router'
import { errorMessage } from '@/shared/api/http'
import { doctorApi, type DoctorSignedRecord, type PatientProfile } from '../api'
import RecordTranscriptModal from '../components/RecordTranscriptModal'
import { CARE_METRIC_LABEL } from '../icd10'

export default function EmrLookupPage() {
  const { patientId } = useParams()
  const selectedId = patientId ? Number(patientId) : null
  const navigate = useNavigate()
  const { message } = App.useApp()

  const [keyword, setKeyword] = useState('')
  const [submittedQ, setSubmittedQ] = useState('')
  const [transcript, setTranscript] = useState<{ record: DoctorSignedRecord; printable: boolean } | null>(null)

  const { data: patients, isFetching: searching } = useQuery({
    queryKey: ['doctor', 'emr-search', submittedQ],
    queryFn: () => doctorApi.searchPatients(submittedQ),
    enabled: submittedQ.trim().length > 0,
  })

  const {
    data: overview,
    isLoading: loadingOverview,
    isError: errorOverview,
    error: overviewErr,
  } = useQuery({
    queryKey: ['doctor', 'emr', selectedId],
    queryFn: () => doctorApi.patientEmr(selectedId!),
    enabled: selectedId != null && Number.isInteger(selectedId) && selectedId > 0,
  })

  const viewMut = useMutation({
    mutationFn: (appointmentId: number) => doctorApi.signedRecord(appointmentId),
    onSuccess: (rec) => setTranscript({ record: rec, printable: false }),
    onError: (e) => message.error(errorMessage(e)),
  })

  const exportMut = useMutation({
    mutationFn: (appointmentId: number) => doctorApi.exportRecord(appointmentId),
    onSuccess: (rec) => {
      message.success('Đã ghi nhận trích sao bệnh án vào nhật ký truy cập')
      setTranscript({ record: rec, printable: true })
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  return (
    <div className="doc-page">
      <div className="doc-head">
        <div>
          <h1>Tra cứu Hồ sơ Bệnh nhân — EMR (D5)</h1>
          <p>
            Tìm bệnh nhân theo Mã BN (BN...), số CCCD, SĐT hoặc họ tên. Mọi lượt mở hồ sơ và xuất bản sao đều được ghi
            nhận vào Nhật ký truy cập y tế (Audit Log).
          </p>
        </div>
        <Tag icon={<SafetyOutlined />} color="cyan">
          Giám sát nhật ký truy cập (Audit Log)
        </Tag>
      </div>

      <div className="doc-card">
        <Space.Compact style={{ width: '100%', maxWidth: 640 }}>
          <Input
            size="large"
            allowClear
            value={keyword}
            onChange={(e) => setKeyword(e.target.value)}
            onPressEnter={() => setSubmittedQ(keyword.trim())}
            placeholder="Nhập Mã BN (vd: BN000001), số CCCD (12 số), SĐT (09...) hoặc họ tên..."
          />
          <Button
            type="primary"
            size="large"
            icon={<SearchOutlined />}
            loading={searching}
            onClick={() => setSubmittedQ(keyword.trim())}
          >
            Tra cứu
          </Button>
        </Space.Compact>

        {submittedQ && (
          <div style={{ marginTop: 16 }}>
            {!searching && (!patients || patients.length === 0) ? (
              <Empty description={`Không tìm thấy hồ sơ bệnh nhân khớp từ khóa "${submittedQ}"`} />
            ) : (
              <Table<PatientProfile>
                rowKey="id"
                size="small"
                loading={searching}
                pagination={{ pageSize: 8, hideOnSinglePage: true }}
                dataSource={patients ?? []}
                columns={[
                  { title: 'Mã BN', dataIndex: 'patientCode', width: 120 },
                  {
                    title: 'Họ và tên',
                    render: (_, p) => (
                      <Space wrap size={6}>
                        <b>{p.fullName}</b>
                        {p.allergyNote && <Tag color="error">Dị ứng</Tag>}
                      </Space>
                    ),
                  },
                  {
                    title: 'Ngày sinh / Giới tính',
                    render: (_, p) =>
                      `${p.dateOfBirth ? dayjs(p.dateOfBirth).format('DD/MM/YYYY') : '—'} · ${p.gender ?? '—'}`,
                  },
                  { title: 'SĐT', dataIndex: 'phone', width: 130 },
                  { title: 'CCCD', render: (_, p) => p.nationalId ?? '—', width: 140 },
                  {
                    title: '',
                    width: 140,
                    render: (_, p) => (
                      <Button
                        size="small"
                        type={selectedId === p.id ? 'default' : 'primary'}
                        onClick={() => navigate(`/doctor/emr/${p.id}`)}
                      >
                        {selectedId === p.id ? 'Đang xem' : 'Mở hồ sơ EMR'}
                      </Button>
                    ),
                  },
                ]}
              />
            )}
          </div>
        )}
      </div>

      {selectedId != null && (
        <div className="doc-card">
          {loadingOverview ? (
            <div style={{ padding: 32, textAlign: 'center' }}><Spin /></div>
          ) : errorOverview || !overview ? (
            <Result status="error" title={errorMessage(overviewErr)} />
          ) : (
            <div style={{ display: 'grid', gap: 16 }}>
              <div className="doc-toolbar">
                <div>
                  <h2 style={{ margin: 0 }}>
                    Hồ sơ bệnh nhân: {overview.patient.fullName} ({overview.patient.patientCode})
                  </h2>
                  <div className="doc-muted">
                    Đã ghi nhận lượt truy cập EMR của bạn vào nhật ký hệ thống
                  </div>
                </div>
                <Button onClick={() => navigate('/doctor/emr')}>Đóng hồ sơ</Button>
              </div>

              {overview.patient.allergyNote && (
                <Alert
                  type="error"
                  showIcon
                  message={`Cảnh báo dị ứng: ${overview.patient.allergyNote}`}
                />
              )}

              <dl className="doc-kv">
                <div>
                  <dt>Ngày sinh · Giới tính</dt>
                  <dd>
                    {overview.patient.dateOfBirth ? dayjs(overview.patient.dateOfBirth).format('DD/MM/YYYY') : '—'} ·{' '}
                    {overview.patient.gender ?? '—'}
                  </dd>
                </div>
                <div><dt>Số điện thoại</dt><dd>{overview.patient.phone}</dd></div>
                <div><dt>Số CCCD</dt><dd>{overview.patient.nationalId ?? 'Chưa cập nhật'}</dd></div>
                <div>
                  <dt>Thẻ BHYT</dt>
                  <dd>
                    {overview.patient.bhytNumber
                      ? `${overview.patient.bhytNumber} (${overview.patient.bhytRate ?? '—'}%)`
                      : 'Không có'}
                  </dd>
                </div>
                <div><dt>Địa chỉ</dt><dd>{overview.patient.address ?? 'Chưa cập nhật'}</dd></div>
              </dl>

              {overview.carePlans.length > 0 && (
                <div>
                  <h3 className="doc-section-title">Kế hoạch theo dõi mạn tính ({overview.carePlans.length})</h3>
                  <Space wrap>
                    {overview.carePlans.map((cp) => (
                      <Tag key={cp.id} color={cp.status === 'ACTIVE' ? 'cyan' : 'default'}>
                        ICD-10 {cp.icd10Code}:{' '}
                        {cp.thresholds.map((t) => `${CARE_METRIC_LABEL[t.metric]?.label ?? t.metric} (${t.warn}/${t.critical})`).join(', ')}
                      </Tag>
                    ))}
                  </Space>
                </div>
              )}

              <div>
                <h3 className="doc-section-title">Lịch sử các lượt khám đã ký ({overview.visits.length})</h3>
                {overview.visits.length === 0 ? (
                  <Empty description="Bệnh nhân chưa có lượt khám nào đã hoàn tất và ký bệnh án" />
                ) : (
                  <Table
                    rowKey="appointmentId"
                    pagination={{ pageSize: 10, hideOnSinglePage: true }}
                    dataSource={overview.visits}
                    columns={[
                      {
                        title: 'Ngày khám',
                        width: 120,
                        render: (_, v) => dayjs(v.visitDate).format('DD/MM/YYYY'),
                      },
                      {
                        title: 'Chuyên khoa / Bác sĩ',
                        render: (_, v) => `${v.specialtyName ?? '—'} · ${v.doctorName ?? '—'}`,
                      },
                      {
                        title: 'Chẩn đoán ICD-10',
                        render: (_, v) => (
                          <>
                            <Tag color="cyan">{v.icd10Code}</Tag> {v.diagnosis}
                          </>
                        ),
                      },
                      {
                        title: 'CLS & Đơn thuốc',
                        width: 170,
                        render: (_, v) => `${v.labCount} CLS · ${v.rxItemCount} thuốc`,
                      },
                      {
                        title: 'Thao tác',
                        width: 250,
                        render: (_, v) => (
                          <Space size="small">
                            <Button
                              size="small"
                              icon={<EyeOutlined />}
                              loading={viewMut.isPending}
                              onClick={() => viewMut.mutate(v.appointmentId)}
                            >
                              Xem bệnh án
                            </Button>
                            <Button
                              size="small"
                              type="primary"
                              icon={<PrinterOutlined />}
                              loading={exportMut.isPending}
                              onClick={() => exportMut.mutate(v.appointmentId)}
                            >
                              Xuất trích sao
                            </Button>
                          </Space>
                        ),
                      },
                    ]}
                  />
                )}
              </div>
            </div>
          )}
        </div>
      )}

      <RecordTranscriptModal
        record={transcript?.record ?? null}
        printable={transcript?.printable}
        title={transcript?.printable ? 'Trích sao bệnh án ngoại trú (Chuẩn in)' : 'Chi tiết bệnh án đã ký'}
        onClose={() => setTranscript(null)}
      />
    </div>
  )
}
