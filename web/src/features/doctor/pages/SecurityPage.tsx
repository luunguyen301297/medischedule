import { CopyOutlined, DeleteOutlined, LockOutlined, SafetyCertificateOutlined } from '@ant-design/icons'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Alert, App, Button, Checkbox, Descriptions, Form, Input, Space, Spin, Tag, Typography } from 'antd'
import dayjs from 'dayjs'
import { useState } from 'react'
import { authApi, trustedDeviceStore } from '@/features/auth'
import { errorMessage } from '@/shared/api/http'
import QrCodeBox from '@/shared/ui/QrCodeBox'
import { doctorApi, type DoctorTwoFactorSetup } from '../api'

/**
 * Màn Bảo mật 2FA TOTP & Thiết bị tin cậy 30 ngày (/doctor/security — D0-A, AC-08):
 *   - Cho phép tài khoản bác sĩ cũ/demo ('bacsi') chủ động quét mã QR bật 2FA TOTP & ký Cam kết bảo mật bệnh án.
 *   - Cho phép thu hồi toàn bộ thiết bị máy tính phòng khám đã ghi nhớ 30 ngày.
 */
export default function SecurityPage() {
  const { message, modal } = App.useApp()
  const qc = useQueryClient()
  const [setupData, setSetupData] = useState<DoctorTwoFactorSetup | null>(null)
  const [form] = Form.useForm<{ currentPassword: string; totpCode: string; acceptedConfidentiality: boolean }>()

  const { data: me } = useQuery({ queryKey: ['me'], queryFn: authApi.me })
  const statusQuery = useQuery({
    queryKey: ['doctor', 'security-2fa'],
    queryFn: doctorApi.securityStatus,
  })

  const startSetup = useMutation({
    mutationFn: doctorApi.setupTwoFactor,
    onSuccess: (res) => {
      setSetupData(res)
      form.resetFields()
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const enableMfa = useMutation({
    mutationFn: doctorApi.enableTwoFactor,
    onSuccess: () => {
      message.success('Đã bật xác thực 2 lớp TOTP cho tài khoản bác sĩ!')
      setSetupData(null)
      qc.invalidateQueries({ queryKey: ['doctor', 'security-2fa'] })
      qc.invalidateQueries({ queryKey: ['me'] })
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const revokeDevices = useMutation({
    mutationFn: doctorApi.revokeTrustedDevices,
    onSuccess: () => {
      trustedDeviceStore.clearForUser(me)
      message.success('Đã thu hồi toàn bộ thiết bị ghi nhớ 30 ngày')
      qc.invalidateQueries({ queryKey: ['doctor', 'security-2fa'] })
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const info = statusQuery.data
  const isDoctor = me?.role === 'DOCTOR'

  return (
    <div className="doc-page">
      <div className="doc-head">
        <div>
          <h1>Bảo mật tài khoản & Xác thực 2 lớp (2FA TOTP)</h1>
          <p>Bảo vệ quyền truy cập hồ sơ bệnh án điện tử (EMR) và chữ ký đơn thuốc bằng Google Authenticator</p>
        </div>
      </div>

      {statusQuery.isLoading || !info ? (
        <Spin />
      ) : (
        <div className="doc-two-col">
          <section className="doc-card">
            <h2>Trạng thái bảo mật hiện tại</h2>
            <Descriptions column={1} size="small" bordered>
              <Descriptions.Item label="Bác sĩ">{info.fullName}</Descriptions.Item>
              <Descriptions.Item label="Mã bác sĩ đăng nhập">
                {info.doctorCode ? <Typography.Text code copyable>{info.doctorCode}</Typography.Text> : '—'}
              </Descriptions.Item>
              <Descriptions.Item label="Email / Tên đăng nhập">
                {info.email} {info.username ? `(${info.username})` : ''}
              </Descriptions.Item>
              <Descriptions.Item label="Xác thực 2 lớp TOTP">
                {info.totpEnabled ? (
                  <Tag color="success">Đã bật (Google Authenticator)</Tag>
                ) : (
                  <Tag color="warning">Chưa bật</Tag>
                )}
              </Descriptions.Item>
              <Descriptions.Item label="Cam kết bảo mật bệnh án">
                {info.confidentialityAcceptedAt
                  ? `Đã ký ngày ${dayjs(info.confidentialityAcceptedAt).format('DD/MM/YYYY HH:mm')}`
                  : 'Chưa ghi nhận'}
              </Descriptions.Item>
              <Descriptions.Item label="Thiết bị cố định ghi nhớ 30 ngày">
                <Space wrap>
                  <span>{info.trustedDeviceCount} thiết bị đang hiệu lực</span>
                  {info.trustedDeviceCount > 0 && (
                    <Button
                      size="small"
                      danger
                      icon={<DeleteOutlined />}
                      loading={revokeDevices.isPending}
                      onClick={() =>
                        modal.confirm({
                          title: 'Thu hồi mọi thiết bị đã ghi nhớ?',
                          content: 'Lần đăng nhập tới trên các máy tính phòng khám sẽ cần nhập lại mã 6 số TOTP.',
                          okText: 'Thu hồi',
                          cancelText: 'Hủy',
                          onOk: () => revokeDevices.mutateAsync(),
                        })
                      }
                    >
                      Thu hồi tất cả
                    </Button>
                  )}
                </Space>
              </Descriptions.Item>
            </Descriptions>

            {info.totpEnabled && (
              <Alert
                type="success"
                showIcon
                style={{ marginTop: 16 }}
                message="Tài khoản của bạn đã được bảo vệ bằng TOTP chuẩn RFC 6238"
                description="Nếu đổi điện thoại hoặc mất thiết bị 2FA, hãy liên hệ Quản trị viên để xác minh và cấp mã kích hoạt thiết lập lại."
              />
            )}
          </section>

          {!info.totpEnabled && isDoctor && (
            <section className="doc-card">
              <h2>Thiết lập 2FA TOTP (Google Authenticator)</h2>
              {!setupData ? (
                <div style={{ display: 'grid', gap: 14 }}>
                  <Alert
                    type="info"
                    showIcon
                    message="TOTP không tốn chi phí SMS và hoạt động ngay cả khi phòng khám mất sóng điện thoại."
                  />
                  <div>
                    <Button
                      type="primary"
                      icon={<SafetyCertificateOutlined />}
                      loading={startSetup.isPending}
                      onClick={() => startSetup.mutate()}
                    >
                      Khởi tạo mã QR thiết lập 2FA
                    </Button>
                  </div>
                </div>
              ) : (
                <Form
                  form={form}
                  layout="vertical"
                  requiredMark={false}
                  onFinish={(v) =>
                    enableMfa.mutate({
                      currentPassword: v.currentPassword,
                      totpCode: v.totpCode.trim(),
                      acceptedConfidentiality: !!v.acceptedConfidentiality,
                    })
                  }
                >
                  <div style={{ display: 'grid', justifyItems: 'center', gap: 8, marginBottom: 14, textAlign: 'center' }}>
                    <QrCodeBox value={setupData.otpauthUri} size={168} />
                    <div className="doc-muted" style={{ fontSize: 13 }}>
                      Khóa thiết lập thủ công:{' '}
                      <Typography.Text code copyable={{ icon: <CopyOutlined /> }}>
                        {setupData.totpSecret}
                      </Typography.Text>
                    </div>
                  </div>

                  <Form.Item
                    name="currentPassword"
                    label="Mật khẩu hiện tại"
                    rules={[{ required: true, message: 'Nhập mật khẩu hiện tại để xác nhận' }]}
                  >
                    <Input.Password prefix={<LockOutlined />} autoComplete="new-password" />
                  </Form.Item>

                  <Form.Item
                    name="totpCode"
                    label="Mã xác thực 6 chữ số từ ứng dụng"
                    rules={[
                      { required: true, message: 'Nhập mã 6 chữ số' },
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

                  <Form.Item
                    name="acceptedConfidentiality"
                    valuePropName="checked"
                    rules={[
                      {
                        validator: (_, v) =>
                          v ? Promise.resolve() : Promise.reject(new Error('Vui lòng đồng ý Cam kết bảo mật bệnh án')),
                      },
                    ]}
                  >
                    <Checkbox>Tôi cam kết bảo mật hồ sơ bệnh án điện tử và không chia sẻ thiết bị 2FA</Checkbox>
                  </Form.Item>

                  <Space>
                    <Button onClick={() => setSetupData(null)}>Hủy</Button>
                    <Button type="primary" htmlType="submit" loading={enableMfa.isPending}>
                      Xác nhận bật 2FA
                    </Button>
                  </Space>
                </Form>
              )}
            </section>
          )}
        </div>
      )}
    </div>
  )
}
