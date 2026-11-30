import { useQuery } from '@tanstack/react-query'
import { Alert, Avatar, Button, Empty, Rate, Spin } from 'antd'
import { useMemo, useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { errorMessage } from '@/shared/api/http'
import { patientApi, VISIT_REVIEWS_KEY, type HistoryVisit, type PatientCard, type VisitReview } from '../api'
import ReviewDialog from '../components/ReviewDialog'
import { BOOKING_PATH, canReview, dmy } from '../labels'

/**
 * "Lịch sử khám" (AC-21…AC-26): hồ sơ của tài khoản (mỗi tài khoản một hồ sơ), lượt khám có bệnh án đã ký, nhóm theo
 * năm. Mỗi lượt khám được đánh giá một lần trong hạn (visit-review AC-03…AC-09).
 */
export default function HistoryPage() {
  const navigate = useNavigate()
  const [reviewing, setReviewing] = useState<HistoryVisit | null>(null)

  const history = useQuery({ queryKey: ['patient', 'records'], queryFn: patientApi.history })
  // Lỗi tải đánh giá: không hiện nút lẫn khối đánh giá, không chặn danh sách.
  const reviews = useQuery({
    queryKey: VISIT_REVIEWS_KEY,
    queryFn: patientApi.visitReviews,
    enabled: !!history.data?.profile,
  })

  const visits = history.data?.visits
  const groups = useMemo(() => {
    const m = new Map<string, HistoryVisit[]>()
    for (const v of visits ?? []) m.set(v.visitDate.slice(0, 4), [...(m.get(v.visitDate.slice(0, 4)) ?? []), v])
    return [...m.entries()] // backend đã sắp mới nhất trước
  }, [visits])
  const reviewOf = useMemo(
    () => new Map((reviews.data ?? []).map((r) => [r.appointmentId, r])),
    [reviews.data],
  )

  const book = () => navigate(BOOKING_PATH)

  if (history.isLoading) return <Spin className="pt-center" />
  if (history.isError) return <Alert type="error" showIcon message={errorMessage(history.error)} />
  if (!history.data?.profile) {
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
          {groups.length === 0 ? (
            <Empty className="pt-empty" description="Chưa có lần khám nào">
              <Button type="primary" size="large" onClick={book}>Đặt lịch khám</Button>
            </Empty>
          ) : groups.map(([y, list]) => (
            <div key={y} className="pt-stack">
              <h2 className="pt-year">{y}</h2>
              <section className="pt-card">
                {list.map((v) => (
                  <VisitItem
                    key={v.appointmentId}
                    v={v}
                    reviewsReady={reviews.isSuccess}
                    review={reviewOf.get(v.appointmentId)}
                    onReview={() => setReviewing(v)}
                  />
                ))}
              </section>
            </div>
          ))}
        </div>
        <Summary p={history.data.profile} visitCount={history.data.visitCount} last={history.data.lastVisitDate} />
      </div>
      <ReviewDialog visit={reviewing} onClose={() => setReviewing(null)} />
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

interface VisitItemProps {
  v: HistoryVisit
  /** false khi danh sách đánh giá chưa tải xong hoặc lỗi: không hiện nút lẫn khối đánh giá. */
  reviewsReady: boolean
  review: VisitReview | undefined
  onReview: () => void
}

function VisitItem({ v, reviewsReady, review, onReview }: VisitItemProps) {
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
        {review && <ReviewView r={review} />}
      </div>
      <div className="pt-visit-act">
        {reviewsReady && !review && canReview(v.visitDate) && (
          <Button size="large" onClick={onReview}>Đánh giá</Button>
        )}
        <Link to={`/me/records/${v.appointmentId}`} className="pt-btn-link">Xem hồ sơ</Link>
      </div>
    </article>
  )
}

/** Đánh giá đã gửi, chỉ đọc — không sửa / xoá (AC-08). */
function ReviewView({ r }: { r: VisitReview }) {
  return (
    <div className="pt-review" aria-label="Đánh giá của bạn">
      <div className="pt-review-row"><span>Dịch vụ</span><Rate disabled value={r.serviceScore} /></div>
      <div className="pt-review-row"><span>Bác sĩ</span><Rate disabled value={r.doctorScore} /></div>
      {r.comment && <p className="pt-review-comment">{r.comment}</p>}
    </div>
  )
}

const missing = <span className="pt-muted">Chưa cập nhật</span>

/** Tóm tắt hồ sơ (AC-26); sửa ở tab Hồ sơ bệnh án (patient-medical-profile GĐ-07). */
function Summary({ p, visitCount, last }: { p: PatientCard; visitCount: number; last: string | null }) {
  return (
    <aside className="pt-card pt-summary" aria-label="Tóm tắt hồ sơ">
      <div className="pt-summary-head">
        <Avatar size={48} className="pt-avatar">{p.fullName.trim().split(/\s+/).pop()?.charAt(0).toUpperCase()}</Avatar>
        <div>
          <div className="pt-strong">{p.fullName}</div>
          <div className="pt-muted pt-small">Mã BN {p.patientCode}</div>
        </div>
        <Link to="/me/profile" className="pt-btn-link pt-summary-edit">Cập nhật</Link>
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
