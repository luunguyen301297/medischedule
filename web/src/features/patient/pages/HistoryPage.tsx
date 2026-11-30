import { useQuery } from '@tanstack/react-query'
import { Alert, Avatar, Button, Empty, Select, Spin } from 'antd'
import { useEffect, useMemo, useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { errorMessage } from '@/shared/api/http'
import { patientApi, type HistoryVisit, type PatientCard } from '../api'
import { BOOKING_PATH, dmy, RELATION_LABEL } from '../labels'

const ALL = 'all'

/** "Lịch sử khám" (AC-21…AC-26): một hồ sơ, lượt khám có bệnh án đã ký, lọc chuyên khoa / năm. */
export default function HistoryPage() {
  const navigate = useNavigate()
  const profiles = useQuery({ queryKey: ['patient', 'profiles'], queryFn: patientApi.profiles })
  const [patientId, setPatientId] = useState<number>()
  const [specialty, setSpecialty] = useState<string>(ALL)
  const [year, setYear] = useState<string>(ALL)

  // Mặc định hồ sơ bản thân (backend trả SELF đầu tiên)
  useEffect(() => {
    if (patientId == null && profiles.data?.length) setPatientId(profiles.data[0].id)
  }, [profiles.data, patientId])

  const history = useQuery({
    queryKey: ['patient', 'records', patientId],
    queryFn: () => patientApi.history(patientId),
    enabled: patientId != null,
  })

  const visits = history.data?.visits ?? []
  const specialtyOptions = useMemo(() => {
    const names = [...new Set(visits.map((v) => v.specialtyName).filter((n): n is string => !!n))]
    return [{ value: ALL, label: 'Tất cả chuyên khoa' }, ...names.map((n) => ({ value: n, label: n }))]
  }, [visits])
  const yearOptions = useMemo(() => {
    const years = [...new Set(visits.map((v) => v.visitDate.slice(0, 4)))]
    return [{ value: ALL, label: 'Tất cả' }, ...years.map((y) => ({ value: y, label: y }))]
  }, [visits])
  const shown = visits.filter((v) => (specialty === ALL || v.specialtyName === specialty)
    && (year === ALL || v.visitDate.startsWith(year)))
  const groups = useMemo(() => {
    const m = new Map<string, HistoryVisit[]>()
    shown.forEach((v) => m.set(v.visitDate.slice(0, 4), [...(m.get(v.visitDate.slice(0, 4)) ?? []), v]))
    return [...m.entries()] // backend đã sắp mới nhất trước
  }, [shown])

  const pickPatient = (id: number) => {
    setPatientId(id)
    setSpecialty(ALL)
    setYear(ALL)
  }
  const book = () => navigate(BOOKING_PATH)

  if (profiles.isLoading) return <Spin className="pt-center" />
  if (profiles.isError) return <Alert type="error" showIcon message={errorMessage(profiles.error)} />
  if (!profiles.data?.length) {
    return (
      <div className="pt-page">
        <PageHead />
        <Empty className="pt-empty" description="Tài khoản chưa có hồ sơ khám nào">
          <Button type="primary" size="large" onClick={book}>Đặt lịch khám</Button>
        </Empty>
      </div>
    )
  }

  return (
    <div className="pt-page">
      <PageHead />
      <div className="pt-split">
        <div className="pt-split-main">
          <form className="pt-card pt-filters" aria-label="Lọc lịch sử khám" onSubmit={(e) => e.preventDefault()}>
            <label className="pt-field" htmlFor="ph-profile">Hồ sơ
              <Select
                id="ph-profile"
                size="large"
                value={patientId}
                onChange={pickPatient}
                options={profiles.data.map((p) => ({ value: p.id, label: `${p.fullName} · ${RELATION_LABEL[p.relation]}` }))}
              />
            </label>
            <label className="pt-field" htmlFor="ph-specialty">Chuyên khoa
              <Select id="ph-specialty" size="large" value={specialty} onChange={setSpecialty} options={specialtyOptions} />
            </label>
            <label className="pt-field" htmlFor="ph-year">Năm
              <Select id="ph-year" size="large" value={year} onChange={setYear} options={yearOptions} />
            </label>
          </form>

          {history.isLoading ? <Spin className="pt-center" /> : history.isError ? (
            <Alert type="error" showIcon message={errorMessage(history.error)} />
          ) : visits.length === 0 ? (
            <Empty className="pt-empty" description="Chưa có lần khám nào">
              <Button type="primary" size="large" onClick={book}>Đặt lịch khám</Button>
            </Empty>
          ) : shown.length === 0 ? (
            <Empty className="pt-empty" description="Không có lượt khám khớp bộ lọc" />
          ) : groups.map(([y, list]) => (
            <div key={y} className="pt-stack">
              <h2 className="pt-year">{y}</h2>
              <section className="pt-card">
                {list.map((v) => <VisitItem key={v.appointmentId} v={v} />)}
              </section>
            </div>
          ))}
        </div>
        {history.data?.profile && (
          <Summary p={history.data.profile} visitCount={history.data.visitCount} last={history.data.lastVisitDate} />
        )}
      </div>
    </div>
  )
}

function PageHead() {
  return (
    <div className="pt-head">
      <div>
        <h1>Lịch sử khám</h1>
        <p className="pt-muted">Các lượt khám đã hoàn tất và có bệnh án bác sĩ đã ký.</p>
      </div>
    </div>
  )
}

function VisitItem({ v }: { v: HistoryVisit }) {
  return (
    <article className="pt-visit">
      <span className="pt-dot" aria-hidden="true" />
      <div className="pt-visit-body">
        <div className="pt-muted pt-small">
          {[dmy(v.visitDate), v.workShiftName && `Buổi ${v.workShiftName.toLowerCase()}`, v.doctorName, v.specialtyName]
            .filter(Boolean).join(' · ')}
        </div>
        <div className="pt-dx">{v.icd10Code && <span className="pt-icd">{v.icd10Code}</span>}{v.diagnosis}</div>
        <div className="pt-pills">
          {v.labCount > 0 && <span className="pt-pill">{v.labCount} chỉ định cận lâm sàng</span>}
          {v.rxStatus && (
            <span className="pt-pill">
              Đơn thuốc {v.rxItemCount} loại · {v.rxStatus === 'DISPENSED' ? 'đã phát' : 'đã kê'}
            </span>
          )}
          {v.followUpDate && <span className="pt-pill pt-pill-warn">Tái khám {dmy(v.followUpDate)}</span>}
        </div>
      </div>
      <Link to={`/me/records/${v.appointmentId}`} className="pt-btn-link">Xem hồ sơ</Link>
    </article>
  )
}

const missing = <span className="pt-muted">Chưa cập nhật</span>

/** Tóm tắt hồ sơ (AC-26); chỉ đọc, sửa qua quầy lễ tân (GĐ-09). */
function Summary({ p, visitCount, last }: { p: PatientCard; visitCount: number; last: string | null }) {
  return (
    <aside className="pt-card pt-summary" aria-label="Tóm tắt hồ sơ">
      <div className="pt-summary-head">
        <Avatar size={48} className="pt-avatar">{p.fullName.trim().split(/\s+/).pop()?.charAt(0).toUpperCase()}</Avatar>
        <div>
          <div className="pt-strong">{p.fullName}</div>
          <div className="pt-muted pt-small">Mã BN {p.patientCode} · {RELATION_LABEL[p.relation]}</div>
        </div>
      </div>
      <dl className="pt-dl">
        <dt>Ngày sinh · Giới tính</dt>
        <dd>{p.dateOfBirth || p.gender ? [p.dateOfBirth && dmy(p.dateOfBirth), p.gender].filter(Boolean).join(' · ') : missing}</dd>
        <dt>Thẻ BHYT</dt>
        <dd>
          {p.bhytNumber ? (
            <>
              {p.bhytNumber}
              <div className="pt-muted pt-small">
                {p.bhytRate != null ? `Hưởng ${p.bhytRate}%` : 'Mức hưởng chưa cập nhật'}
                {p.bhytValidTo ? ` · hạn ${dmy(p.bhytValidTo)}` : ''}
                {p.bhytExpired && <span className="pt-expired"> · Đã hết hạn</span>}
              </div>
            </>
          ) : missing}
        </dd>
        <dt>Dị ứng</dt>
        <dd>{p.allergyNote ? <span className="pt-allergy">{p.allergyNote}</span> : missing}</dd>
        <dt>Số lượt khám</dt>
        <dd>{visitCount} lượt{last ? ` · gần nhất ${dmy(last)}` : ''}</dd>
      </dl>
    </aside>
  )
}
