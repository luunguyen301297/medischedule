import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Alert, App, Button, Form, Modal, Spin } from 'antd'
import { useEffect } from 'react'
import { errorMessage } from '@/shared/api/http'
import { receptionDeskApi } from './api'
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

  const handleClose = () => {
    form.resetFields()
    onClose()
  }

  return (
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
        <Form form={form} layout="vertical" requiredMark={false} onFinish={(v) => save.mutate(v)}>
          <PatientFormFields form={form} prefix="quick-pt" />
        </Form>
      )}
    </Modal>
  )
}
