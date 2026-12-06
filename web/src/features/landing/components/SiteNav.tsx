import { PhoneOutlined } from '@ant-design/icons'
import type { ReactNode } from 'react'
import './site-nav.css'

export function Logo({ name }: { name: string }) {
  return (
    <div className="brand-logo">
      <span className="brand-mark" aria-hidden="true">
        <svg width="22" height="22" viewBox="0 0 24 24" fill="currentColor"><path d="M9 2h6v7h7v6h-7v7H9v-7H2V9h7z" /></svg>
      </span>
      {name}
    </div>
  )
}

/**
 * Thanh điều hướng dùng chung cho trang chủ và khu bệnh nhân, để hai nơi cùng vị trí logo, mục điều hướng, hotline và
 * tài khoản. `children` là các mục điều hướng (button hoặc link; link đang mở thêm class `on`), `right` là cụm tài khoản.
 */
export default function SiteNav({ brandName, hotline, onHome, homeLabel, children, right }: {
  brandName: string
  hotline?: string
  onHome: () => void
  homeLabel: string
  children: ReactNode
  right: ReactNode
}) {
  return (
    <header className="site-nav">
      <button type="button" className="nav-home" onClick={onHome} aria-label={homeLabel}>
        <Logo name={brandName} />
      </button>
      <nav aria-label="Điều hướng trang">{children}</nav>
      <div className="nav-right">
        {hotline && <span className="nav-hotline"><PhoneOutlined /> {hotline}</span>}
        {right}
      </div>
    </header>
  )
}
