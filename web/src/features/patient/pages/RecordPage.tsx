import { FileImageOutlined, LockOutlined } from '@ant-design/icons'
import { useQuery } from '@tanstack/react-query'
import { App, Button, Result, Spin } from 'antd'
import axios from 'axios'
import { useState, type ReactNode } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { errorMessage } from '@/shared/api/http'
import { INLINE_FILE_TYPES, patientApi, type LabResult, type LabValue, type RecordDetail, type VitalSigns } from '../api'
import { atTime, BOOKING_PATH, dmy } from '../labels'

const VITALS: { key: keyof VitalSigns; label: string; unit: string }[] = [
  { key: 'bp', label: 'Huyết áp', unit: 'mmHg' },
  { key: 'pulse', label: 'Mạch', unit: 'lần/phút' },
  { key: 'temp', label: 'Nhiệt độ', unit: '°C' },
  { key: 'spo2', label: 'SpO2', unit: '%' },
  { key: 'weight', label: 'Cân nặng', unit: 'kg' },
]
const FLAG_LABEL: Record<NonNullable<LabValue['flag']>, string> = { HIGH: 'Cao', LOW: 'Thấp', NORMAL: 'Bình thường' }

/** "4 – 10", "≤ 5" (chỉ ngưỡng trên), "≥ 3,9" (chỉ ngưỡng dưới) hoặc trống */
const refRange = ({ refLow, refHigh }: LabValue) =>
  refLow && refHigh ? `${refLow} – ${refHigh}` : refHigh ? `≤ ${refHigh}` : refLow ? `≥ ${refLow}` : ''

/** Hồ sơ một lượt khám (AC-27…AC-36): chỉ đọc, thứ tự mục theo AC-27; mục trống ghi "Không có …" (AC-28). */
export default function RecordPage() {
  const { appointmentId } = useParams()
  const id = Number(appointmentId)
  const { data, isLoading, isError, error } = useQuery({
    queryKey: ['patient', 'record', id],
    queryFn: () => patientApi.record(id),
    enabled: Number.isInteger(id) && id > 0,
    retry: (n, e) => !(axios.isAxiosError(e) && e.response?.status === 404) && n < 2,
  })

  if (!Number.isInteger(id) || id <= 0 || isError) {
    const notFound = !Number.isInteger(id) || id <= 0 || (axios.isAxiosError(error) && error.response?.status === 404)
    return (
      <Result
        status={notFound ? '404' : 'error'}
        title={notFound ? 'Không tìm thấy hồ sơ khám' : errorMessage(error)}
        extra={<Link to="/me/history" className="pt-btn-link">Về Lịch sử khám</Link>}
      />
    )
  }
  if (isLoading || !data) return <Spin className="pt-center" />
  return <Record r={data} />
}

function Section({ id, title, children }: { id: string; title: string; children: ReactNode }) {
  return (
    <section className="pt-card pt-section" aria-labelledby={id}>
      <h2 id={id} className="pt-h2">{title}</h2>
      {children}
    </section>
  )
}

function Record({ r }: { r: RecordDetail }) {
  const navigate = useNavigate()
  const p = r.patient
  const v = r.visit
  const vitals = VITALS.filter((x) => r.vitals[x.key])
  return (
    <div className="pt-page">
      <nav aria-label="Đường dẫn" className="pt-small">
        <Link to="/me/history">Lịch sử khám</Link> <span className="pt-muted">/ Lượt khám {dmy(v.visitDate)}</span>
      </nav>
      <div className="pt-head">
        <div>
          <h1>Hồ sơ khám bệnh</h1>
          <div className="pt-line">
            <span className="pt-tag pt-tag-done"><LockOutlined aria-hidden="true" /> Bác sĩ đã ký</span>
            <span className="pt-muted pt-small">{atTime(r.signedAt)} · Bệnh án đã khóa, chỉ xem</span>
          </div>
        </div>
      </div>

      <Section id="rc-info" title="Thông tin lượt khám">
        <dl className="pt-kv">
          <div><dt>Bệnh nhân</dt><dd>{p.fullName} · {p.patientCode}</dd></div>
          <div><dt>Ngày sinh · Giới tính</dt><dd>{[p.dateOfBirth && dmy(p.dateOfBirth), p.gender].filter(Boolean).join(' · ') || 'Chưa cập nhật'}</dd></div>
          <div>
            <dt>Ngày khám</dt>
            <dd>{[dmy(v.visitDate), v.workShiftName && `Buổi ${v.workShiftName.toLowerCase()}`, v.queueNumber != null && `STT ${v.queueNumber}`].filter(Boolean).join(' · ')}</dd>
          </div>
          <div><dt>Bác sĩ</dt><dd>{v.doctorName ?? 'Chưa cập nhật'}</dd></div>
          <div><dt>Chuyên khoa · Phòng</dt><dd>{[v.specialtyName, v.roomName && `Phòng ${v.roomName}`].filter(Boolean).join(' · ') || 'Chưa cập nhật'}</dd></div>
          <div><dt>Mã lịch</dt><dd>{v.bookingCode}</dd></div>
          <div>
            <dt>BHYT</dt>
            <dd>
              {p.bhytNumber ? `${p.bhytNumber}${p.bhytRate != null ? ` · ${p.bhytRate}%` : ''}` : 'Chưa cập nhật'}
              {p.bhytExpired && <span className="pt-expired"> · Đã hết hạn</span>}
            </dd>
          </div>
          <div><dt>Dị ứng</dt><dd>{p.allergyNote ? <span className="pt-allergy">{p.allergyNote}</span> : 'Chưa cập nhật'}</dd></div>
        </dl>
      </Section>

      <Section id="rc-vitals" title="Sinh hiệu">
        {vitals.length === 0 ? <p className="pt-none">Không có số đo sinh hiệu</p> : (
          <div className="pt-vitals">
            {vitals.map((x) => (
              <div key={x.key} className="pt-vital">
                <span>{x.label}</span>
                <b>{r.vitals[x.key]} <small>{x.unit}</small></b>
              </div>
            ))}
          </div>
        )}
      </Section>

      <Section id="rc-dx" title="Khám và chẩn đoán">
        <div>
          <div className="pt-muted pt-small">Triệu chứng, lý do khám</div>
          <p className="pt-text">{r.symptoms || 'Không ghi'}</p>
        </div>
        <div>
          <div className="pt-muted pt-small">Chẩn đoán</div>
          <p className="pt-dx">{r.icd10Code && <span className="pt-icd">{r.icd10Code}</span>}{r.diagnosis}</p>
        </div>
      </Section>

      <Section id="rc-lab" title="Cận lâm sàng">
        {r.labOrders.length === 0 ? <p className="pt-none">Không có chỉ định cận lâm sàng</p>
          : r.labOrders.map((l) => <Lab key={l.id} appointmentId={v.appointmentId} l={l} />)}
      </Section>

      <Section id="rc-rx" title="Đơn thuốc">
        {!r.prescription ? <p className="pt-none">Không kê đơn thuốc</p> : (
          <>
            <div className="pt-line pt-small">
              {r.prescription.nationalRxCode && (
                <span className="pt-muted">Mã đơn quốc gia <b className="pt-code">{r.prescription.nationalRxCode}</b></span>
              )}
              {r.prescription.status === 'DISPENSED'
                ? <span className="pt-tag pt-tag-done">Đã phát thuốc{r.prescription.dispensedAt ? ` ${dmy(r.prescription.dispensedAt)}` : ''}</span>
                : <span className="pt-tag pt-tag-booked">Đã kê</span>}
            </div>
            <div className="pt-table-wrap">
              <table className="pt-table">
                <thead>
                  <tr><th scope="col">#</th><th scope="col">Thuốc</th><th scope="col">Cách dùng</th><th scope="col">Số ngày</th><th scope="col">Số lượng</th></tr>
                </thead>
                <tbody>
                  {r.prescription.items.map((i, idx) => (
                    <tr key={idx}>
                      <td>{idx + 1}</td>
                      <td>
                        <b>{i.drugName}</b>
                        <div className="pt-muted pt-small">
                          {[i.unit, i.activeIngredient].filter(Boolean).join(' · ')}
                          {i.substituted && ' · thay thế, bác sĩ đã đồng ý'}
                        </div>
                      </td>
                      <td>{i.dosage}{i.intakeText && <div className="pt-muted pt-small">{i.intakeText}</div>}</td>
                      <td>{i.days}</td>
                      <td>{i.quantity} {i.unit?.toLowerCase()}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </>
        )}
      </Section>

      <section className="pt-card pt-section pt-advice" aria-labelledby="rc-advice">
        <div className="pt-advice-main">
          <h2 id="rc-advice" className="pt-h2">Lời dặn của bác sĩ</h2>
          {r.advice ? <p className="pt-text pt-pre">{r.advice}</p> : <p className="pt-none">Không có lời dặn</p>}
        </div>
        <div className="pt-follow" aria-label="Hẹn tái khám">
          <div className="pt-muted pt-small">Hẹn tái khám</div>
          {!r.followUp ? <p className="pt-none">Không hẹn tái khám</p> : (
            <>
              <div className="pt-follow-date">{dmy(r.followUp.date)}</div>
              {r.followUp.bookingCode ? (
                <div className="pt-small">Đã đặt lịch <Link to="/me/appointments">{r.followUp.bookingCode}</Link></div>
              ) : r.followUp.canBook ? (
                <Button type="primary" size="large" onClick={() => navigate(BOOKING_PATH)}>Đặt lịch tái khám</Button>
              ) : null}
            </>
          )}
        </div>
      </section>
    </div>
  )
}

/** Một chỉ định: chờ kết quả / kết quả chữ + bảng chỉ số + nút xem file (AC-29…AC-31). */
function Lab({ appointmentId, l }: { appointmentId: number; l: LabResult }) {
  const { message } = App.useApp()
  const [opening, setOpening] = useState(false)
  const waiting = l.status === 'ORDERED'

  const openFile = async () => {
    // Mở tab trống ngay trong lúc bấm (tránh bị chặn popup), gán blob khi tải xong
    const tab = window.open('', '_blank')
    setOpening(true)
    try {
      const blob = await patientApi.labFile(appointmentId, l.id)
      const url = URL.createObjectURL(blob)
      if (tab && INLINE_FILE_TYPES.includes(blob.type)) {
        tab.opener = null
        tab.location.href = url
      } else {
        tab?.close()
        const a = document.createElement('a')
        a.href = url
        a.download = `ket-qua-${l.id}`
        a.click()
      }
      setTimeout(() => URL.revokeObjectURL(url), 60_000)
    } catch (e) {
      tab?.close()
      // body lỗi là Blob khi responseType = blob
      const status = axios.isAxiosError(e) ? e.response?.status : undefined
      message.error(status === 404 ? 'Không tìm thấy file kết quả' : errorMessage(e))
    } finally {
      setOpening(false)
    }
  }

  return (
    <div className="pt-lab">
      <div className="pt-lab-head">
        <div>
          <b>{l.serviceName}</b>
          <div className="pt-muted pt-small">{waiting ? 'Chờ kết quả' : l.resultAt ? `Có kết quả ${atTime(l.resultAt)}` : 'Đã có kết quả'}</div>
        </div>
        {l.hasFile && (
          <Button size="large" icon={<FileImageOutlined />} loading={opening} onClick={openFile}>Xem ảnh kết quả</Button>
        )}
      </div>
      {l.values.length > 0 && (
        <div className="pt-table-wrap">
          <table className="pt-table">
            <thead>
              <tr><th scope="col">Chỉ số</th><th scope="col">Kết quả</th><th scope="col">Đơn vị</th><th scope="col">Khoảng tham chiếu</th><th scope="col">Đánh giá</th></tr>
            </thead>
            <tbody>
              {l.values.map((x, i) => (
                <tr key={i}>
                  <td>{x.code}</td>
                  <td><b>{x.value}</b></td>
                  <td>{x.unit}</td>
                  <td>{refRange(x)}</td>
                  <td>{x.flag && <span className={`pt-flag pt-flag-${x.flag.toLowerCase()}`}>{FLAG_LABEL[x.flag]}</span>}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {!waiting && l.resultText && <p className="pt-text">Kết luận: {l.resultText}</p>}
    </div>
  )
}
