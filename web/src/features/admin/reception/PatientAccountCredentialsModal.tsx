import { CopyOutlined } from '@ant-design/icons'
import { Alert, App, Button, Descriptions, Modal, Typography } from 'antd'
import type { PatientAccountCreated } from './api'

interface Props {
  account: PatientAccountCreated | null
  mode?: 'created' | 'reset'
  onClose: () => void
}

/** Hộp thoại hiển thị SĐT đăng nhập và mật khẩu tạm 6 ký tự vừa cấp hoặc vừa đặt lại cho bệnh nhân (chỉ hiển thị một lần). */
export default function PatientAccountCredentialsModal({ account, mode = 'created', onClose }: Props) {
  const { message } = App.useApp()

  const handleCopy = async () => {
    if (!account) return
    const text = [
      mode === 'reset' ? 'Mật khẩu tạm mới MediSchedule' : 'Thông tin đăng nhập MediSchedule',
      `Bệnh nhân: ${account.fullName} (${account.patientCode})`,
      `SĐT đăng nhập: ${account.phone}`,
      `Mật khẩu tạm: ${account.temporaryPassword}`,
    ].join('\n')
    try {
      await navigator.clipboard.writeText(text)
      message.success('Đã sao chép thông tin đăng nhập')
    } catch {
      message.warning('Không thể sao chép tự động, vui lòng bôi đen để copy')
    }
  }

  return (
    <Modal
      title={mode === 'reset' ? 'Đã cấp lại mật khẩu tạm' : 'Đã tạo tài khoản bệnh nhân'}
      open={!!account}
      width={460}
      centered
      onCancel={onClose}
      footer={[
        <Button key="copy" icon={<CopyOutlined />} onClick={handleCopy}>
          Sao chép thông tin
        </Button>,
        <Button key="ok" type="primary" onClick={onClose}>
          Đóng
        </Button>,
      ]}
      destroyOnClose
    >
      {account && (
        <>
          <Alert
            type="warning"
            showIcon
            style={{ marginBottom: 14 }}
            message="Mật khẩu tạm chỉ hiển thị một lần"
            description={
              mode === 'reset'
                ? 'Mật khẩu cũ đã hết hiệu lực. Vui lòng đọc hoặc sao chép mật khẩu mới gửi cho bệnh nhân ngay.'
                : 'Vui lòng đọc hoặc sao chép gửi cho bệnh nhân ngay. Bệnh nhân đăng nhập bằng số điện thoại bên dưới.'
            }
          />
          <Descriptions bordered size="small" column={1}>
            <Descriptions.Item label="Bệnh nhân">
              <b>{account.fullName}</b> ({account.patientCode})
            </Descriptions.Item>
            <Descriptions.Item label="SĐT đăng nhập">
              <Typography.Text copyable strong>{account.phone}</Typography.Text>
            </Descriptions.Item>
            <Descriptions.Item label="Mật khẩu (6 ký tự)">
              <Typography.Text copyable code strong style={{ fontSize: 16 }}>
                {account.temporaryPassword}
              </Typography.Text>
            </Descriptions.Item>
          </Descriptions>
        </>
      )}
    </Modal>
  )
}
