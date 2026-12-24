import { CheckCircleOutlined, CloseCircleOutlined, ReloadOutlined } from '@ant-design/icons'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { App, Button, Empty, Input, Modal, Segmented, Space, Table, Tag } from 'antd'
import dayjs from 'dayjs'
import { useState } from 'react'
import { Link } from 'react-router'
import { authApi } from '@/features/auth'
import { errorMessage } from '@/shared/api/http'
import { doctorApi, type SubstituteApprovalItem } from '../api'

export default function SubstitutionsPage() {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [status, setStatus] = useState<string>('PENDING')
  const [decisionModal, setDecisionModal] = useState<{ item: SubstituteApprovalItem; approve: boolean } | null>(null)
  const [note, setNote] = useState('')

  const { data: me } = useQuery({ queryKey: ['me'], queryFn: authApi.me })
  const { data, isLoading, isFetching, refetch } = useQuery({
    queryKey: ['doctor', 'substitutions', status],
    queryFn: () => doctorApi.substitutions(status === 'ALL' ? undefined : status),
  })

  const decideMut = useMutation({
    mutationFn: ({ rxId, itemId, approve, noteText }: { rxId: number; itemId: number; approve: boolean; noteText: string }) =>
      doctorApi.decideSubstitution(rxId, itemId, approve, noteText),
    onSuccess: (_, vars) => {
      message.success(vars.approve ? 'Đã duyệt thuốc thay thế cho đơn thuốc' : 'Đã từ chối đề xuất thay thế')
      setDecisionModal(null)
      setNote('')
      qc.invalidateQueries({ queryKey: ['doctor', 'substitutions'] })
      qc.invalidateQueries({ queryKey: ['doctor', 'visit'] })
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  return (
    <div className="doc-page">
      <div className="doc-head">
        <div>
          <h1>Duyệt thuốc thay thế từ Quầy dược (D2 / DS1)</h1>
          <p>Dược sĩ không tự sửa đơn thuốc; mọi đề xuất đổi thuốc khi thiếu tồn kho phải được bác sĩ kê đơn phê duyệt.</p>
        </div>
        <Space wrap>
          <Segmented
            value={status}
            onChange={(v) => setStatus(String(v))}
            options={[
              { value: 'PENDING', label: 'Chờ duyệt' },
              { value: 'APPROVED', label: 'Đã duyệt' },
              { value: 'REJECTED', label: 'Đã từ chối' },
              { value: 'ALL', label: 'Tất cả' },
            ]}
          />
          <Button icon={<ReloadOutlined />} loading={isFetching} onClick={() => refetch()}>
            Làm mới
          </Button>
        </Space>
      </div>

      <div className="doc-card">
        {!isLoading && (!data || data.length === 0) ? (
          <Empty description="Không có đề xuất thay thế thuốc nào trong bộ lọc này" />
        ) : (
          <Table<SubstituteApprovalItem>
            rowKey="itemId"
            loading={isLoading}
            pagination={{ pageSize: 15, hideOnSinglePage: true }}
            dataSource={data ?? []}
            columns={[
              {
                title: 'Mã đơn / Bệnh nhân',
                render: (_, r) => (
                  <Space direction="vertical" size={2}>
                    <div>
                      <Link to={`/doctor/visits/${r.appointmentId}`}>
                        <b>{r.nationalRxCode ?? `Đơn #${r.prescriptionId}`}</b>
                      </Link>
                      {' · '}
                      {r.patientName} ({r.patientCode})
                    </div>
                    {r.allergyNote && <Tag color="error">Dị ứng: {r.allergyNote}</Tag>}
                    <div className="doc-muted">BS kê đơn: {r.doctorName}</div>
                  </Space>
                ),
              },
              {
                title: 'Thuốc gốc bác sĩ kê',
                render: (_, r) => (
                  <div>
                    <b>{r.drugName}</b> <span className="doc-muted">({r.activeIngredient})</span>
                    <div className="doc-muted">
                      SL: {r.quantity} {r.unit} · {r.dosage} · {r.days} ngày
                    </div>
                  </div>
                ),
              },
              {
                title: 'Thuốc đề xuất thay thế',
                render: (_, r) => (
                  <div>
                    <b>{r.substituteDrugName}</b>{' '}
                    <span className="doc-muted">({r.substituteActiveIngredient})</span>
                  </div>
                ),
              },
              {
                title: 'Trạng thái',
                width: 170,
                render: (_, r) => (
                  <div>
                    <Tag
                      color={
                        r.substituteStatus === 'APPROVED'
                          ? 'success'
                          : r.substituteStatus === 'REJECTED'
                            ? 'error'
                            : 'warning'
                      }
                    >
                      {r.substituteStatus === 'APPROVED'
                        ? 'Đã duyệt'
                        : r.substituteStatus === 'REJECTED'
                          ? 'Đã từ chối'
                          : 'Chờ duyệt'}
                    </Tag>
                    {r.substituteDecidedAt && (
                      <div className="doc-muted" style={{ fontSize: 12 }}>
                        {dayjs(r.substituteDecidedAt).format('DD/MM HH:mm')}
                      </div>
                    )}
                    {r.substituteNote && <div className="doc-muted">Ghi chú: {r.substituteNote}</div>}
                  </div>
                ),
              },
              {
                title: 'Thao tác',
                width: 190,
                render: (_, r) => {
                  const canDecide =
                    r.substituteStatus === 'PENDING' &&
                    r.prescriptionStatus === 'SIGNED' &&
                    me?.role === 'DOCTOR' &&
                    me.id === r.doctorUserId
                  if (!canDecide) return <span className="doc-muted">—</span>
                  return (
                    <Space size="small">
                      <Button
                        size="small"
                        type="primary"
                        icon={<CheckCircleOutlined />}
                        onClick={() => {
                          setDecisionModal({ item: r, approve: true })
                          setNote('')
                        }}
                      >
                        Duyệt
                      </Button>
                      <Button
                        size="small"
                        danger
                        icon={<CloseCircleOutlined />}
                        onClick={() => {
                          setDecisionModal({ item: r, approve: false })
                          setNote('')
                        }}
                      >
                        Từ chối
                      </Button>
                    </Space>
                  )
                },
              },
            ]}
          />
        )}
      </div>

      <Modal
        open={decisionModal != null}
        title={
          decisionModal?.approve
            ? `Duyệt đổi sang ${decisionModal.item.substituteDrugName}`
            : `Từ chối đề xuất ${decisionModal?.item.substituteDrugName}`
        }
        onCancel={() => setDecisionModal(null)}
        okText={decisionModal?.approve ? 'Xác nhận duyệt' : 'Xác nhận từ chối'}
        okButtonProps={{ danger: !decisionModal?.approve }}
        confirmLoading={decideMut.isPending}
        onOk={() => {
          if (!decisionModal) return
          if (!decisionModal.approve && !note.trim()) {
            message.warning('Vui lòng nhập lý do từ chối')
            return
          }
          decideMut.mutate({
            rxId: decisionModal.item.prescriptionId,
            itemId: decisionModal.item.itemId,
            approve: decisionModal.approve,
            noteText: note.trim(),
          })
        }}
      >
        {decisionModal?.item.allergyNote && (
          <div style={{ marginBottom: 10 }}>
            <Tag color="error">Ghi chú dị ứng BN: {decisionModal.item.allergyNote}</Tag>
          </div>
        )}
        <Input.TextArea
          rows={3}
          maxLength={500}
          value={note}
          onChange={(e) => setNote(e.target.value)}
          placeholder={
            decisionModal?.approve
              ? 'Ghi chú chuyên môn cho dược sĩ (tùy chọn, hoặc bắt buộc nếu thuốc thay thế có cảnh báo an toàn)...'
              : 'Nhập lý do từ chối để quầy dược chọn thuốc khác (bắt buộc)...'
          }
        />
      </Modal>
    </div>
  )
}
