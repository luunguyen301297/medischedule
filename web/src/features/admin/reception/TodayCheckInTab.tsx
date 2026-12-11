import { CheckCircleOutlined, PrinterOutlined, ReloadOutlined, UserAddOutlined } from '@ant-design/icons'
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { App, Button, Empty, Form, Input, Modal, Popconfirm, Select, Table, Tag } from 'antd'
import type { ColumnsType } from 'antd/es/table'
import dayjs from 'dayjs'
import { useState } from 'react'
import { errorMessage } from '@/shared/api/http'
import BookingRescheduleDialog from '../booking/BookingRescheduleDialog'
import {
  CHANNEL_LABEL,
  receptionApi,
  STATUS_LABEL,
  type AppointmentRow,
  type AppointmentStatus,
} from '../booking/api'
import { receptionDeskApi } from './api'
import CheckInDialog from './CheckInDialog'
import PatientQuickModal from './PatientQuickModal'
import QueueTicketModal, { ticketFromAppointment, type QueueTicketData } from './QueueTicketModal'
import WalkInDialog, { type WalkInPrefill } from './WalkInDialog'

const STATUS_TAG: Record<AppointmentStatus, string> = {
  BOOKED: 'processing',
  CHECKED_IN: 'warning',
  IN_PROGRESS: 'warning',
  DONE: 'success',
  CANCELLED: 'default',
  NO_SHOW: 'error',
}

const hhmm = (iso: string) => dayjs(iso).format('HH:mm')

const timeText = (a: AppointmentRow) =>
  a.startAt && a.endAt
    ? `${hhmm(a.startAt)}–${hhmm(a.endAt)}`
    : a.startAt
      ? hhmm(a.startAt)
      : `${a.workShiftName ?? ''} ${a.workShiftStart ?? ''}–${a.workShiftEnd ?? ''}`

/** Tab 1: Tiếp đón hôm nay — check-in lịch hẹn, nhận khách vãng lai, cập nhật hồ sơ, không đến & hủy xin về. */
export default function TodayCheckInTab() {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const today = dayjs().format('YYYY-MM-DD')

  const [workShiftId, setWorkShiftId] = useState<number>()
  const [doctorUserId, setDoctorUserId] = useState<number>()
  const [status, setStatus] = useState<AppointmentStatus>()
  const [q, setQ] = useState('')
  const [page, setPage] = useState(0)

  const [checkingIn, setCheckingIn] = useState<AppointmentRow | null>(null)
  const [rescheduling, setRescheduling] = useState<AppointmentRow | null>(null)
  const [walkInOpen, setWalkInOpen] = useState(false)
  const [walkInPrefill, setWalkInPrefill] = useState<WalkInPrefill | null>(null)
  const [editingPatientId, setEditingPatientId] = useState<number | null>(null)
  const [cancelling, setCancelling] = useState<AppointmentRow | null>(null)
  const [ticket, setTicket] = useState<QueueTicketData | null>(null)
  const [cancelForm] = Form.useForm<{ reason: string }>()

  const shifts = useQuery({ queryKey: ['reception', 'shifts'], queryFn: receptionApi.shifts, staleTime: 60_000 })
  const doctors = useQuery({ queryKey: ['reception', 'doctors'], queryFn: receptionApi.doctors, staleTime: 60_000 })

  const filter = { from: today, to: today, workShiftId, doctorUserId, status, q, page, size: 20 }
  const list = useQuery({
    queryKey: ['reception', 'today-appointments', filter],
    queryFn: () => receptionApi.list(filter),
    placeholderData: keepPreviousData,
    refetchInterval: 15_000,
    refetchIntervalInBackground: false,
  })

  const noShowMut = useMutation({
    mutationFn: (id: number) => receptionDeskApi.markNoShow(id),
    onSuccess: (a) => {
      message.success(`Đã đánh dấu Không đến cho mã lịch ${a.bookingCode}`)
      qc.invalidateQueries({ queryKey: ['reception'] })
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const cancelMut = useMutation({
    mutationFn: ({ id, reason }: { id: number; reason: string }) => receptionApi.cancel(id, reason),
    onSuccess: (a) => {
      message.success(`Đã hủy lượt khám ${a.bookingCode}`)
      setCancelling(null)
      qc.invalidateQueries({ queryKey: ['reception'] })
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const now = dayjs()
  const canMarkNoShow = (a: AppointmentRow) => {
    if (a.status !== 'BOOKED') return false
    if (a.startAt) return !now.isBefore(dayjs(a.startAt))
    if (a.workShiftStart) return now.format('HH:mm') >= a.workShiftStart
    return true
  }

  const columns: ColumnsType<AppointmentRow> = [
    {
      title: 'STT',
      key: 'stt',
      width: 72,
      align: 'center',
      render: (_, a) => (a.queueNumber ? <span className="rcp-stt">#{a.queueNumber}</span> : <span className="appt-sub">—</span>),
    },
    {
      title: 'Giờ / Buổi',
      key: 'time',
      width: 135,
      render: (_, a) => (
        <div className="booking-nowrap">
          <b>{timeText(a)}</b>
          {a.checkedInAt && <div className="appt-sub">Check-in {hhmm(a.checkedInAt)}</div>}
        </div>
      ),
    },
    {
      title: 'Mã lịch',
      dataIndex: 'bookingCode',
      width: 105,
      render: (v: string) => <span className="booking-code">{v}</span>,
    },
    {
      title: 'Bệnh nhân',
      key: 'patient',
      render: (_, a) => (
        <div>
          <div className="rcp-patient-head">
            <b>{a.patientName}</b>
            {a.allergyNote && (
              <Tag color="error" className="rcp-allergy-tag">
                Dị ứng: {a.allergyNote}
              </Tag>
            )}
          </div>
          <div className="appt-sub">{a.phone} · {a.patientCode ?? 'Chưa có hồ sơ'}</div>
          {a.symptoms && <div className="appt-sub rcp-symptoms">Triệu chứng: {a.symptoms}</div>}
        </div>
      ),
    },
    {
      title: 'Bác sĩ & Phòng',
      key: 'doctor',
      render: (_, a) => (
        <div>
          {a.doctorName ?? <span className="appt-sub">Chờ xếp bác sĩ</span>}
          <div className="appt-sub">
            {[a.specialtyName, a.roomName && `Phòng ${a.roomName}`, a.designated ? 'Chỉ định' : null]
              .filter(Boolean)
              .join(' · ')}
          </div>
        </div>
      ),
    },
    {
      title: 'Kênh',
      key: 'channel',
      width: 120,
      render: (_, a) => CHANNEL_LABEL[a.channel],
    },
    {
      title: 'Trạng thái',
      key: 'status',
      width: 145,
      render: (_, a) => (
        <div>
          <Tag color={STATUS_TAG[a.status]}>{STATUS_LABEL[a.status]}</Tag>
          {a.cancelReason && <div className="appt-sub">{a.cancelReason}</div>}
        </div>
      ),
    },
    {
      title: 'Thao tác',
      key: 'actions',
      width: 228,
      render: (_, a) => (
        <div className="rcp-actions">
          {a.status === 'BOOKED' && (
            <>
              <Button
                type="primary"
                size="small"
                icon={<CheckCircleOutlined />}
                onClick={() => setCheckingIn(a)}
                aria-label={`Check-in ${a.bookingCode}`}
              >
                Check-in
              </Button>
              <Button
                size="small"
                onClick={() => setRescheduling(a)}
                aria-label={`Đổi lịch ${a.bookingCode}`}
              >
                Đổi lịch
              </Button>
            </>
          )}
          {a.queueNumber != null && (a.status === 'CHECKED_IN' || a.status === 'IN_PROGRESS' || a.status === 'DONE') && (
            <Button
              size="small"
              icon={<PrinterOutlined />}
              onClick={() => setTicket(ticketFromAppointment(a))}
              aria-label={`In STT ${a.bookingCode}`}
            >
              In STT
            </Button>
          )}
          {canMarkNoShow(a) && (
            <Popconfirm
              title="Đánh dấu khách không đến?"
              description="Lịch chuyển sang Không đến và ghi nhận vào lịch sử SĐT."
              okText="Không đến"
              cancelText="Đóng"
              onConfirm={() => noShowMut.mutate(a.id)}
            >
              <Button size="small" danger aria-label={`Không đến ${a.bookingCode}`}>
                Không đến
              </Button>
            </Popconfirm>
          )}
          {a.status === 'NO_SHOW' && (
            <Button
              size="small"
              type="primary"
              ghost
              icon={<UserAddOutlined />}
              onClick={() => {
                setWalkInPrefill({
                  workShiftId: a.workShiftId,
                  specialtyId: a.specialtyId,
                  doctorUserId: a.doctorUserId,
                  phone: a.phone,
                  patientId: a.patientId,
                  symptoms: a.symptoms,
                })
                setWalkInOpen(true)
              }}
              aria-label={`Tiếp nhận lại ${a.bookingCode}`}
            >
              Nhận lại
            </Button>
          )}
          {a.patientId != null && (
            <Button size="small" onClick={() => setEditingPatientId(a.patientId)} aria-label={`Hồ sơ ${a.patientCode}`}>
              Hồ sơ
            </Button>
          )}
          {(a.status === 'BOOKED' || a.status === 'CHECKED_IN') && (
            <Button
              size="small"
              danger
              onClick={() => {
                cancelForm.resetFields()
                setCancelling(a)
              }}
              aria-label={`Hủy ${a.bookingCode}`}
            >
              {a.status === 'CHECKED_IN' ? 'Hủy khám' : 'Hủy'}
            </Button>
          )}
        </div>
      ),
    },
  ]

  return (
    <div>
      <div className="admin-toolbar">
        <Select
          id="rcp-today-shift"
          allowClear
          placeholder="Tất cả buổi"
          style={{ width: 160 }}
          value={workShiftId}
          onChange={(v) => { setWorkShiftId(v); setPage(0) }}
          options={shifts.data?.map((s) => ({ value: s.id, label: `${s.name} (${s.startTime.slice(0, 5)})` }))}
        />
        <Select
          id="rcp-today-doctor"
          allowClear
          showSearch
          optionFilterProp="label"
          placeholder="Tất cả bác sĩ"
          style={{ width: 210 }}
          value={doctorUserId}
          onChange={(v) => { setDoctorUserId(v); setPage(0) }}
          options={doctors.data?.map((d) => ({ value: d.userId, label: d.fullName }))}
        />
        <Select
          id="rcp-today-status"
          allowClear
          placeholder="Tất cả trạng thái"
          style={{ width: 165 }}
          value={status}
          onChange={(v) => { setStatus(v); setPage(0) }}
          options={(Object.keys(STATUS_LABEL) as AppointmentStatus[]).map((k) => ({ value: k, label: STATUS_LABEL[k] }))}
        />
        <Input.Search
          id="rcp-today-search"
          allowClear
          placeholder="Tìm theo tên, SĐT, mã lịch"
          style={{ width: 260, maxWidth: '100%' }}
          onSearch={(v) => { setQ(v.trim()); setPage(0) }}
        />
        <Button icon={<ReloadOutlined />} onClick={() => list.refetch()}>
          Tải lại
        </Button>
        <Button
          type="primary"
          icon={<UserAddOutlined />}
          style={{ marginLeft: 'auto' }}
          onClick={() => setWalkInOpen(true)}
        >
          Tiếp nhận vãng lai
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
          showTotal: (t) => `${t} lượt hôm nay`,
          onChange: (p) => setPage(p - 1),
        }}
        locale={{
          emptyText: (
            <Empty description={list.isError ? errorMessage(list.error) : 'Chưa có lịch hẹn nào trong hôm nay'}>
              {!list.isError && (
                <Button type="primary" icon={<UserAddOutlined />} onClick={() => setWalkInOpen(true)}>
                  Tiếp nhận khách vãng lai
                </Button>
              )}
            </Empty>
          ),
        }}
      />

      <CheckInDialog
        appointment={checkingIn}
        onClose={() => setCheckingIn(null)}
        onCheckedIn={(a) => setTicket(ticketFromAppointment(a))}
      />
      <BookingRescheduleDialog appointment={rescheduling} onClose={() => setRescheduling(null)} />
      <WalkInDialog
        open={walkInOpen}
        initial={walkInPrefill}
        onClose={() => {
          setWalkInOpen(false)
          setWalkInPrefill(null)
        }}
        onCreated={(a) => setTicket(ticketFromAppointment(a))}
      />
      <PatientQuickModal patientId={editingPatientId} onClose={() => setEditingPatientId(null)} />
      <QueueTicketModal ticket={ticket} onClose={() => setTicket(null)} />

      <Modal
        title={
          cancelling
            ? cancelling.status === 'CHECKED_IN'
              ? `Hủy lượt khám · ${cancelling.bookingCode}`
              : `Hủy lịch hẹn · ${cancelling.bookingCode}`
            : ''
        }
        open={!!cancelling}
        okText="Xác nhận hủy"
        okButtonProps={{ danger: true, loading: cancelMut.isPending }}
        cancelText="Đóng"
        onCancel={() => setCancelling(null)}
        onOk={() => cancelForm.submit()}
        destroyOnClose
      >
        {cancelling && (
          <p>
            <b>{cancelling.patientName}</b> ({cancelling.phone})
            {cancelling.queueNumber ? ` · STT #${cancelling.queueNumber}` : ''}
            {cancelling.doctorName ? ` · ${cancelling.doctorName}` : ''}
          </p>
        )}
        <Form
          form={cancelForm}
          layout="vertical"
          onFinish={(v) => cancelling && cancelMut.mutate({ id: cancelling.id, reason: v.reason.trim() })}
        >
          <Form.Item
            name="reason"
            label="Lý do hủy"
            rules={[
              { required: true, whitespace: true, message: 'Nhập lý do hủy' },
              { max: 255, message: 'Lý do tối đa 255 ký tự' },
            ]}
          >
            <Input.TextArea id="rcp-cancel-reason" rows={3} maxLength={255} placeholder="Ví dụ: Bệnh nhân có việc đột xuất, không tiếp tục chờ khám..." />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  )
}
