import { QRCode } from 'antd'

/**
 * Hiển thị mã QR TOTP chuẩn otpauth:// được dựng hoàn toàn nội bộ trên trình duyệt (Ant Design QRCode SVG),
 * tuyệt đối không gọi dịch vụ bên thứ ba để bảo mật khóa bí mật TOTP của bác sĩ.
 */
export default function QrCodeBox({ value, size = 180 }: { value: string; size?: number }) {
  return (
    <div
      style={{
        display: 'inline-flex',
        padding: 12,
        border: '1px solid var(--ms-border)',
        borderRadius: 10,
        background: 'var(--ms-surface)',
      }}
    >
      <QRCode value={value} size={size} bordered={false} type="svg" errorLevel="M" />
    </div>
  )
}
