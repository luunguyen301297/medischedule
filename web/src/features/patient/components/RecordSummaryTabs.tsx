import { Empty, Table, Tabs, Tag } from 'antd'
import type { ColumnsType } from 'antd/es/table'
import { useMemo } from 'react'
import { Link } from 'react-router'
import TrendChart, { type TrendSeries } from '@/shared/ui/TrendChart'
import type { LabValue, RecordSummary, SummaryDiagnosis, SummaryMedication, SummaryVitals } from '../api'
import { dmy } from '../labels'

const FLAG_LABEL: Record<NonNullable<LabValue['flag']>, string> = { HIGH: 'Cao', LOW: 'Thấp', NORMAL: 'Bình thường' }

/** '6,4' / '6.4' / 6.4 → 6.4; không phải số → null */
const num = (v: string | number | null | undefined): number | null => {
  if (v == null || v === '') return null
  const n = Number(String(v).trim().replace(',', '.'))
  return Number.isFinite(n) ? n : null
}

const recordLink = (id: number) => <Link to={`/me/records/${id}`}>Xem hồ sơ</Link>

/** Tổng hợp bệnh án (AC-14…AC-22): chỉ đọc, 3 tab, bảng không phân trang (GĐ-04). */
export default function RecordSummaryTabs({ data }: { data: RecordSummary }) {
  return (
    <Tabs
      className="pt-sum-tabs"
      items={[
        { key: 'dx', label: 'Chẩn đoán', children: <Diagnoses rows={data.diagnoses} /> },
        { key: 'rx', label: 'Thuốc đã dùng', children: <Medications rows={data.medications} /> },
        { key: 'lab', label: 'Xét nghiệm & sinh hiệu', children: <Trends data={data} /> },
      ]}
    />
  )
}

function Diagnoses({ rows }: { rows: SummaryDiagnosis[] }) {
  const columns: ColumnsType<SummaryDiagnosis> = [
    { title: 'Ngày khám', dataIndex: 'visitDate', width: 110, render: dmy },
    { title: 'Chuyên khoa', dataIndex: 'specialtyName', render: (v) => v ?? '—' },
    { title: 'Bác sĩ', dataIndex: 'doctorName', render: (v) => v ?? '—' },
    {
      title: 'Chẩn đoán',
      render: (_, r) => (
        <>
          {r.icd10Code && <span className="pt-icd">{r.icd10Code}</span>} {r.diagnosis}
        </>
      ),
    },
    { title: 'Tái khám', dataIndex: 'followUpDate', width: 110, render: (v) => (v ? dmy(v) : '—') },
    { title: '', width: 100, render: (_, r) => recordLink(r.appointmentId) },
  ]
  return (
    <Table
      rowKey="appointmentId"
      columns={columns}
      dataSource={rows}
      pagination={false}
      size="middle"
      scroll={{ x: 720 }}
      locale={{ emptyText: 'Chưa có lần khám nào' }}
    />
  )
}

function Medications({ rows }: { rows: SummaryMedication[] }) {
  const columns: ColumnsType<SummaryMedication> = [
    { title: 'Ngày kê', dataIndex: 'visitDate', width: 110, render: dmy },
    {
      title: 'Thuốc',
      render: (_, r) => (
        <>
          <div className="pt-strong">
            {r.line.drugName} {r.line.substituted && <Tag className="pt-tag">Thuốc thay thế</Tag>}
          </div>
          {r.line.activeIngredient && <div className="pt-muted pt-small">{r.line.activeIngredient}</div>}
        </>
      ),
    },
    { title: 'Liều dùng', render: (_, r) => <>{r.line.dosage}{r.line.intakeText && <div className="pt-muted pt-small">{r.line.intakeText}</div>}</> },
    { title: 'Số ngày', width: 90, render: (_, r) => r.line.days },
    { title: 'Số lượng', width: 110, render: (_, r) => `${r.line.quantity}${r.line.unit ? ` ${r.line.unit.toLowerCase()}` : ''}` },
    { title: '', width: 100, render: (_, r) => recordLink(r.appointmentId) },
  ]
  return (
    <Table
      rowKey={(r, i) => `${r.appointmentId}-${i}`}
      columns={columns}
      dataSource={rows}
      pagination={false}
      size="middle"
      scroll={{ x: 720 }}
      locale={{ emptyText: 'Chưa có đơn thuốc' }}
    />
  )
}

interface Measure {
  appointmentId: number
  date: string
  value: string
  flag: LabValue['flag']
}

interface LabGroup {
  key: string
  name: string
  unit: string | null
  refLow: string | null
  refHigh: string | null
  measures: Measure[]
}

/** Nhóm theo mã chỉ số + đơn vị; không có mã thì theo tên dịch vụ (GĐ-06). Giữ thứ tự xuất hiện. */
function groupLabs(data: RecordSummary): LabGroup[] {
  const m = new Map<string, LabGroup>()
  for (const l of data.labs) {
    const v = l.value
    if (v.value == null || v.value === '') continue
    const name = v.code ?? l.serviceName
    const key = `${name}|${v.unit ?? ''}`
    const g = m.get(key) ?? { key, name, unit: v.unit, refLow: null, refHigh: null, measures: [] }
    g.refLow = v.refLow ?? g.refLow // khoảng của lần đo mới nhất
    g.refHigh = v.refHigh ?? g.refHigh
    g.measures.push({ appointmentId: l.appointmentId, date: l.visitDate, value: v.value, flag: v.flag })
    m.set(key, g)
  }
  return [...m.values()]
}

const refText = (lo: string | null, hi: string | null) =>
  lo && hi ? `${lo} – ${hi}` : hi ? `≤ ${hi}` : lo ? `≥ ${lo}` : '—'

function Trends({ data }: { data: RecordSummary }) {
  const labs = useMemo(() => groupLabs(data), [data])
  return (
    <div className="pt-stack">
      <section aria-labelledby="sum-vitals">
        <h3 id="sum-vitals" className="pt-h3">Sinh hiệu</h3>
        <Vitals rows={data.vitals} />
      </section>
      <section aria-labelledby="sum-labs">
        <h3 id="sum-labs" className="pt-h3">Xét nghiệm</h3>
        {labs.length === 0 ? (
          <Empty description="Chưa có kết quả xét nghiệm" />
        ) : (
          <div className="pt-trend-grid">
            {labs.map((g) => <LabCard key={g.key} g={g} />)}
          </div>
        )}
      </section>
    </div>
  )
}

function LabCard({ g }: { g: LabGroup }) {
  const pts = g.measures
    .map((x) => ({ date: x.date, value: num(x.value), out: x.flag === 'HIGH' || x.flag === 'LOW' }))
    .filter((p): p is { date: string; value: number; out: boolean } => p.value != null)
  const canChart = pts.length >= 2 && pts.length === g.measures.length
  const columns: ColumnsType<Measure> = [
    { title: 'Ngày', dataIndex: 'date', render: dmy },
    { title: 'Giá trị', render: (_, r) => `${r.value}${g.unit ? ` ${g.unit}` : ''}` },
    {
      title: 'Đánh giá',
      dataIndex: 'flag',
      render: (f: LabValue['flag']) =>
        f ? <span className={f === 'NORMAL' ? 'pt-muted' : 'pt-flag-out'}>{FLAG_LABEL[f]}</span> : '—',
    },
    { title: '', render: (_, r) => recordLink(r.appointmentId) },
  ]
  return (
    <article className="pt-card pt-trend-card">
      <header className="pt-trend-head">
        <span className="pt-strong">{g.name}</span>
        <span className="pt-muted pt-small">
          {g.unit ? `${g.unit} · ` : ''}Tham chiếu {refText(g.refLow, g.refHigh)}
        </span>
      </header>
      {canChart && (
        <TrendChart
          label={g.name}
          unit={g.unit}
          refLow={num(g.refLow)}
          refHigh={num(g.refHigh)}
          series={[{ name: g.name, points: pts }]}
        />
      )}
      <Table
        rowKey={(r, i) => `${r.appointmentId}-${i}`}
        columns={columns}
        dataSource={[...g.measures].reverse()}
        pagination={false}
        size="small"
      />
    </article>
  )
}

const VITAL_DEFS: { key: 'pulse' | 'weight' | 'temp' | 'spo2'; label: string; unit: string }[] = [
  { key: 'pulse', label: 'Mạch', unit: 'lần/phút' },
  { key: 'weight', label: 'Cân nặng', unit: 'kg' },
  { key: 'temp', label: 'Nhiệt độ', unit: '°C' },
  { key: 'spo2', label: 'SpO2', unit: '%' },
]

function Vitals({ rows }: { rows: SummaryVitals[] }) {
  if (rows.length === 0) return <Empty description="Chưa có số liệu sinh hiệu" />

  const sys: TrendSeries = { name: 'Tâm thu', points: [] }
  const dia: TrendSeries = { name: 'Tâm trương', points: [], color: 'var(--ms-warning)' }
  for (const r of rows) {
    const [s, d] = (r.vitals.bp ?? '').split('/').map((x) => num(x))
    if (s != null && d != null) {
      sys.points.push({ date: r.visitDate, value: s })
      dia.points.push({ date: r.visitDate, value: d })
    }
  }
  const charts = [
    { key: 'bp', label: 'Huyết áp', unit: 'mmHg', series: [sys, dia] },
    ...VITAL_DEFS.map((d) => ({
      key: d.key,
      label: d.label,
      unit: d.unit,
      series: [{
        name: d.label,
        points: rows.flatMap((r) => {
          const v = num(r.vitals[d.key])
          return v == null ? [] : [{ date: r.visitDate, value: v }]
        }),
      }],
    })),
  ].filter((c) => c.series[0].points.length >= 2)

  const columns: ColumnsType<SummaryVitals> = [
    { title: 'Ngày khám', dataIndex: 'visitDate', render: dmy },
    { title: 'Huyết áp (mmHg)', render: (_, r) => r.vitals.bp ?? '—' },
    ...VITAL_DEFS.map((d) => ({
      title: `${d.label} (${d.unit})`,
      render: (_: unknown, r: SummaryVitals) => r.vitals[d.key] ?? '—',
    })),
    { title: '', render: (_, r) => recordLink(r.appointmentId) },
  ]

  return (
    <>
      {charts.length > 0 && (
        <div className="pt-trend-grid">
          {charts.map((c) => (
            <article key={c.key} className="pt-card pt-trend-card">
              <header className="pt-trend-head">
                <span className="pt-strong">{c.label}</span>
                <span className="pt-muted pt-small">
                  {c.unit}
                  {c.key === 'bp' && (
                    <>
                      {' · '}<span className="pt-legend pt-legend-sys" />Tâm thu{' '}
                      <span className="pt-legend pt-legend-dia" />Tâm trương
                    </>
                  )}
                </span>
              </header>
              <TrendChart label={c.label} unit={c.unit} series={c.series} />
            </article>
          ))}
        </div>
      )}
      <Table
        className="pt-vitals-table"
        rowKey="appointmentId"
        columns={columns}
        dataSource={[...rows].reverse()}
        pagination={false}
        size="small"
        scroll={{ x: 720 }}
      />
    </>
  )
}
