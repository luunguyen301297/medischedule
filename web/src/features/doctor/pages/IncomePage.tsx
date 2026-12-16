import { DownloadOutlined, ExclamationCircleOutlined, PrinterOutlined, ReloadOutlined } from '@ant-design/icons'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Alert, App, Button, DatePicker, Empty, Form, Input, Modal, Space, Spin, Table, Tag } from 'antd'
import dayjs, { type Dayjs } from 'dayjs'
import { useState } from 'react'
import { errorMessage } from '@/shared/api/http'
import { doctorApi, type IncomeVisitItem } from '../api'

const vnd = (n: number) => `${Number(n || 0).toLocaleString('vi-VN')} đ`

/** Trang Xem thu nhập, hoa hồng & thưởng của chính bác sĩ (/doctor/income — D7). */
export default function IncomePage() {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [month, setMonth] = useState<Dayjs>(() => dayjs().startOf('month'))
  const [disputeOpen, setDisputeOpen] = useState(false)
  const [form] = Form.useForm<{ note: string }>()

  const monthStr = month.format('YYYY-MM')
  const incomeQuery = useQuery({
    queryKey: ['doctor', 'income', monthStr],
    queryFn: () => doctorApi.myIncome(monthStr),
  })

  const disputeMut = useMutation({
    mutationFn: (v: { note: string }) => doctorApi.submitIncomeDispute(monthStr, v.note.trim()),
    onSuccess: () => {
      message.success('Đã gửi yêu cầu đối soát tới bộ phận Kế toán / Quản trị')
      setDisputeOpen(false)
      form.resetFields()
      qc.invalidateQueries({ queryKey: ['doctor', 'income', monthStr] })
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const data = incomeQuery.data

  const exportCsv = () => {
    if (!data) return
    const header = ['Ma lich', 'Ngay kham', 'Benh nhan', 'Chuyen khoa', 'Chi dinh', 'Phi kham', 'Thuong luot', 'Hoa hong %', 'Thuong chi dinh', 'Tong nhan']
    const rows = data.items.map((i) => [
      i.bookingCode,
      i.visitDate,
      `"${i.patientName.replace(/"/g, '""')}"`,
      `"${(i.specialtyName ?? '').replace(/"/g, '""')}"`,
      i.designated ? 'Co' : 'Khong',
      i.consultFee,
      i.perVisitEarned,
      i.consultEarned,
      i.designationEarned,
      i.totalEarned,
    ])
    const csv = '\uFEFF' + [header.join(','), ...rows.map((r) => r.join(','))].join('\n')
    const blob = new Blob([csv], { type: 'text/csv;charset=utf-8;' })
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = `bang-ke-thu-nhap-${data.month}.csv`
    a.click()
    setTimeout(() => URL.revokeObjectURL(url), 10_000)
  }

  return (
    <div className="doc-page doc-printable">
      <div className="doc-head">
        <div>
          <h1>Thu nhập, hoa hồng & thưởng</h1>
          <p>Bảng kê thu nhập cá nhân theo từng lượt khám hoàn tất và chính sách hoa hồng áp dụng</p>
        </div>
        <Space wrap>
          <DatePicker
            picker="month"
            value={month}
            allowClear={false}
            format="MM/YYYY"
            onChange={(d) => d && setMonth(d.startOf('month'))}
          />
          <Button icon={<ReloadOutlined />} onClick={() => incomeQuery.refetch()}>
            Tải lại
          </Button>
          <Button icon={<DownloadOutlined />} disabled={!data} onClick={exportCsv}>
            Xuất CSV
          </Button>
          <Button icon={<PrinterOutlined />} disabled={!data} onClick={() => window.print()}>
            In bảng kê
          </Button>
          {data && data.disputeStatus !== 'OPEN' && (
            <Button
              type="primary"
              ghost
              icon={<ExclamationCircleOutlined />}
              onClick={() => setDisputeOpen(true)}
            >
              Gửi yêu cầu đối soát
            </Button>
          )}
        </Space>
      </div>

      {incomeQuery.isLoading || !data ? (
        <Spin />
      ) : (
        <>
          {data.status === 'LOCKED' && (
            <Alert type="info" showIcon message={`Kỳ ${data.month} đã chốt sổ (LOCKED) — Chỉ đọc`} />
          )}
          {data.disputeStatus === 'OPEN' && (
            <Alert
              type="warning"
              showIcon
              message="Đang có yêu cầu đối soát chờ xử lý (OPEN)"
              description={data.disputeNote}
            />
          )}

          <div className="doc-stats">
            <div className="doc-stat">
              <span className="doc-stat-label">Lượt khám hoàn tất</span>
              <span className="doc-stat-val">{data.visitCount}</span>
            </div>
            <div className="doc-stat">
              <span className="doc-stat-label">Lượt chỉ định đích danh</span>
              <span className="doc-stat-val">{data.designatedCount}</span>
            </div>
            <div className="doc-stat doc-stat-highlight">
              <span className="doc-stat-label">Tổng thu nhập ({data.status === 'LOCKED' ? 'Đã chốt' : 'Dự kiến'})</span>
              <span className="doc-stat-val">{vnd(data.totalAmount)}</span>
            </div>
            <div className="doc-stat">
              <span className="doc-stat-label">Chính sách áp dụng</span>
              <span style={{ fontSize: 13.5, fontWeight: 600 }}>
                {vnd(data.policy.perVisitAmount)}/lượt + {data.policy.consultPercent}% phí khám + {vnd(data.policy.designationBonus)} chỉ định
              </span>
            </div>
          </div>

          <section className="doc-card">
            <h2>Chi tiết theo lượt khám</h2>
            {!data.items.length ? (
              <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Chưa có lượt khám hoàn tất nào trong tháng này" />
            ) : (
              <Table<IncomeVisitItem>
                rowKey="appointmentId"
                size="small"
                dataSource={data.items}
                pagination={{ pageSize: 15, hideOnSinglePage: true }}
                scroll={{ x: 'max-content' }}
                columns={[
                  { title: 'Ngày khám', dataIndex: 'visitDate', width: 110 },
                  { title: 'Mã lịch', dataIndex: 'bookingCode', width: 105 },
                  { title: 'Bệnh nhân', dataIndex: 'patientName' },
                  { title: 'Chuyên khoa', dataIndex: 'specialtyName', render: (v: string | null) => v ?? '—' },
                  {
                    title: 'Chỉ định',
                    dataIndex: 'designated',
                    width: 100,
                    render: (d: boolean) => (d ? <Tag color="cyan">Đích danh</Tag> : '—'),
                  },
                  { title: 'Thưởng lượt', dataIndex: 'perVisitEarned', align: 'right', render: vnd },
                  { title: 'Hoa hồng %', dataIndex: 'consultEarned', align: 'right', render: vnd },
                  { title: 'Thưởng CĐ', dataIndex: 'designationEarned', align: 'right', render: vnd },
                  {
                    title: 'Tổng nhận',
                    dataIndex: 'totalEarned',
                    align: 'right',
                    render: (v: number) => <b>{vnd(v)}</b>,
                  },
                ]}
              />
            )}
          </section>
        </>
      )}

      <Modal
        title={`Gửi yêu cầu đối soát thu nhập · Tháng ${monthStr}`}
        open={disputeOpen}
        okText="Gửi đối soát"
        cancelText="Hủy"
        confirmLoading={disputeMut.isPending}
        onOk={() => form.submit()}
        onCancel={() => setDisputeOpen(false)}
        destroyOnClose
      >
        <Form form={form} layout="vertical" requiredMark={false} onFinish={(v) => disputeMut.mutate(v)}>
          <Form.Item
            name="note"
            label="Nội dung sai lệch cần đối soát"
            rules={[{ required: true, whitespace: true, message: 'Nhập nội dung cần đối soát' }]}
          >
            <Input.TextArea rows={3} maxLength={1000} placeholder="VD: Thiếu 1 lượt khám chỉ định đích danh ngày 12..." />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  )
}
