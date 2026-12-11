import { CalendarOutlined, ReloadOutlined } from '@ant-design/icons'
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { App, Button, Empty, Form, Input, Modal, Select, Table, Tag } from 'antd'
import type { ColumnsType } from 'antd/es/table'
import dayjs from 'dayjs'
import { useState } from 'react'
import { errorMessage } from '@/shared/api/http'
import {
  DOCTOR_REQUEST_STATUS_LABEL,
  receptionDeskApi,
  type DoctorRequestStatus,
  type StaffDoctorRequestRow,
} from './api'
import ScheduleRequestDialog from './ScheduleRequestDialog'

const STATUS_TAG: Record<DoctorRequestStatus, string> = {
  PENDING: 'warning',
  SCHEDULED: 'success',
  REJECTED: 'error',
  CANCELLED: 'default',
}

/** Tab 3: Xử lý yêu cầu đặt bác sĩ gửi từ trang chủ — xếp lịch hẹn chính thức hoặc từ chối kèm lý do (AC-21..24). */
export default function DoctorRequestsTab() {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [status, setStatus] = useState<DoctorRequestStatus | undefined>('PENDING')
  const [q, setQ] = useState('')
  const [page, setPage] = useState(0)
  const [scheduling, setScheduling] = useState<StaffDoctorRequestRow | null>(null)
  const [rejecting, setRejecting] = useState<StaffDoctorRequestRow | null>(null)
  const [rejectForm] = Form.useForm<{ reason: string }>()

  const list = useQuery({
    queryKey: ['reception', 'doctor-requests', status, q, page],
    queryFn: () => receptionDeskApi.doctorRequests({ status, q, page, size: 20 }),
    placeholderData: keepPreviousData,
  })

  const rejectMut = useMutation({
    mutationFn: ({ id, reason }: { id: number; reason: string }) => receptionDeskApi.rejectDoctorRequest(id, reason),
    onSuccess: (r) => {
      message.success(`Đã từ chối yêu cầu của ${r.fullName}`)
      setRejecting(null)
      qc.invalidateQueries({ queryKey: ['reception'] })
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const columns: ColumnsType<StaffDoctorRequestRow> = [
    {
      title: 'Ngày & Buổi mong muốn',
      key: 'requested',
      width: 175,
      render: (_, r) => (
        <div className="booking-nowrap">
          <b>{dayjs(r.requestedDate).format('DD/MM/YYYY')}</b>
          <div className="appt-sub">{r.workShiftName} ({r.workShiftStart}–{r.workShiftEnd})</div>
        </div>
      ),
    },
    {
      title: 'Người khám',
      key: 'patient',
      width: 190,
      render: (_, r) => (
        <div>
          <b>{r.fullName}</b>
          <div className="appt-sub">{r.phone}</div>
        </div>
      ),
    },
    {
      title: 'Bác sĩ yêu cầu',
      key: 'doctor',
      width: 210,
      render: (_, r) => (
        <div>
          <b>{r.doctorName}</b>
          {r.specialtyName && <div className="appt-sub">{r.specialtyName}</div>}
        </div>
      ),
    },
    {
      title: 'Triệu chứng',
      dataIndex: 'symptoms',
      render: (v: string | null) =>
        v ? <div className="rcp-symptoms">{v}</div> : <span className="appt-sub">Không ghi</span>,
    },
    {
      title: 'Trạng thái',
      key: 'status',
      width: 175,
      render: (_, r) => (
        <div>
          <Tag color={STATUS_TAG[r.status]}>{DOCTOR_REQUEST_STATUS_LABEL[r.status]}</Tag>
          {r.bookingCode && <div className="appt-sub">Mã lịch: <b className="booking-code">{r.bookingCode}</b></div>}
          {r.rejectReason && <div className="appt-sub">{r.rejectReason}</div>}
        </div>
      ),
    },
    {
      title: 'Gửi lúc',
      dataIndex: 'createdAt',
      width: 140,
      render: (v: string) => <span className="booking-nowrap">{dayjs(v).format('HH:mm DD/MM/YYYY')}</span>,
    },
    {
      title: 'Thao tác',
      key: 'actions',
      width: 228,
      render: (_, r) =>
        r.status === 'PENDING' && (
          <div className="rcp-actions">
            <Button
              type="primary"
              size="small"
              icon={<CalendarOutlined />}
              onClick={() => setScheduling(r)}
              aria-label={`Xếp lịch yêu cầu ${r.id}`}
            >
              Xếp lịch
            </Button>
            <Button
              size="small"
              danger
              onClick={() => {
                rejectForm.resetFields()
                setRejecting(r)
              }}
              aria-label={`Từ chối yêu cầu ${r.id}`}
            >
              Từ chối
            </Button>
          </div>
        ),
    },
  ]

  return (
    <div>
      <div className="admin-toolbar">
        <Select
          id="rcp-req-status"
          allowClear
          placeholder="Tất cả trạng thái"
          style={{ width: 175 }}
          value={status}
          onChange={(v) => { setStatus(v); setPage(0) }}
          options={(['PENDING', 'SCHEDULED', 'REJECTED'] as DoctorRequestStatus[]).map((k) => ({
            value: k,
            label: DOCTOR_REQUEST_STATUS_LABEL[k],
          }))}
        />
        <Input.Search
          id="rcp-req-search"
          allowClear
          placeholder="Tìm theo tên khách, SĐT, tên bác sĩ"
          style={{ width: 280, maxWidth: '100%' }}
          onSearch={(v) => { setQ(v.trim()); setPage(0) }}
        />
        <Button icon={<ReloadOutlined />} onClick={() => list.refetch()}>
          Tải lại
        </Button>
      </div>

      <Table
        rowKey="id"
        size="small"
        className="booking-table"
        columns={columns}
        dataSource={list.data?.content ?? []}
        loading={list.isFetching}
        scroll={{ x: 'max-content' }}
        pagination={{
          current: page + 1,
          pageSize: 20,
          total: list.data?.page.totalElements ?? 0,
          showSizeChanger: false,
          showTotal: (t) => `${t} yêu cầu`,
          onChange: (p) => setPage(p - 1),
        }}
        locale={{
          emptyText: <Empty description={list.isError ? errorMessage(list.error) : 'Không có yêu cầu đặt bác sĩ nào'} />,
        }}
      />

      <ScheduleRequestDialog request={scheduling} onClose={() => setScheduling(null)} />

      <Modal
        title={rejecting ? `Từ chối yêu cầu đặt bác sĩ · ${rejecting.fullName}` : ''}
        open={!!rejecting}
        okText="Từ chối yêu cầu"
        okButtonProps={{ danger: true, loading: rejectMut.isPending }}
        cancelText="Đóng"
        onCancel={() => setRejecting(null)}
        onOk={() => rejectForm.submit()}
        destroyOnClose
      >
        {rejecting && (
          <p>
            Bác sĩ yêu cầu: <b>{rejecting.doctorName}</b> · {rejecting.workShiftName} {dayjs(rejecting.requestedDate).format('DD/MM/YYYY')} · SĐT {rejecting.phone}
          </p>
        )}
        <Form
          form={rejectForm}
          layout="vertical"
          onFinish={(v) => rejecting && rejectMut.mutate({ id: rejecting.id, reason: v.reason.trim() })}
        >
          <Form.Item
            name="reason"
            label="Lý do từ chối"
            rules={[
              { required: true, whitespace: true, message: 'Nhập lý do từ chối' },
              { max: 255, message: 'Lý do từ chối tối đa 255 ký tự' },
            ]}
          >
            <Input.TextArea id="rcp-reject-reason" rows={3} maxLength={255} placeholder="Ví dụ: Bác sĩ nghỉ phép trong tuần này, khách hẹn đặt lại đợt sau..." />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  )
}
