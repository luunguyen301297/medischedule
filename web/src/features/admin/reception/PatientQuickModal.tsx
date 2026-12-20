import { KeyOutlined, UserAddOutlined } from '@ant-design/icons'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Alert, App, Button, Form, Modal, Popconfirm, Spin, Tag, Tooltip } from 'antd'
import { useEffect, useState } from 'react'
import { errorMessage } from '@/shared/api/http'
import { receptionDeskApi, type PatientAccountCreated } from './api'
import PatientAccountCredentialsModal from './PatientAccountCredentialsModal'
import PatientFormFields, { buildPatientRequest, toPatientFields, type PatientFieldsModel } from './PatientFormFields'

interface Props {
  patientId: number | null
  onClose: () => void
}

/** Hộp thoại xem và sửa nhanh thông tin hành chính, BHYT, dị ứng của bệnh nhân ngay tại quầy Lễ tân (AC-11, AC-12). */
export default function PatientQuickModal({ patientId, onClose }: Props) {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [form] = Form.useForm<PatientFieldsModel>()
  const [createdAccount, setCreatedAccount] = useState<PatientAccountCreated | null>(null)
  const [credMode, setCredMode] = useState<'created' | 'reset'>('created')

  const detail = useQuery({
    queryKey: ['reception', 'patient-detail', patientId],
    queryFn: () => receptionDeskApi.getPatient(patientId!),
    enabled: !!patientId,
  })

  useEffect(() => {
    form.resetFields()
  }, [patientId, form])

  useEffect(() => {
    if (detail.data) {
      form.setFieldsValue(toPatientFields(detail.data))
    }
  }, [detail.data, form])

  const save = useMutation({
    mutationFn: (v: PatientFieldsModel) => receptionDeskApi.updatePatient(patientId!, buildPatientRequest(v, detail.data?.phone)),
    onSuccess: (p) => {
      message.success(`Đã cập nhật hồ sơ ${p.patientCode} — ${p.fullName}`)
      qc.invalidateQueries({ queryKey: ['reception'] })
      handleClose()
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const createAccount = useMutation({
    mutationFn: (id: number) => receptionDeskApi.createPatientAccount(id),
    onSuccess: (res) => {
      setCredMode('created')
      setCreatedAccount(res)
      qc.invalidateQueries({ queryKey: ['reception'] })
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const resetPassword = useMutation({
    mutationFn: (id: number) => receptionDeskApi.resetPatientPassword(id),
    onSuccess: (res) => {
      setCredMode('reset')
      setCreatedAccount(res)
      qc.invalidateQueries({ queryKey: ['reception'] })
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const handleClose = () => {
    form.resetFields()
    onClose()
  }

  return (
    <>
      <Modal
        title={detail.data ? `Hồ sơ bệnh nhân · ${detail.data.patientCode}` : 'Hồ sơ bệnh nhân'}
        open={!!patientId}
        width={680}
        centered
        okText="Lưu hồ sơ"
        cancelText="Đóng"
        confirmLoading={save.isPending}
        okButtonProps={{ disabled: detail.isFetching || detail.isError || !detail.data }}
        onCancel={handleClose}
        onOk={() => form.submit()}
        destroyOnClose
      >
        {detail.isFetching ? (
          <div className="booking-loading"><Spin /></div>
        ) : detail.isError ? (
          <Alert
            type="error"
            showIcon
            message={errorMessage(detail.error)}
            action={<Button size="small" onClick={() => detail.refetch()}>Thử lại</Button>}
          />
        ) : (
          <>
            {detail.data && (
              <div
                style={{
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'space-between',
                  gap: 12,
                  flexWrap: 'wrap',
                  marginBottom: 14,
                  padding: '8px 12px',
                  border: '1px solid var(--ms-border)',
                  borderRadius: 6,
                  background: 'var(--ms-bg-subtle, var(--ms-bg))',
                }}
              >
                <div>
                  <span style={{ marginRight: 8, fontWeight: 500 }}>Tài khoản đăng nhập:</span>
                  {detail.data.ownerUserId ? (
                    <Tag color="success">Đã có TK · {detail.data.phone}</Tag>
                  ) : detail.data.phoneUsedByOtherAccount ? (
                    <Tooltip title="Số điện thoại này đang gắn với một tài khoản khác (ví dụ người thân). Đổi sang SĐT riêng và lưu hồ sơ trước nếu cần tạo tài khoản độc lập.">
                      <Tag color="warning">SĐT đã gắn TK khác</Tag>
                    </Tooltip>
                  ) : (
                    <Tag>Chưa có tài khoản</Tag>
                  )}
                </div>
                {detail.data.ownerUserId ? (
                  <Popconfirm
                    title="Cấp lại mật khẩu tạm?"
                    description={`Sinh mật khẩu mới 6 ký tự cho tài khoản SĐT ${detail.data.phone}. Mật khẩu cũ sẽ hết hiệu lực.`}
                    okText="Cấp lại MK"
                    cancelText="Đóng"
                    onConfirm={() => resetPassword.mutate(detail.data!.id)}
                  >
                    <Button
                      size="small"
                      icon={<KeyOutlined />}
                      loading={resetPassword.isPending}
                    >
                      Cấp lại MK
                    </Button>
                  </Popconfirm>
                ) : detail.data.phoneUsedByOtherAccount ? (
                  <Tooltip title="Đổi sang SĐT riêng và lưu hồ sơ trước khi tạo tài khoản độc lập.">
                    <span>
                      <Button size="small" icon={<UserAddOutlined />} disabled>
                        Tạo tài khoản
                      </Button>
                    </span>
                  </Tooltip>
                ) : (
                  <Popconfirm
                    title="Tạo tài khoản bằng SĐT?"
                    description={`Tài khoản sẽ đăng nhập bằng SĐT ${detail.data.phone} với mật khẩu 6 ký tự ngẫu nhiên.`}
                    okText="Tạo tài khoản"
                    cancelText="Đóng"
                    onConfirm={() => createAccount.mutate(detail.data!.id)}
                  >
                    <Button
                      size="small"
                      type="primary"
                      ghost
                      icon={<UserAddOutlined />}
                      loading={createAccount.isPending}
                      disabled={!detail.data.phone}
                    >
                      Tạo tài khoản
                    </Button>
                  </Popconfirm>
                )}
              </div>
            )}
            <Form form={form} layout="vertical" requiredMark={false} onFinish={(v) => save.mutate(v)}>
              <PatientFormFields form={form} prefix="quick-pt" />
            </Form>
          </>
        )}
      </Modal>
      <PatientAccountCredentialsModal
        account={createdAccount}
        mode={credMode}
        onClose={() => setCreatedAccount(null)}
      />
    </>
  )
}
