import { LockOutlined, UserOutlined } from '@ant-design/icons'
import { App, Button, Form, Input } from 'antd'
import { useState } from 'react'
import { useLocation, useNavigate } from 'react-router'
import { authApi, type TokenResponse } from '../api'
import RegisterDialog from '../components/RegisterDialog'
import { errorMessage, tokenStore } from '@/shared/api/http'
import { LandingLayout } from '@/features/landing'

/** Trang đăng nhập; đăng ký mở dạng dialog trên trang này (/register mở sẵn dialog). */
export default function LoginPage() {
  const navigate = useNavigate()
  const { pathname, state } = useLocation()
  const { message } = App.useApp()
  const [loading, setLoading] = useState(false)
  const [registerOpen, setRegisterOpen] = useState(pathname === '/register')

  const enter = (res: TokenResponse) => {
    tokenStore.set(res.accessToken)
    // Bệnh nhân mở khu /me/* khi chưa đăng nhập: quay lại đúng trang đó (AC-02); chỉ nhận đường dẫn nội bộ /me/
    const from = (state as { from?: unknown } | null)?.from
    const back = typeof from === 'string' && from.startsWith('/me/') && !from.startsWith('//') ? from : null
    navigate(res.user.role === 'PATIENT' && back ? back : res.user.role === 'ADMIN' ? '/admin' : '/', { replace: true })
  }

  const closeRegister = () => {
    setRegisterOpen(false)
    if (pathname === '/register') navigate('/login', { replace: true })
  }

  const onFinish = async (v: { login: string; password: string }) => {
    setLoading(true)
    try {
      enter(await authApi.login(v.login, v.password))
    } catch (e) {
      message.error(errorMessage(e))
    } finally {
      setLoading(false)
    }
  }

  return (
    <LandingLayout
      title="Đăng nhập"
      onRegister={() => setRegisterOpen(true)}
    >
      {/* Không để trình duyệt tự điền: ô trống hiện placeholder như form đặt lịch */}
      <Form layout="vertical" size="large" onFinish={onFinish} requiredMark={false} autoComplete="off">
        <Form.Item
          name="login"
          rules={[{ required: true, whitespace: true, message: 'Nhập email, số điện thoại hoặc tên đăng nhập' }]}
        >
          <Input prefix={<UserOutlined />} placeholder="Email, số điện thoại hoặc tên đăng nhập" aria-label="Email, số điện thoại hoặc tên đăng nhập" autoComplete="off" />
        </Form.Item>
        <Form.Item name="password" rules={[{ required: true, message: 'Nhập mật khẩu' }]}>
          <Input.Password prefix={<LockOutlined />} placeholder="Mật khẩu" aria-label="Mật khẩu" autoComplete="new-password" />
        </Form.Item>
        <Button type="primary" htmlType="submit" block loading={loading} style={{ marginTop: 8 }}>
          Đăng nhập
        </Button>
      </Form>
      <div className="auth-switch">
        Chưa có tài khoản?{' '}
        <Button type="link" className="auth-switch-link" onClick={() => setRegisterOpen(true)}>
          Đăng ký ngay
        </Button>
      </div>
      <RegisterDialog open={registerOpen} onClose={closeRegister} onDone={enter} />
    </LandingLayout>
  )
}
