import { CheckCircleOutlined, PlusOutlined, ReloadOutlined } from '@ant-design/icons'
import { keepPreviousData, useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { App, Button, DatePicker, Empty, Form, Input, Modal, Select, Table, Tag } from 'antd'
import type { ColumnsType } from 'antd/es/table'
import dayjs, { type Dayjs } from 'dayjs'
import { useEffect, useRef, useState } from 'react'
import { errorMessage } from '@/shared/api/http'
import BookingCreateDialog from './BookingCreateDialog'
import {
  appointmentStatusBadge,
  CHANNEL_LABEL,
  receptionApi,
  STATUS_LABEL,
  type AppointmentRow,
  type AppointmentStatus,
} from './api'

const PAGE_SIZE = 20

const hhmm = (iso: string) => dayjs(iso).format('HH:mm')
/** Giờ hẹn khi đã xếp; chưa xếp thì hiện buổi */
const timeText = (a: AppointmentRow) =>
  a.startAt && a.endAt
    ? `${hhmm(a.startAt)}–${hhmm(a.endAt)}`
    : `${a.workShiftName ?? ''} ${a.workShiftStart ?? ''}–${a.workShiftEnd ?? ''}`

/** Menu Lịch hẹn: danh sách lịch hẹn của khách, đặt hộ và hủy lịch (ADMIN, RECEPTIONIST). */
export default function BookingPage() {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [range, setRange] = useState<[Dayjs, Dayjs]>([dayjs(), dayjs()])
  const [doctorUserId, setDoctorUserId] = useState<number>()
  const [status, setStatus] = useState<AppointmentStatus>()
  const [confirmed, setConfirmed] = useState<boolean>()
  const [q, setQ] = useState('')
  const [creating, setCreating] = useState(false)
  const [confirming, setConfirming] = useState<AppointmentRow | null>(null)
  const [cancelling, setCancelling] = useState<AppointmentRow | null>(null)
  const [confirmForm] = Form.useForm<{ note?: string }>()
  const [cancelForm] = Form.useForm<{ reason: string }>()

  const filter = {
    from: range[0].format('YYYY-MM-DD'),
    to: range[1].format('YYYY-MM-DD'),
    doctorUserId,
    status,
    confirmed,
    q,
  }
  // Cuộn vô hạn: tải trang kế khi phần tử canh cuối bảng lọt vào vùng cuộn
  const list = useInfiniteQuery({
    queryKey: ['reception', 'appointments', filter],
    queryFn: ({ pageParam }) => receptionApi.list({ ...filter, page: pageParam, size: PAGE_SIZE }),
    initialPageParam: 0,
    getNextPageParam: (last) => (last.page.number + 1 < last.page.totalPages ? last.page.number + 1 : undefined),
    placeholderData: keepPreviousData,
  })
  const rows = list.data?.pages.flatMap((p) => p.content) ?? []
  const total = list.data?.pages[0]?.page.totalElements ?? 0
  const scrollRef = useRef<HTMLDivElement>(null)
  const sentinel = useRef<HTMLDivElement>(null)
  const { hasNextPage, isFetchingNextPage, fetchNextPage, isPlaceholderData } = list
  useEffect(() => {
    const el = sentinel.current
    // Đang hiện dữ liệu cũ của bộ lọc trước: chưa tải trang kế
    if (!el || !hasNextPage || isPlaceholderData) return
    const io = new IntersectionObserver(
      (es) => { if (es[0].isIntersecting && !isFetchingNextPage) fetchNextPage() },
      { root: scrollRef.current, rootMargin: '200px' },
    )
    io.observe(el)
    return () => io.disconnect()
  }, [hasNextPage, isFetchingNextPage, fetchNextPage, isPlaceholderData, rows.length])
  const doctors = useQuery({ queryKey: ['reception', 'doctors'], queryFn: receptionApi.doctors, staleTime: 60_000 })

  const cancel = useMutation({
    mutationFn: ({ id, reason }: { id: number; reason: string }) => receptionApi.cancel(id, reason),
    onSuccess: (a) => {
      message.success(`Đã hủy lịch ${a.bookingCode}`)
      setCancelling(null)
      qc.invalidateQueries({ queryKey: ['reception'] })
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const confirm = useMutation({
    mutationFn: ({ id, note }: { id: number; note?: string }) => receptionApi.confirm(id, note),
    onSuccess: (a) => {
      message.success(`Đã xác nhận lịch ${a.bookingCode} và gửi thông báo tới khách`)
      setConfirming(null)
      qc.invalidateQueries({ queryKey: ['reception'] })
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  // Đổi bộ lọc thì cuộn về đầu danh sách
  const refilter = <T,>(set: (v: T) => void) => (v: T) => {
    set(v)
    scrollRef.current?.scrollTo({ top: 0 })
  }

  const columns: ColumnsType<AppointmentRow> = [
    {
      title: 'Giờ hẹn',
      key: 'time',
      width: 118,
      render: (_, a) => (
        <div>
          <b>{timeText(a)}</b>
          {range[0].format('YYYY-MM-DD') !== range[1].format('YYYY-MM-DD') && (
            <div className="appt-sub">{dayjs(a.visitDate).format('DD/MM/YYYY')}</div>
          )}
        </div>
      ),
    },
    { title: 'Mã lịch', dataIndex: 'bookingCode', width: 92, render: (v: string) => <span className="booking-code">{v}</span> },
    {
      title: 'Bệnh nhân',
      key: 'patient',
      render: (_, a) => (
        <div>
          <b>{a.patientName}</b>
          {a.allergyNote && <Tag color="error" className="ws-tag">Dị ứng: {a.allergyNote}</Tag>}
          <div className="appt-sub">{a.phone} · {a.patientCode ?? 'Chưa có hồ sơ'}</div>
          {a.symptoms && <div className="appt-sub booking-symptoms">Triệu chứng: {a.symptoms}</div>}
        </div>
      ),
    },
    {
      title: 'Bác sĩ',
      key: 'doctor',
      render: (_, a) => (
        <div>
          {a.doctorName ?? <span className="appt-sub">Chờ xếp bác sĩ</span>}
          <div className="appt-sub">
            {[a.specialtyName, a.roomName, a.designated ? 'Chỉ định' : null].filter(Boolean).join(' · ')}
          </div>
        </div>
      ),
    },
    {
      title: 'Kênh đặt',
      key: 'channel',
      width: 100,
      render: (_, a) => (
        <div>
          {CHANNEL_LABEL[a.channel]}
          {a.createdByName && <div className="appt-sub">{a.createdByName}</div>}
        </div>
      ),
    },
    {
      title: 'Trạng thái',
      key: 'status',
      width: 138,
      render: (_, a) => {
        const badge = appointmentStatusBadge(a)
        const isOnline = a.channel === 'APP' || a.channel === 'WEB' || a.channel === 'GUEST' || a.channel === 'AI'
        const waitMinutes = dayjs().diff(dayjs(a.createdAt), 'minute')
        const overdueConfirm = a.status === 'BOOKED' && !a.confirmedAt && isOnline && waitMinutes >= 20
        return (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 3, alignItems: 'flex-start' }}>
            <Tag color={badge.color}>{badge.label}</Tag>
            {a.status === 'BOOKED' && (
              a.confirmedAt ? (
                <Tag color="success">Đã xác nhận</Tag>
              ) : overdueConfirm ? (
                <Tag color="error">Quá hạn XN ({waitMinutes}p)</Tag>
              ) : (
                <Tag color="gold">Chờ xác nhận</Tag>
              )
            )}
            {a.confirmedByName && <div className="appt-sub">XN: {a.confirmedByName}</div>}
            {a.confirmNote && <div className="appt-sub">{a.confirmNote}</div>}
            {a.cancelReason && <div className="appt-sub">{a.cancelReason}</div>}
            {a.rescheduleCount > 0 && <div className="appt-sub">Đã đổi lịch {a.rescheduleCount} lần</div>}
          </div>
        )
      },
    },
    {
      title: 'Đặt lúc',
      dataIndex: 'createdAt',
      width: 92,
      render: (v: string) => (
        <div>
          <div>{dayjs(v).format('HH:mm')}</div>
          <div className="appt-sub">{dayjs(v).format('DD/MM/YYYY')}</div>
        </div>
      ),
    },
    {
      title: 'Thao tác',
      key: 'actions',
      width: 122,
      align: 'center',
      render: (_, a) => {
        const btnStyle = {
          width: 104,
          height: 28,
          display: 'inline-flex',
          alignItems: 'center',
          justifyContent: 'center',
        } as const
        return (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 6, alignItems: 'center' }}>
            {a.status === 'BOOKED' && !a.confirmedAt && (
              <Button
                size="small"
                type="primary"
                style={btnStyle}
                icon={<CheckCircleOutlined />}
                onClick={() => {
                  confirmForm.resetFields()
                  setConfirming(a)
                }}
                aria-label={`Xác nhận ${a.bookingCode}`}
              >
                Xác nhận
              </Button>
            )}
            {a.status === 'BOOKED' || a.status === 'CHECKED_IN' ? (
              <Button
                size="small"
                danger
                style={btnStyle}
                onClick={() => {
                  cancelForm.resetFields()
                  setCancelling(a)
                }}
                aria-label={`Hủy lịch ${a.bookingCode}`}
              >
                {a.status === 'CHECKED_IN' ? 'Hủy khám' : 'Hủy'}
              </Button>
            ) : (
              <span className="appt-sub">—</span>
            )}
          </div>
        )
      },
    },
  ]

  return (
    <div className="admin-page">
      <div className="admin-head">
        <h1>Lịch hẹn</h1>
        <Button type="primary" icon={<PlusOutlined />} onClick={() => setCreating(true)}>
          Đặt lịch hộ
        </Button>
      </div>

      <div className="admin-toolbar">
        <DatePicker.RangePicker
          id="booking-range"
          allowClear={false}
          format="DD/MM/YYYY"
          value={range}
          onChange={(v) => v?.[0] && v[1] && refilter(setRange)([v[0], v[1]])}
        />
        <Button
          size="small"
          type={range[0].isSame(dayjs(), 'day') && range[1].isSame(dayjs(), 'day') ? 'primary' : 'default'}
          onClick={() => refilter(setRange)([dayjs(), dayjs()])}
        >
          Hôm nay
        </Button>
        <Button
          size="small"
          type={range[0].isSame(dayjs(), 'day') && range[1].isSame(dayjs().add(3, 'day'), 'day') ? 'primary' : 'default'}
          onClick={() => refilter(setRange)([dayjs(), dayjs().add(3, 'day')])}
        >
          3 ngày tới
        </Button>
        <Button
          size="small"
          type={range[0].isSame(dayjs(), 'day') && range[1].isSame(dayjs().add(7, 'day'), 'day') ? 'primary' : 'default'}
          onClick={() => refilter(setRange)([dayjs(), dayjs().add(7, 'day')])}
        >
          7 ngày tới
        </Button>
        <Select
          id="booking-doctor"
          allowClear
          showSearch
          optionFilterProp="label"
          placeholder="Tất cả bác sĩ"
          style={{ width: 190 }}
          value={doctorUserId}
          onChange={refilter(setDoctorUserId)}
          options={doctors.data?.map((d) => ({ value: d.userId, label: d.fullName }))}
        />
        <Select
          id="booking-status"
          allowClear
          placeholder="Tất cả trạng thái"
          style={{ width: 155 }}
          value={status}
          onChange={refilter(setStatus)}
          options={(Object.keys(STATUS_LABEL) as AppointmentStatus[]).map((k) => ({ value: k, label: STATUS_LABEL[k] }))}
        />
        <Select
          id="booking-confirmed"
          allowClear
          placeholder="Xác nhận"
          style={{ width: 150 }}
          value={confirmed}
          onChange={refilter(setConfirmed)}
          options={[
            { value: false, label: 'Chưa xác nhận' },
            { value: true, label: 'Đã xác nhận' },
          ]}
        />
        <Input.Search
          id="booking-search"
          allowClear
          placeholder="Tìm theo tên, SĐT, mã lịch"
          style={{ width: 220, maxWidth: '100%' }}
          onSearch={(v) => refilter(setQ)(v.trim())}
        />
        <Button icon={<ReloadOutlined />} onClick={() => list.refetch()}>Tải lại</Button>
      </div>

      <div className="admin-scroll" ref={scrollRef}>
        <Table
          rowKey="id"
          size="small"
          className="booking-table"
          columns={columns}
          dataSource={rows}
          loading={list.isFetching && !isFetchingNextPage}
          sticky={{ getContainer: () => scrollRef.current ?? window }}
          pagination={false}
          locale={{
            emptyText: (
              <Empty description={list.isError ? errorMessage(list.error) : 'Không có lịch hẹn'}>
                {!list.isError && (
                  <Button type="primary" icon={<PlusOutlined />} onClick={() => setCreating(true)}>
                    Đặt lịch hộ
                  </Button>
                )}
              </Empty>
            ),
          }}
        />
        <div ref={sentinel} className="booking-more" aria-live="polite">
          {rows.length > 0 && (isFetchingNextPage
            ? 'Đang tải thêm…'
            : hasNextPage ? `${rows.length} / ${total} lịch hẹn` : `${total} lịch hẹn`)}
        </div>
      </div>

      <BookingCreateDialog open={creating} onClose={() => setCreating(false)} />

      <Modal
        title={confirming ? `Xác nhận lịch hẹn · ${confirming.bookingCode}` : ''}
        open={!!confirming}
        okText="Xác nhận lịch"
        okButtonProps={{ loading: confirm.isPending }}
        cancelText="Đóng"
        onCancel={() => setConfirming(null)}
        onOk={() => confirmForm.submit()}
        destroyOnClose
      >
        {confirming && (
          <p>
            <b>{confirming.patientName}</b> ({confirming.phone}) · {timeText(confirming)}{' '}
            {dayjs(confirming.visitDate).format('DD/MM/YYYY')}
            {confirming.doctorName && ` · ${confirming.doctorName}`}
          </p>
        )}
        <Form
          form={confirmForm}
          layout="vertical"
          onFinish={(v) => confirming && confirm.mutate({ id: confirming.id, note: v.note })}
        >
          <Form.Item
            name="note"
            label="Ghi chú xác nhận / gọi điện (tùy chọn)"
            rules={[{ max: 255, message: 'Ghi chú tối đa 255 ký tự' }]}
          >
            <Input.TextArea
              id="booking-confirm-note"
              rows={2}
              maxLength={255}
              placeholder="Ví dụ: Đã gọi xác nhận khách sẽ đến đúng giờ"
            />
          </Form.Item>
        </Form>
      </Modal>

      <Modal
        title={
          cancelling
            ? cancelling.status === 'CHECKED_IN'
              ? `Hủy lượt khám · ${cancelling.bookingCode}`
              : `Hủy lịch ${cancelling.bookingCode}`
            : ''
        }
        open={!!cancelling}
        okText={cancelling?.status === 'CHECKED_IN' ? 'Xác nhận hủy khám' : 'Hủy lịch'}
        okButtonProps={{ danger: true, loading: cancel.isPending }}
        cancelText="Đóng"
        onCancel={() => setCancelling(null)}
        onOk={() => cancelForm.submit()}
        destroyOnClose
      >
        {cancelling && (
          <p>
            {cancelling.patientName} · {timeText(cancelling)} {dayjs(cancelling.visitDate).format('DD/MM/YYYY')}
            {cancelling.doctorName && ` · ${cancelling.doctorName}`}
          </p>
        )}
        <Form
          form={cancelForm}
          layout="vertical"
          onFinish={(v) => cancelling && cancel.mutate({ id: cancelling.id, reason: v.reason.trim() })}
        >
          <Form.Item
            name="reason"
            label="Lý do hủy"
            rules={[
              { required: true, whitespace: true, message: 'Nhập lý do hủy' },
              { max: 255, message: 'Lý do tối đa 255 ký tự' },
            ]}
          >
            <Input.TextArea id="booking-cancel-reason" rows={3} maxLength={255} />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  )
}
