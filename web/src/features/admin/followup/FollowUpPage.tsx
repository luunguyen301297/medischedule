import { CalendarOutlined, ReloadOutlined, SendOutlined } from '@ant-design/icons'
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { App, Button, Checkbox, DatePicker, Empty, Input, Table, Tag, Tooltip, Typography } from 'antd'
import type { ColumnsType } from 'antd/es/table'
import dayjs, { type Dayjs } from 'dayjs'
import { useMemo, useState } from 'react'
import { clinicToday } from '@/features/landing'
import { errorMessage } from '@/shared/api/http'
import BookingCreateDialog, { type BookingCreatePrefill } from '../booking/BookingCreateDialog'
import { followUpApi, type FollowUpQuery, type FollowUpRow, type RemindResult } from './api'
import './followup.css'

const PAGE_SIZE = 20

const dmy = (d: string) => dayjs(d).format('DD/MM/YYYY')

/** Tuổi tròn năm tại ngày `today` (YYYY-MM-DD). */
const ageOf = (dob: string, today: string) => dayjs(today).diff(dayjs(dob), 'year')

/** Nhãn hạn tái khám so với hôm nay (giờ phòng khám). */
function dueTag(followUpDate: string, today: string) {
  const days = dayjs(today).diff(dayjs(followUpDate), 'day')
  if (days > 0) return <Tag color="error">Quá hạn {days} ngày</Tag>
  if (days === 0) return <Tag color="warning">Hôm nay</Tag>
  return null
}

const resultText = (r: RemindResult) => `Đã gửi ${r.sent} thông báo${r.skipped ? `, bỏ qua ${r.skipped}` : ''}`

/**
 * Menu "Nhắc tái khám" (ADMIN, RECEPTIONIST): bệnh nhân có ngày tái khám trong khoảng đang lọc mà chưa đặt lịch, kèm
 * liên hệ + buổi khám trước; gửi thông báo trong ứng dụng cho người đã chọn hoặc toàn bộ kết quả lọc.
 */
export default function FollowUpPage() {
  const { message, modal } = App.useApp()
  const qc = useQueryClient()
  const today = clinicToday()
  // Mặc định: hôm nay → hết 7 ngày tới (AC-05)
  const [range, setRange] = useState<[Dayjs, Dayjs]>(() => [dayjs(today), dayjs(today).add(7, 'day')])
  const [q, setQ] = useState('')
  const [page, setPage] = useState(0)
  const [selected, setSelected] = useState<Map<number, FollowUpRow>>(new Map())
  const [bookingPrefill, setBookingPrefill] = useState<BookingCreatePrefill | null>(null)

  const filter: FollowUpQuery = { from: range[0].format('YYYY-MM-DD'), to: range[1].format('YYYY-MM-DD'), q }
  const list = useQuery({
    queryKey: ['reception', 'follow-ups', filter, page],
    queryFn: () => followUpApi.list({ ...filter, page, size: PAGE_SIZE }),
    placeholderData: keepPreviousData,
  })
  const rows = list.data?.page.content ?? []
  const total = list.data?.page.page.totalElements ?? 0
  const withAccount = list.data?.withAccount ?? 0
  const remindedWithAccount = list.data?.remindedWithAccount ?? 0

  const remind = useMutation({
    mutationFn: followUpApi.remind,
    onSuccess: (r) => {
      message.success(resultText(r))
      setSelected(new Map())
      qc.invalidateQueries({ queryKey: ['reception', 'follow-ups'] })
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  // Đổi bộ lọc: về trang đầu, bỏ lựa chọn (dòng đã chọn có thể không còn trong kết quả)
  const refilter = (apply: () => void) => {
    apply()
    setPage(0)
    setSelected(new Map())
  }
  const quick = (from: string, to: string) => refilter(() => setRange([dayjs(from), dayjs(to)]))

  const sendSelected = () => {
    const picked = [...selected.values()]
    const reminded = picked.filter((r) => r.remindCount > 0).length
    const recordIds = picked.map((r) => r.recordId)
    modal.confirm({
      title: `Gửi nhắc tái khám cho ${picked.length} bệnh nhân?`,
      content: reminded > 0
        ? `${reminded} bệnh nhân đã được nhắc trước đó, vẫn gửi lại?`
        : 'Mỗi bệnh nhân nhận một thông báo trong ứng dụng.',
      okText: 'Gửi nhắc',
      cancelText: 'Huỷ',
      onOk: () => remind.mutateAsync({ recordIds, includeReminded: true }).catch(() => undefined),
    })
  }

  const sendAll = () => {
    let includeReminded = false
    const fresh = withAccount - remindedWithAccount
    modal.confirm({
      title: 'Gửi nhắc tái khám cho toàn bộ kết quả lọc?',
      width: 480,
      content: (
        <div className="fu-confirm">
          <p>
            <b>{withAccount}</b> bệnh nhân có tài khoản trong kết quả lọc (mọi trang)
            {remindedWithAccount > 0 && <>, trong đó <b>{remindedWithAccount}</b> người đã được nhắc trước đó</>}.
          </p>
          {remindedWithAccount > 0 && (
            <Checkbox onChange={(e) => { includeReminded = e.target.checked }}>
              Gửi lại cho cả người đã nhắc
            </Checkbox>
          )}
          {remindedWithAccount > 0 && <p className="appt-sub">Mặc định chỉ gửi cho {fresh} người chưa được nhắc.</p>}
        </div>
      ),
      okText: 'Gửi tất cả',
      cancelText: 'Huỷ',
      onOk: () => remind.mutateAsync({ filter, includeReminded }).catch(() => undefined),
    })
  }

  const columns: ColumnsType<FollowUpRow> = useMemo(() => [
    {
      title: 'Bệnh nhân',
      key: 'patient',
      render: (_, r) => (
        <div>
          <b>{r.patientName}</b>
          <div className="appt-sub">
            {[r.patientCode, r.dateOfBirth ? `${ageOf(r.dateOfBirth, today)} tuổi` : null, r.gender]
              .filter(Boolean).join(' · ')}
          </div>
        </div>
      ),
    },
    {
      title: 'Liên hệ',
      key: 'contact',
      render: (_, r) => (
        <div>
          <a href={`tel:${r.phone}`}>{r.phone}</a>
          {r.hasAccount
            ? r.accountEmail && !r.accountEmail.toLowerCase().endsWith('@patient.medischedule.local') && (
                <div className="appt-sub">{r.accountEmail}</div>
              )
            : <div><Tag className="fu-noacc">Không có tài khoản – liên hệ qua SĐT</Tag></div>}
        </div>
      ),
    },
    {
      title: 'Tái khám',
      key: 'due',
      render: (_, r) => (
        <div className="booking-nowrap">
          <b>{dmy(r.followUpDate)}</b>
          <div>{dueTag(r.followUpDate, today)}</div>
        </div>
      ),
    },
    {
      title: 'Buổi khám trước',
      key: 'visit',
      render: (_, r) => (
        <div className="fu-visit">
          <div>
            {dmy(r.visitDate)} · <span className="booking-code">{r.bookingCode}</span>
          </div>
          <div className="appt-sub">
            {[r.doctorName ? `BS ${r.doctorName}` : null, r.specialtyName].filter(Boolean).join(' · ') || 'Chưa ghi bác sĩ'}
          </div>
          <div>{r.icd10Code && <span className="booking-code">{r.icd10Code}</span>} {r.diagnosis}</div>
          {r.advice && (
            <Tooltip title={r.advice}>
              <Typography.Text type="secondary" ellipsis className="fu-advice">Lời dặn: {r.advice}</Typography.Text>
            </Tooltip>
          )}
        </div>
      ),
    },
    {
      title: 'Trạng thái nhắc',
      key: 'remind',
      render: (_, r) => r.remindCount > 0 && r.lastRemindedAt ? (
        <div className="booking-nowrap">
          <Tag color="success">Đã nhắc {dayjs(r.lastRemindedAt.slice(0, 19)).format('HH:mm DD/MM/YYYY')}</Tag>
          {r.remindCount > 1 && <div className="appt-sub">{r.remindCount} lần</div>}
        </div>
      ) : <Tag>Chưa nhắc</Tag>,
    },
    {
      title: 'Thao tác',
      key: 'actions',
      width: 130,
      render: (_, r) => (
        <Button
          size="small"
          type="primary"
          ghost
          icon={<CalendarOutlined />}
          onClick={() =>
            setBookingPrefill({
              recordId: r.recordId,
              phone: r.phone,
              patientId: r.patientId,
              fullName: r.patientName,
              date: r.followUpDate,
              specialtyName: r.specialtyName,
              symptoms: r.diagnosis ? `Tái khám: ${r.diagnosis}` : 'Tái khám theo hẹn',
            })
          }
          aria-label={`Đặt lịch tái khám cho ${r.patientName}`}
        >
          Đặt lịch hộ
        </Button>
      ),
    },
  ], [today])

  const empty = total === 0

  return (
    <div className="admin-page">
      <div className="admin-head">
        <div>
          <h1>Nhắc tái khám</h1>
          <p>Bệnh nhân có hẹn tái khám trong khoảng ngày đã chọn mà chưa đặt lịch.</p>
        </div>
        <div className="fu-actions">
          <Button
            type="primary"
            icon={<SendOutlined />}
            disabled={selected.size === 0 || empty}
            loading={remind.isPending}
            onClick={sendSelected}
          >
            Gửi nhắc ({selected.size})
          </Button>
          <Button icon={<SendOutlined />} disabled={withAccount === 0 || empty} loading={remind.isPending} onClick={sendAll}>
            Gửi tất cả
          </Button>
        </div>
      </div>

      <div className="admin-toolbar">
        <DatePicker.RangePicker
          id="followup-range"
          allowClear={false}
          format="DD/MM/YYYY"
          value={range}
          onChange={(v) => v?.[0] && v[1] && refilter(() => setRange([v[0]!, v[1]!]))}
        />
        <Button onClick={() => quick(today, dayjs(today).add(7, 'day').format('YYYY-MM-DD'))}>7 ngày tới</Button>
        <Button
          onClick={() => quick(dayjs(today).subtract(30, 'day').format('YYYY-MM-DD'),
            dayjs(today).subtract(1, 'day').format('YYYY-MM-DD'))}
        >
          Quá hạn (30 ngày qua)
        </Button>
        <Input.Search
          id="followup-search"
          allowClear
          placeholder="Tìm theo tên, mã BN, SĐT"
          style={{ width: 280, maxWidth: '100%' }}
          onSearch={(v) => refilter(() => setQ(v.trim()))}
        />
        <Button icon={<ReloadOutlined />} onClick={() => list.refetch()}>Tải lại</Button>
      </div>

      <div className="fu-summary" aria-live="polite">
        Tổng <b>{total}</b> · Có tài khoản <b>{withAccount}</b>
        {selected.size > 0 && <> · Đang chọn <b>{selected.size}</b></>}
      </div>

      <div className="admin-scroll">
        <Table
          rowKey="recordId"
          size="small"
          columns={columns}
          dataSource={rows}
          loading={list.isFetching}
          scroll={{ x: 'max-content' }}
          rowSelection={{
            selectedRowKeys: [...selected.keys()],
            preserveSelectedRowKeys: true,
            getCheckboxProps: (r) => ({ disabled: !r.hasAccount, 'aria-label': `Chọn ${r.patientName}` }),
            onChange: (keys, picked) => {
              setSelected((prev) => {
                const next = new Map<number, FollowUpRow>()
                const byId = new Map(picked.filter(Boolean).map((r) => [r.recordId, r]))
                keys.forEach((k) => {
                  const id = Number(k)
                  const row = byId.get(id) ?? prev.get(id)
                  if (row) next.set(id, row)
                })
                return next
              })
            },
          }}
          expandable={{
            rowExpandable: (r) => !!r.advice,
            expandedRowRender: (r) => <p className="fu-advice-full"><b>Lời dặn:</b> {r.advice}</p>,
          }}
          pagination={{
            current: page + 1,
            pageSize: PAGE_SIZE,
            total,
            showSizeChanger: false,
            onChange: (p) => setPage(p - 1),
          }}
          locale={{
            emptyText: (
              <Empty description={list.isError ? errorMessage(list.error) : 'Không có bệnh nhân đến hạn tái khám trong khoảng này'} />
            ),
          }}
        />
      </div>

      <BookingCreateDialog
        open={!!bookingPrefill}
        initial={bookingPrefill}
        onClose={() => setBookingPrefill(null)}
        onCreated={() => {
          if (bookingPrefill?.recordId != null) {
            setSelected((prev) => {
              if (!prev.has(bookingPrefill.recordId!)) return prev
              const next = new Map(prev)
              next.delete(bookingPrefill.recordId!)
              return next
            })
          }
        }}
      />
    </div>
  )
}
