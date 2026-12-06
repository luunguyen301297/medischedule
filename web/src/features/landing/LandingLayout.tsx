import { CheckCircleFilled, ClockCircleOutlined, EnvironmentOutlined, LoginOutlined, PhoneOutlined } from '@ant-design/icons'
import { useQuery } from '@tanstack/react-query'
import { Button } from 'antd'
import { useEffect, useState, type ReactNode } from 'react'
import { Link, useLocation, useNavigate } from 'react-router'
import { contentApi, DEFAULT_HOMEPAGE } from './api'
import { readBookingPrefill } from './bookingPrefill'
import BookingWidget, { type Booker } from './components/BookingWidget'
import SiteNav, { Logo } from './components/SiteNav'
import TopDoctors from './components/TopDoctors'
import { AiChatWidget, CustomerChatWidget } from '@/features/support'
import Reveal from '@/shared/ui/Reveal'
import './landing.css'

const scrollToId = (id: string) => document.getElementById(id)?.scrollIntoView({ behavior: 'smooth' })

/**
 * Trang giới thiệu công khai kèm form đăng nhập (đăng ký mở dialog). Nội dung ở /admin/homepage, 3 loại:
 *  1. booking  — đặt lịch khám + giới thiệu cơ bản, đầu trang
 *  2. intro    — giới thiệu chung song song form đăng nhập / đăng ký
 *  3. sections — nhiều cụm thông tin kèm ảnh nền
 * Mỗi cụm trượt vào khi cuộn tới (components/Reveal).
 */
export default function LandingLayout({
  title,
  subtitle,
  onRegister,
  children,
  account,
}: {
  title?: string
  subtitle?: string
  /** Nút Đăng ký trên thanh điều hướng (trang đăng nhập mở dialog đăng ký) */
  onRegister?: () => void
  /** Form đăng nhập; không truyền thì ẩn cụm giới thiệu + đăng nhập */
  children?: ReactNode
  /** Người đã đăng nhập: thay nút Đăng ký / Đăng nhập bằng `menu`, đặt lịch cho mình không cần nhập họ tên / SĐT,
   *  ẩn các cụm giới thiệu ảnh nền và chân trang liên hệ (hotline vẫn ở thanh điều hướng) */
  account?: { menu: ReactNode; booker: Booker }
}) {
  const { data = DEFAULT_HOMEPAGE } = useQuery({ queryKey: ['homepage'], queryFn: contentApi.homepage, staleTime: 60_000 })
  const specialties = useQuery({ queryKey: ['public', 'specialties'], queryFn: contentApi.specialties })
  const doctors = useQuery({ queryKey: ['public', 'doctors'], queryFn: contentApi.doctors, staleTime: 60_000 })
  const { booking, intro, sections } = data
  const counts = { specialties: specialties.data?.length, doctors: doctors.data?.length }
  const byId = new Map((doctors.data ?? []).map((d) => [d.userId, d]))
  const topDoctors = (booking.topDoctorIds ?? []).flatMap((id) => byId.get(id) ?? [])
  const shown = account ? [] : sections.filter((s) => s.active && s.title)

  // Tải lại trang (F5) luôn mở ở đầu trang, không để trình duyệt khôi phục vị trí cuộn cũ. Mở kèm #id (vd. nút
  // "Đặt lịch khám" ở khu bệnh nhân dẫn tới /#dat-lich) thì cuộn tới cụm đó.
  // Mở từ thông báo nhắc tái khám (router state, không qua URL): chọn sẵn ngày ở form đặt lịch, cuộn tới form, rồi xoá
  // state để F5 / quay lại không điền lại. Không có prefill thì giữ hành vi cũ.
  const location = useLocation()
  const navigate = useNavigate()
  const [prefill] = useState(() => readBookingPrefill(location.state))
  useEffect(() => {
    if ('scrollRestoration' in history) history.scrollRestoration = 'manual'
    const id = prefill ? 'dat-lich' : window.location.hash.slice(1)
    if (id && document.getElementById(id)) requestAnimationFrame(() => scrollToId(id))
    else window.scrollTo(0, 0)
    if (prefill) navigate(location.pathname + location.hash, { replace: true, state: null })
    // Chỉ chạy lúc mở trang
  }, [])

  return (
    <div className="landing">
      {/* ---------- Thanh điều hướng ---------- */}
      <SiteNav
        brandName={intro.brandName}
        hotline={intro.hotline}
        onHome={() => window.scrollTo({ top: 0, behavior: 'smooth' })}
        homeLabel="Về đầu trang"
        right={account ? account.menu : (
          <>
            <Button onClick={onRegister}>Đăng ký</Button>
            <Button type="primary" onClick={() => scrollToId('tai-khoan')}>Đăng nhập</Button>
          </>
        )}
      >
        <button type="button" onClick={() => scrollToId('dat-lich')}>Đặt lịch khám</button>
        {shown.length > 0 && <button type="button" onClick={() => scrollToId('kham-pha')}>Dịch vụ</button>}
        {!account && <button type="button" onClick={() => scrollToId('lien-he')}>Liên hệ</button>}
        {/* Bệnh nhân đã đăng nhập: lối vào khu bệnh nhân /me/* (cùng thanh với khu bệnh nhân) */}
        {account && <Link to="/me/appointments">Lịch hẹn của tôi</Link>}
        {account && <Link to="/me/history">Lịch sử khám</Link>}
        {account && <Link to="/me/profile">Hồ sơ bệnh án</Link>}
      </SiteNav>

      {/* ---------- 1. Đặt lịch khám + giới thiệu cơ bản ---------- */}
      <section id="dat-lich" className="booking-hero">
        <Reveal from="left" className="booking-copy">
          {booking.badge && <span className="booking-badge">{booking.badge}</span>}
          <h1>{booking.title}</h1>
          {booking.subtitle && <p className="booking-sub">{booking.subtitle}</p>}
          <ul className="booking-highlights">
            {booking.highlights.filter(Boolean).map((h, i) => (
              <li key={i}><CheckCircleFilled aria-hidden="true" /> {h}</li>
            ))}
          </ul>
          {booking.stats.length > 0 && (
            <dl className="booking-stats">
              {booking.stats.map((s, i) => (
                <div key={i}>
                  <dt>{s.source && counts[s.source] != null ? `${counts[s.source]}+` : s.value}</dt>
                  <dd>{s.label}</dd>
                </div>
              ))}
            </dl>
          )}
          <TopDoctors doctors={topDoctors} booker={account?.booker} />
        </Reveal>
        <Reveal from="right" delay={120} className="booking-card">
          <BookingWidget
            specialties={specialties.data}
            loadFailed={specialties.isError && !specialties.data}
            note={booking.note}
            booker={account?.booker}
            prefillDate={account ? prefill?.date ?? undefined : undefined}
          />
        </Reveal>
      </section>

      {/* ---------- 2. Giới thiệu chung + đăng nhập / đăng ký ---------- */}
      {children && <section id="tai-khoan" className="hero">
        <Reveal from="left" className="hero-brand">
          <Logo name={intro.brandName} />
          <div className="hero-copy">
            <h2>{intro.headline}</h2>
            {intro.subheadline && <p>{intro.subheadline}</p>}
            {/* Cùng kiểu danh sách check của cụm đặt lịch */}
            <ul className="booking-highlights">
              {intro.features.filter((f) => f.title).map((f, i) => (
                <li key={i}><CheckCircleFilled aria-hidden="true" /> {f.title}</li>
              ))}
            </ul>
          </div>
          <div className="hero-foot">{intro.footer}</div>
        </Reveal>

        <Reveal from="right" delay={120} className="hero-form">
          <div className="auth-panel">
            {/* Cùng kiểu đầu thẻ đặt lịch: icon + tiêu đề, gạch đứt bên dưới */}
            <div className="booking-card-head">
              <span className="booking-card-icon" aria-hidden="true"><LoginOutlined /></span>
              <h2>{title}</h2>
            </div>
            {subtitle && <p className="auth-sub">{subtitle}</p>}
            {children}
          </div>
        </Reveal>
      </section>}

      {/* ---------- 3. Các cụm thông tin kèm ảnh nền ---------- */}
      <div id="kham-pha">
        {shown.map((s, i) => (
          <section
            key={i}
            className={`img-section img-${s.align}`}
            style={s.imageUrl ? { backgroundImage: `url("${s.imageUrl}")` } : undefined}
          >
            <Reveal from={s.align === 'right' ? 'right' : 'left'} className="img-card">
              {s.eyebrow && <span className="img-eyebrow">{s.eyebrow}</span>}
              <h2>{s.title}</h2>
              {s.description && <p>{s.description}</p>}
              {s.buttonText && (
                <Button size="large" className="btn-accent" onClick={() => scrollToId('dat-lich')}>
                  {s.buttonText}
                </Button>
              )}
            </Reveal>
          </section>
        ))}
      </div>

      {/* ---------- Liên hệ ---------- */}
      {!account && <footer id="lien-he" className="site-foot">
        <Reveal from="up" className="foot-grid">
          <Logo name={intro.brandName} />
          {intro.address && <div><EnvironmentOutlined /> {intro.address}</div>}
          {intro.hotline && <div><PhoneOutlined /> {intro.hotline}</div>}
          {intro.workingHours && <div><ClockCircleOutlined /> {intro.workingHours}</div>}
        </Reveal>
      </footer>}

      {/* Trợ lý AI: nút ngay trên nút CSKH; hai khung chat mở bên trái cột nút, cùng chỗ và loại trừ nhau */}
      <AiChatWidget />
      {/* Ô chat CSKH nổi góc phải dưới: khách vãng lai và bệnh nhân; vai trò khác tự ẩn (AC-12) */}
      <CustomerChatWidget />
    </div>
  )
}
