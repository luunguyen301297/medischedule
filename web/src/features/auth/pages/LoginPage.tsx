import { ArrowLeftOutlined, KeyOutlined, LockOutlined, SafetyCertificateOutlined, UserOutlined } from '@ant-design/icons'
import { Alert, App, Button, Checkbox, Form, Input, Modal } from 'antd'
import { useState } from 'react'
import { useLocation, useNavigate } from 'react-router'
import { authApi, trustedDeviceStore, type TokenResponse } from '../api'
import RegisterDialog from '../components/RegisterDialog'
import { errorCode, errorMessage, fieldErrors, tokenStore } from '@/shared/api/http'
import { LandingLayout } from '@/features/landing'

/** Trang đăng nhập; hỗ trợ 2FA TOTP bác sĩ + ghi nhớ thiết bị 30 ngày + quên mật khẩu/mất 2FA (D0-A) & kích hoạt (D0-B). */
export default function LoginPage() {
  const navigate = useNavigate()
  const { pathname, state } = useLocation()
  const { message } = App.useApp()
  const [loading, setLoading] = useState(false)
  const [registerOpen, setRegisterOpen] = useState(pathname === '/register')
  const [mfaStep, setMfaStep] = useState<{ mfaToken: string; fullName: string; rawLogin: string } | null>(null)
  const [recoveryOpen, setRecoveryOpen] = useState(false)
  const [recoveryLoading, setRecoveryLoading] = useState(false)
  const [recoveryForm] = Form.useForm<{ login: string; reason: string }>()

  const enter = (res: TokenResponse, rawLogin?: string) => {
    if (!res.accessToken) return
    tokenStore.set(res.accessToken)
    if (res.trustedDeviceToken) {
      trustedDeviceStore.save(res.user, rawLogin, res.trustedDeviceToken)
    }
    // Bệnh nhân mở khu /me/* khi chưa đăng nhập: quay lại đúng trang đó (AC-02); chỉ nhận đường dẫn nội bộ /me/
    const from = (state as { from?: unknown } | null)?.from
    const back = typeof from === 'string' && from.startsWith('/me/') && !from.startsWith('//') ? from : null
    navigate(
      res.user.role === 'PATIENT' && back
        ? back
        : res.user.role === 'ADMIN'
          ? '/admin'
          : res.user.role === 'DOCTOR'
            ? '/doctor/queue'
            : '/',
      { replace: true },
    )
  }

  const closeRegister = () => {
    setRegisterOpen(false)
    if (pathname === '/register') navigate('/login', { replace: true })
  }

  const onFinish = async (v: { login: string; password: string }) => {
    setLoading(true)
    try {
      const loginTrim = v.login.trim()
      const savedDeviceToken = trustedDeviceStore.get(loginTrim)
      const res = await authApi.login(loginTrim, v.password, savedDeviceToken)
      if (res.mfaRequired && res.mfaToken) {
        setMfaStep({ mfaToken: res.mfaToken, fullName: res.user.fullName, rawLogin: loginTrim })
        return
      }
      enter(res, loginTrim)
    } catch (e) {
      if (errorCode(e) === 'DOCTOR_ACTIVATION_REQUIRED') {
        const hint = fieldErrors(e)?.login ?? v.login.trim()
        message.warning(errorMessage(e))
        navigate(`/activate-doctor?login=${encodeURIComponent(hint)}`)
        return
      }
      message.error(errorMessage(e))
    } finally {
      setLoading(false)
    }
  }

  const onVerifyMfa = async (v: { totpCode: string; rememberDevice?: boolean }) => {
    if (!mfaStep) return
    setLoading(true)
    try {
      const res = await authApi.verifyTwoFactor({
        mfaToken: mfaStep.mfaToken,
        totpCode: v.totpCode.trim(),
        rememberDevice: !!v.rememberDevice,
        deviceLabel: typeof navigator !== 'undefined' ? navigator.userAgent.slice(0, 120) : 'Máy tính phòng khám',
      })
      enter(res, mfaStep.rawLogin)
    } catch (e) {
      message.error(errorMessage(e))
      if (errorCode(e) === 'MFA_SESSION_EXPIRED' || errorCode(e) === 'MFA_TOO_MANY_ATTEMPTS') {
        setMfaStep(null)
      }
    } finally {
      setLoading(false)
    }
  }

  const submitRecovery = async (v: { login: string; reason: string }) => {
    setRecoveryLoading(true)
    try {
      const res = await authApi.requestDoctorRecovery(v.login.trim(), v.reason.trim())
      message.success(res.message)
      recoveryForm.resetFields()
      setRecoveryOpen(false)
    } catch (e) {
      message.error(errorMessage(e))
    } finally {
      setRecoveryLoading(false)
    }
  }

  return (
    <LandingLayout
      title={mfaStep ? 'Xác thực 2 lớp TOTP' : 'Đăng nhập'}
      onRegister={() => setRegisterOpen(true)}
    >
      {!mfaStep ? (
        <>
          {/* Không để trình duyệt tự điền: ô trống hiện placeholder như form đặt lịch */}
          <Form layout="vertical" size="large" onFinish={onFinish} requiredMark={false} autoComplete="off">
            <Form.Item
              name="login"
              rules={[{ required: true, whitespace: true, message: 'Nhập Mã bác sĩ, email, SĐT hoặc tên đăng nhập' }]}
            >
              <Input
                prefix={<UserOutlined />}
                placeholder="Email, SĐT, tên đăng nhập hoặc Mã bác sĩ"
                aria-label="Email, số điện thoại, tên đăng nhập hoặc Mã bác sĩ"
                autoComplete="off"
              />
            </Form.Item>
            <Form.Item name="password" rules={[{ required: true, message: 'Nhập mật khẩu' }]}>
              <Input.Password
                prefix={<LockOutlined />}
                placeholder="Mật khẩu"
                aria-label="Mật khẩu"
                autoComplete="new-password"
              />
            </Form.Item>
            <Button type="primary" htmlType="submit" block loading={loading} style={{ marginTop: 8 }}>
              Đăng nhập
            </Button>
          </Form>

          <div
            style={{
              display: 'flex',
              justifyContent: 'space-between',
              flexWrap: 'wrap',
              gap: 8,
              marginTop: 12,
              fontSize: 13,
            }}
          >
            <Button type="link" size="small" icon={<KeyOutlined />} style={{ padding: 0 }} onClick={() => navigate('/activate-doctor')}>
              Kích hoạt tài khoản Bác sĩ
            </Button>
            <Button type="link" size="small" style={{ padding: 0 }} onClick={() => setRecoveryOpen(true)}>
              Quên mật khẩu / Mất 2FA?
            </Button>
          </div>

          <div className="auth-switch">
            Chưa có tài khoản bệnh nhân?{' '}
            <Button type="link" className="auth-switch-link" onClick={() => setRegisterOpen(true)}>
              Đăng ký ngay
            </Button>
          </div>
        </>
      ) : (
        <Form layout="vertical" size="large" onFinish={onVerifyMfa} requiredMark={false} autoComplete="off">
          <Alert
            type="info"
            showIcon
            style={{ marginBottom: 16 }}
            message={`Xin chào ${mfaStep.fullName}`}
            description="Mở ứng dụng Google Authenticator trên điện thoại và nhập mã xác thực 6 chữ số."
          />
          <Form.Item
            name="totpCode"
            rules={[
              { required: true, message: 'Nhập mã TOTP 6 chữ số' },
              { pattern: /^\s*\d{6}\s*$/, message: 'Mã TOTP gồm đúng 6 chữ số' },
            ]}
          >
            <Input
              prefix={<SafetyCertificateOutlined />}
              placeholder="Mã 6 chữ số (VD: 123456)"
              aria-label="Mã TOTP 6 chữ số"
              maxLength={6}
              inputMode="numeric"
              autoFocus
              style={{ letterSpacing: 4, fontWeight: 600 }}
            />
          </Form.Item>
          <Form.Item name="rememberDevice" valuePropName="checked" style={{ marginBottom: 14 }}>
            <Checkbox>Ghi nhớ thiết bị này 30 ngày (chỉ dùng cho máy tính cố định tại phòng khám)</Checkbox>
          </Form.Item>
          <Button type="primary" htmlType="submit" block loading={loading}>
            Xác nhận đăng nhập
          </Button>
          <div style={{ display: 'flex', justifyContent: 'space-between', marginTop: 12 }}>
            <Button type="link" size="small" icon={<ArrowLeftOutlined />} style={{ padding: 0 }} onClick={() => setMfaStep(null)}>
              Đổi tài khoản
            </Button>
            <Button
              type="link"
              size="small"
              style={{ padding: 0 }}
              onClick={() => {
                recoveryForm.setFieldsValue({ login: mfaStep.rawLogin })
                setRecoveryOpen(true)
              }}
            >
              Mất thiết bị 2FA?
            </Button>
          </div>
        </Form>
      )}

      <RegisterDialog open={registerOpen} onClose={closeRegister} onDone={(res) => enter(res)} />

      <Modal
        title="Hỗ trợ Bác sĩ: Quên mật khẩu / Mất thiết bị 2FA"
        open={recoveryOpen}
        okText="Gửi yêu cầu cho Admin"
        cancelText="Đóng"
        confirmLoading={recoveryLoading}
        onOk={() => recoveryForm.submit()}
        onCancel={() => setRecoveryOpen(false)}
        destroyOnClose
      >
        <Alert
          type="info"
          showIcon
          style={{ marginBottom: 14 }}
          message="Quy trình bảo mật bệnh án: Quản trị viên sẽ xác minh trực tiếp và cấp lại Mã kích hoạt một lần để bạn đặt lại mật khẩu và thiết lập thiết bị 2FA mới."
        />
        <Form form={recoveryForm} layout="vertical" requiredMark={false} onFinish={submitRecovery}>
          <Form.Item
            name="login"
            label="Mã bác sĩ / Email / Tên đăng nhập"
            rules={[{ required: true, whitespace: true, message: 'Nhập định danh tài khoản bác sĩ' }]}
          >
            <Input placeholder="VD: BS0018 hoặc email công vụ" />
          </Form.Item>
          <Form.Item
            name="reason"
            label="Tình trạng cần hỗ trợ"
            rules={[{ required: true, whitespace: true, message: 'Mô tả ngắn lý do (quên mật khẩu / đổi điện thoại 2FA)' }]}
          >
            <Input.TextArea rows={3} maxLength={500} placeholder="VD: Đổi điện thoại mới chưa chuyển Google Authenticator, nhờ Admin cấp lại mã kích hoạt." />
          </Form.Item>
        </Form>
      </Modal>
    </LandingLayout>
  )
}
