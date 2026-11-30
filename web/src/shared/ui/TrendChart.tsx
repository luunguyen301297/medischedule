import { useId } from 'react'

export interface TrendPoint {
  /** 'YYYY-MM-DD' */
  date: string
  value: number
  /** Điểm vượt khoảng tham chiếu: tô màu cảnh báo, to hơn */
  out?: boolean
}

export interface TrendSeries {
  name: string
  points: TrendPoint[]
  /** Màu đường: biến CSS --ms-*; mặc định màu chủ đạo */
  color?: string
}

interface Props {
  /** Tên biểu đồ cho trình đọc màn hình (bảng số liệu đi kèm là nguồn chính) */
  label: string
  series: TrendSeries[]
  unit?: string | null
  refLow?: number | null
  refHigh?: number | null
}

// Khung vẽ gần kích thước hiển thị thật (thẻ ~300–400px) để chữ trục không bị thu nhỏ quá
const W = 360
const H = 180
const PAD = { l: 36, r: 8, t: 10, b: 24 }

const day = (d: string) => Date.parse(`${d.slice(0, 10)}T00:00:00Z`)
const short = (d: string) => {
  const [y, m, dd] = d.slice(0, 10).split('-')
  return `${dd}/${m}/${y.slice(2)}`
}
const fmt = (v: number) => (Number.isInteger(v) ? String(v) : v.toFixed(1)).replace('.', ',')

/**
 * Biểu đồ đường theo ngày, SVG tự vẽ (không thêm thư viện). Vùng tham chiếu tô nhạt; điểm vượt khoảng tô màu lỗi.
 * Màu chỉ lấy từ biến --ms-*. Luôn đặt kèm bảng số liệu (biểu đồ là role="img").
 */
export default function TrendChart({ label, series, unit, refLow, refHigh }: Props) {
  const clipId = useId()
  const all = series.flatMap((s) => s.points)
  if (all.length === 0) return null

  const xs = all.map((p) => day(p.date))
  let x0 = Math.min(...xs)
  let x1 = Math.max(...xs)
  if (x0 === x1) {
    x0 -= 86_400_000
    x1 += 86_400_000
  }
  const ys = [...all.map((p) => p.value), ...(refLow != null ? [refLow] : []), ...(refHigh != null ? [refHigh] : [])]
  let y0 = Math.min(...ys)
  let y1 = Math.max(...ys)
  const span = y1 - y0 || Math.abs(y1) || 1
  y0 -= span * 0.15
  y1 += span * 0.15
  if (Math.min(...ys) >= 0 && y0 < 0) y0 = 0

  const px = (t: number) => PAD.l + ((t - x0) / (x1 - x0)) * (W - PAD.l - PAD.r)
  const py = (v: number) => PAD.t + (1 - (v - y0) / (y1 - y0)) * (H - PAD.t - PAD.b)

  const ticks = Array.from({ length: 4 }, (_, i) => y0 + ((y1 - y0) * i) / 3)
  const dates = [...new Set(all.map((p) => p.date.slice(0, 10)))].sort()
  const xLabels = dates.length <= 4 ? dates : [dates[0], dates[Math.floor(dates.length / 2)], dates[dates.length - 1]]

  const bandTop = refHigh != null ? py(Math.min(refHigh, y1)) : PAD.t
  const bandBottom = refLow != null ? py(Math.max(refLow, y0)) : H - PAD.b
  const hasBand = refLow != null || refHigh != null

  return (
    <svg
      viewBox={`0 0 ${W} ${H}`}
      className="ms-trend"
      role="img"
      aria-label={`${label}${unit ? ` (${unit})` : ''}: ${dates.length} lần đo, xem bảng số liệu bên dưới`}
      style={{ width: '100%', height: 'auto', display: 'block' }}
    >
      <defs>
        <clipPath id={clipId}>
          <rect x={PAD.l} y={PAD.t} width={W - PAD.l - PAD.r} height={H - PAD.t - PAD.b} />
        </clipPath>
      </defs>
      {hasBand && (
        <rect
          x={PAD.l}
          y={bandTop}
          width={W - PAD.l - PAD.r}
          height={Math.max(0, bandBottom - bandTop)}
          style={{ fill: 'var(--ms-primary-soft)' }}
          clipPath={`url(#${clipId})`}
        />
      )}
      {ticks.map((t) => (
        <g key={t}>
          <line x1={PAD.l} x2={W - PAD.r} y1={py(t)} y2={py(t)} style={{ stroke: 'var(--ms-border)' }} strokeWidth={1} />
          <text x={PAD.l - 8} y={py(t) + 4} textAnchor="end" fontSize={11} style={{ fill: 'var(--ms-ink-soft)' }}>
            {fmt(t)}
          </text>
        </g>
      ))}
      {[refLow, refHigh].map((r, i) =>
        r == null ? null : (
          <line
            key={i}
            x1={PAD.l}
            x2={W - PAD.r}
            y1={py(r)}
            y2={py(r)}
            strokeDasharray="4 4"
            strokeWidth={1}
            style={{ stroke: 'var(--ms-primary)' }}
          />
        ),
      )}
      {xLabels.map((d, i) => (
        <text
          key={d}
          x={px(day(d))}
          y={H - 6}
          textAnchor={xLabels.length > 1 && i === 0 ? 'start' : i === xLabels.length - 1 && i > 0 ? 'end' : 'middle'}
          fontSize={11}
          style={{ fill: 'var(--ms-ink-soft)' }}
        >
          {short(d)}
        </text>
      ))}
      {series.map((s) => {
        const pts = [...s.points].sort((a, b) => day(a.date) - day(b.date))
        const color = s.color ?? 'var(--ms-primary)'
        return (
          <g key={s.name}>
            <polyline
              points={pts.map((p) => `${px(day(p.date))},${py(p.value)}`).join(' ')}
              fill="none"
              strokeWidth={2}
              strokeLinejoin="round"
              style={{ stroke: color }}
            />
            {pts.map((p, i) => (
              <circle
                key={`${p.date}-${i}`}
                cx={px(day(p.date))}
                cy={py(p.value)}
                r={p.out ? 4.5 : 3}
                strokeWidth={2}
                style={{ fill: p.out ? 'var(--ms-error)' : 'var(--ms-surface)', stroke: p.out ? 'var(--ms-error)' : color }}
              >
                <title>{`${s.name} ${short(p.date)}: ${fmt(p.value)}${unit ? ` ${unit}` : ''}`}</title>
              </circle>
            ))}
          </g>
        )
      })}
    </svg>
  )
}
