import { ArrowLeftOutlined, CopyOutlined, KeyOutlined, LockOutlined, SafetyCertificateOutlined, UserOutlined } from '@ant-design/icons'
import { Alert, App, Button, Checkbox, Form, Input, Typography } from 'antd'
import { useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router'
import { LandingLayout } from '@/features/landing'
import { errorMessage, tokenStore } from '@/shared/api/http'
import QrCodeBox from '@/shared/ui/QrCodeBox'
import { authApi, trustedDeviceStore, type StartDoctorActivationResponse } from '../api'

/**
 * Trang Kích hoạt tài khoản bác sĩ lần đầu (/activate-doctor — D0-B):
 *   1. Nhập định danh (Mã bác sĩ / email / tên đăng nhập) + Mã kích hoạt 1 lần do Admin gửi (A1b).
 *   2. Đặt mật khẩu mới + Thiết lập 2FA TOTP (Google Authenticator) + Cam kết bảo mật bệnh án.
 */
export default function ActivateDoctorPage() {
  const navigate = useNavigate()
  const [params] = useSearchParams()
  const { message } = App.useApp()
  const [loading, setLoading] = useState(false)
  const [stepData, setStepData] = useState<StartDoctorActivationResponse | null>(null)
  const [rawLogin, setRawLogin] = useState(params.get('login') ?? '')

  const onStart = async (v: { login: string; activationCode: string }) => {
    setLoading(true)
    try {
      const res = await authApi.startDoctorActivation(v.login.trim(), v.activationCode.trim())
      setRawLogin(v.login.trim())
      setStepData(res)
      message.success('Mã kích hoạt hợp lệ. Vui lòng thiết lập mật khẩu mới và 2FA TOTP.')
    } catch (e) {
      message.error(errorMessage(e))
    } finally {
      setLoading(false)
    }
  }

  const onComplete = async (v: {
    newPassword: string
    confirmPassword: string
    totpCode: string
    acceptedConfidentiality: boolean
    rememberDevice?: boolean
  }) => {
    if (!stepData) return
    setLoading(true)
    try {
      const res = await authApi.completeDoctorActivation({
        activationSessionToken: stepData.activationSessionToken,
        newPassword: v.newPassword,
        totpCode: v.totpCode.trim(),
        acceptedConfidentiality: !!v.acceptedConfidentiality,
        rememberDevice: !!v.rememberDevice,
        deviceLabel: typeof navigator !== 'undefined' ? navigator.userAgent.slice(0, 120) : 'Máy tính phòng khám',
      })
      if (res.accessToken) {
        tokenStore.set(res.accessToken)
        if (res.trustedDeviceToken) {
          trustedDeviceStore.save(res.user, rawLogin, res.trustedDeviceToken)
        }
        message.success('Đã kích hoạt tài khoản bác sĩ và bật bảo mật 2FA TOTP!')
        navigate('/doctor/queue', { replace: true })
      }
    } catch (e) {
      message.error(errorMessage(e))
    } finally {
      setLoading(false)
    }
  }

  return (
    <LandingLayout
      title={stepData ? 'Thiết lập mật khẩu & 2FA TOTP' : 'Kích hoạt tài khoản Bác sĩ'}
      onRegister={() => navigate('/login')}
    >
      {!stepData ? (
        <>
          <Alert
            type="info"
            showIcon
            style={{ marginBottom: 16 }}
            message="Dành cho bác sĩ mới được cấp tài khoản hoặc vừa được Quản trị viên cấp lại mã kích hoạt."
          />
          <Form
            layout="vertical"
            size="large"
            initialValues={{ login: rawLogin }}
            onFinish={onStart}
            requiredMark={false}
            autoComplete="off"
          >
            <Form.Item
              name="login"
              label="Mã bác sĩ / Email / Tên đăng nhập"
              rules={[{ required: true, whitespace: true, message: 'Nhập Mã bác sĩ (vd. BS0018), email hoặc tên đăng nhập' }]}
            >
              <Input prefix={<UserOutlined />} placeholder="VD: BS0018 hoặc bs.minhkhoa@phongkham.vn" />
            </Form.Item>
            <Form.Item
              name="activationCode"
              label="Mã kích hoạt một lần (do Admin cấp)"
              rules={[{ required: true, whitespace: true, message: 'Nhập mã kích hoạt (VD: MS-XXXX-XXXX)' }]}
            >
              <Input prefix={<KeyOutlined />} placeholder="MS-XXXX-XXXX" style={{ textTransform: 'uppercase' }} />
            </Form.Item>
            <Button type="primary" htmlType="submit" block loading={loading}>
              Tiếp tục thiết lập 2FA
            </Button>
          </Form>
          <div className="auth-switch">
            <Button type="link" icon={<ArrowLeftOutlined />} className="auth-switch-link" onClick={() => navigate('/login')}>
              Quay lại Đăng nhập
            </Button>
          </div>
        </>
      ) : (
        <Form layout="vertical" size="middle" onFinish={onComplete} requiredMark={false} autoComplete="off">
          <div
            style={{
              padding: 12,
              marginBottom: 14,
              borderRadius: 8,
              border: '1px solid var(--ms-border)',
              background: 'var(--ms-primary-soft)',
              fontSize: 14,
            }}
          >
            <div>
              <b>{stepData.fullName}</b> {stepData.doctorCode ? `· Mã BS: ${stepData.doctorCode}` : ''}
            </div>
            <div style={{ color: 'var(--ms-ink-soft)' }}>
              {stepData.email} {stepData.username ? `(${stepData.username})` : ''}
            </div>
          </div>

          <Form.Item
            name="newPassword"
            label="1. Đặt mật khẩu cá nhân mới"
            rules={[
              { required: true, message: 'Nhập mật khẩu mới' },
              { min: 8, message: 'Mật khẩu tối thiểu 8 ký tự' },
            ]}
          >
            <Input.Password prefix={<LockOutlined />} placeholder="Tối thiểu 8 ký tự" autoComplete="new-password" />
          </Form.Item>

          <Form.Item
            name="confirmPassword"
            label="Nhập lại mật khẩu mới"
            dependencies={['newPassword']}
            rules={[
              { required: true, message: 'Xác nhận lại mật khẩu mới' },
              ({ getFieldValue }) => ({
                validator(_, value) {
                  if (!value || getFieldValue('newPassword') === value) return Promise.resolve()
                  return Promise.reject(new Error('Mật khẩu nhập lại không khớp'))
                },
              }),
            ]}
          >
            <Input.Password prefix={<LockOutlined />} placeholder="Nhập lại mật khẩu mới" autoComplete="new-password" />
          </Form.Item>

          <div
            style={{
              padding: 14,
              marginBottom: 14,
              borderRadius: 8,
              border: '1px solid var(--ms-border)',
              display: 'grid',
              gap: 10,
              justifyItems: 'center',
              textAlign: 'center',
            }}
          >
            <div style={{ fontWeight: 600 }}>2. Quét mã QR bằng Google Authenticator</div>
            <QrCodeBox value={stepData.otpauthUri} size={164} />
            <div style={{ fontSize: 13, color: 'var(--ms-ink-soft)' }}>
              Không quét được mã QR? Nhập thủ công khóa thiết lập:
              <div style={{ marginTop: 4 }}>
                <Typography.Text code copyable={{ icon: <CopyOutlined /> }}>
                  {stepData.totpSecret}
                </Typography.Text>
              </div>
            </div>
          </div>

          <Form.Item
            name="totpCode"
            label="Nhập mã xác thực 6 chữ số hiển thị trên ứng dụng"
            rules={[
              { required: true, message: 'Nhập mã TOTP 6 chữ số' },
              { pattern: /^\s*\d{6}\s*$/, message: 'Mã TOTP gồm đúng 6 chữ số' },
            ]}
          >
            <Input
              prefix={<SafetyCertificateOutlined />}
              placeholder="000000"
              maxLength={6}
              inputMode="numeric"
              style={{ letterSpacing: 4, fontWeight: 600 }}
            />
          </Form.Item>

          <div
            style={{
              padding: 12,
              marginBottom: 10,
              borderRadius: 8,
              border: '1px solid var(--ms-border)',
              background: 'var(--ms-surface)',
              fontSize: 13,
              color: 'var(--ms-ink-soft)',
              lineHeight: 1.5,
            }}
          >
            <b style={{ color: 'var(--ms-ink)' }}>3. Cam kết bảo mật hồ sơ bệnh án điện tử (EMR):</b>
            <div>
              Tôi cam kết bảo mật thông tin bệnh nhân, chỉ tra cứu và trích sao hồ sơ bệnh án phục vụ khám chữa bệnh,
              không chia sẻ tài khoản hoặc thiết bị xác thực 2FA cho người khác. Mọi thao tác đều được ghi nhận Audit Log.
            </div>
          </div>

          <Form.Item
            name="acceptedConfidentiality"
            valuePropName="checked"
            rules={[
              {
                validator: (_, v) =>
                  v ? Promise.resolve() : Promise.reject(new Error('Bạn cần đồng ý Cam kết bảo mật bệnh án')),
              },
            ]}
          >
            <Checkbox>Tôi đã đọc và cam kết tuân thủ quy định bảo mật bệnh án</Checkbox>
          </Form.Item>

          <Form.Item name="rememberDevice" valuePropName="checked" style={{ marginBottom: 14 }}>
            <Checkbox>Ghi nhớ thiết bị cố định trong phòng khám 30 ngày</Checkbox>
          </Form.Item>

          <div style={{ display: 'flex', gap: 8 }}>
            <Button onClick={() => setStepData(null)} disabled={loading}>
              Quay lại
            </Button>
            <Button type="primary" htmlType="submit" block loading={loading}>
              Hoàn tất kích hoạt & Đăng nhập
            </Button>
          </div>
        </Form>
      )}
    </LandingLayout>
  )
}
