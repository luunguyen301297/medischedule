import { DollarOutlined, PrinterOutlined, ReloadOutlined, SearchOutlined } from '@ant-design/icons'
import { useQuery } from '@tanstack/react-query'
import { Alert, Button, DatePicker, Input, Select, Table, Tag } from 'antd'
import type { ColumnsType } from 'antd/es/table'
import dayjs from 'dayjs'
import { useState } from 'react'
import { errorMessage } from '@/shared/api/http'
import type { AppointmentStatus } from '../booking/api'
import {
  receptionBillingApi,
  type AppointmentBillingStatus,
  type CheckoutQueueRow,
  type InvoiceDetail,
} from './api'
import CheckoutModal from './CheckoutModal'
import InvoicePrintModal from './InvoicePrintModal'

const fmtVnd = (n: number | null | undefined) => `${(n ?? 0).toLocaleString('vi-VN')} đ`

const APPT_STATUS_META: Record<AppointmentStatus, { label: string; color: string }> = {
  BOOKED: { label: 'Đã đặt', color: 'default' },
  CHECKED_IN: { label: 'Đang chờ', color: 'blue' },
  IN_PROGRESS: { label: 'Đang khám', color: 'processing' },
  DONE: { label: 'Đã khám', color: 'success' },
  NO_SHOW: { label: 'Vắng mặt', color: 'orange' },
  CANCELLED: { label: 'Đã hủy', color: 'default' },
}

const BILLING_STATUS_META: Record<AppointmentBillingStatus, { label: string; color: string }> = {
  NONE: { label: 'Chưa thu', color: 'warning' },
  PARTIAL: { label: 'Phát sinh thêm', color: 'volcano' },
  PAID: { label: 'Đã thanh toán', color: 'success' },
  REFUNDED: { label: 'Đã hoàn tiền', color: 'error' },
}

/** Tab 5 trong màn Lễ tân: Check-out, Thanh toán & Xuất hóa đơn (thu phí khám/CLS mọi lúc, tách riêng tiền thuốc). */
export default function CheckoutBillingTab() {
  const [date, setDate] = useState(dayjs())
  const [statusFilter, setStatusFilter] = useState<AppointmentBillingStatus | undefined>()
  const [searchInput, setSearchInput] = useState('')
  const [q, setQ] = useState('')

  const [checkoutApptId, setCheckoutApptId] = useState<number | null>(null)
  const [viewInvoiceId, setViewInvoiceId] = useState<number | null>(null)
  const [printedInvoice, setPrintedInvoice] = useState<InvoiceDetail | null>(null)

  const dateStr = date.format('YYYY-MM-DD')

  const billingQuery = useQuery({
    queryKey: ['reception', 'billing', 'queue', dateStr, statusFilter, q],
    queryFn: () => receptionBillingApi.queue({ date: dateStr, status: statusFilter, q: q || undefined }),
  })

  const summary = billingQuery.data?.summary
  const rows = billingQuery.data?.items ?? []

  const columns: ColumnsType<CheckoutQueueRow> = [
    {
      title: 'STT / Ca',
      key: 'queue',
      width: 110,
      render: (_, r) => (
        <div>
          <div style={{ fontWeight: 600 }}>{r.queueNumber != null ? `#${r.queueNumber}` : '—'}</div>
          <div style={{ fontSize: 12, color: 'var(--ms-muted)' }}>{r.workShiftName ?? '—'}</div>
        </div>
      ),
    },
    {
      title: 'Mã lịch',
      dataIndex: 'bookingCode',
      width: 110,
      render: (v: string) => <span style={{ fontFamily: 'monospace', fontWeight: 600 }}>{v}</span>,
    },
    {
      title: 'Bệnh nhân',
      key: 'patient',
      render: (_, r) => (
        <div>
          <div style={{ fontWeight: 600 }}>{r.patientName}</div>
          <div style={{ fontSize: 12, color: 'var(--ms-muted)' }}>
            {r.phone}
            {r.patientCode ? ` · ${r.patientCode}` : ''}
          </div>
        </div>
      ),
    },
    {
      title: 'Bác sĩ & Phòng',
      key: 'doctor',
      render: (_, r) => (
        <div>
          <div>{r.doctorName ?? <span style={{ color: 'var(--ms-muted)' }}>Chưa xếp bác sĩ</span>}</div>
          <div style={{ fontSize: 12, color: 'var(--ms-muted)' }}>
            {[r.specialtyName, r.roomName].filter(Boolean).join(' · ') || '—'}
          </div>
        </div>
      ),
    },
    {
      title: 'Khám bệnh',
      dataIndex: 'appointmentStatus',
      width: 115,
      render: (s: AppointmentStatus) => {
        const m = APPT_STATUS_META[s]
        return <Tag color={m.color}>{m.label}</Tag>
      },
    },
    {
      title: 'Thanh toán',
      key: 'billing',
      width: 165,
      render: (_, r) => {
        const m = BILLING_STATUS_META[r.billingStatus]
        return (
          <div>
            <Tag color={m.color} style={{ marginBottom: 4 }}>{m.label}</Tag>
            <div style={{ fontSize: 12 }}>
              {r.remainingEstimate > 0 && (
                <div>Còn thu: <b style={{ color: 'var(--ms-danger)' }}>{fmtVnd(r.remainingEstimate)}</b></div>
              )}
              {r.paidTotal > 0 && (
                <div style={{ color: 'var(--ms-muted)' }}>Đã thu: <b>{fmtVnd(r.paidTotal)}</b></div>
              )}
            </div>
          </div>
        )
      },
    },
    {
      title: 'Thao tác',
      key: 'actions',
      width: 215,
      render: (_, r) => (
        <div className="rcp-action-grid">
          <Button
            size="small"
            type={r.billingStatus === 'PAID' ? 'default' : 'primary'}
            icon={<DollarOutlined />}
            onClick={() => setCheckoutApptId(r.appointmentId)}
          >
            {r.billingStatus === 'PAID' ? 'Thu thêm' : 'Thu phí'}
          </Button>
          {r.latestInvoiceId != null && (
            <Button
              size="small"
              icon={<PrinterOutlined />}
              onClick={() => {
                setPrintedInvoice(null)
                setViewInvoiceId(r.latestInvoiceId)
              }}
            >
              In hóa đơn
            </Button>
          )}
        </div>
      ),
    },
  ]

  return (
    <div>
      {summary && (
        <div className="rcp-billing-stats">
          <div className="rcp-stat-card">
            <div className="rcp-stat-label">Tổng lượt trong ngày</div>
            <div className="rcp-stat-value">{summary.totalAppointments}</div>
          </div>
          <div className="rcp-stat-card">
            <div className="rcp-stat-label">Chờ thu / Phát sinh</div>
            <div className="rcp-stat-value is-warn">{summary.unpaidCount}</div>
          </div>
          <div className="rcp-stat-card">
            <div className="rcp-stat-label">Đã thanh toán đủ</div>
            <div className="rcp-stat-value is-ok">{summary.paidCount}</div>
          </div>
          <div className="rcp-stat-card">
            <div className="rcp-stat-label">Tổng thu trong ngày</div>
            <div className="rcp-stat-value is-primary">{fmtVnd(summary.totalRevenue)}</div>
            <div className="rcp-stat-sub">
              TM: {fmtVnd(summary.cashRevenue)} · QR: {fmtVnd(summary.qrRevenue)} · Thẻ: {fmtVnd(summary.cardRevenue)}
            </div>
          </div>
        </div>
      )}

      <div className="rcp-toolbar" style={{ marginBottom: 12 }}>
        <DatePicker
          value={date}
          onChange={(d) => d && setDate(d)}
          format="DD/MM/YYYY"
          allowClear={false}
          style={{ width: 145 }}
        />
        <Select
          allowClear
          placeholder="Tất cả trạng thái thu"
          style={{ width: 185 }}
          value={statusFilter}
          onChange={setStatusFilter}
          options={[
            { value: 'NONE', label: 'Chưa thu' },
            { value: 'PARTIAL', label: 'Phát sinh thêm' },
            { value: 'PAID', label: 'Đã thanh toán' },
            { value: 'REFUNDED', label: 'Đã hoàn tiền' },
          ]}
        />
        <Input.Search
          allowClear
          placeholder="Tìm tên, SĐT, mã lịch, mã HĐ..."
          style={{ width: 260 }}
          value={searchInput}
          onChange={(e) => {
            setSearchInput(e.target.value)
            if (!e.target.value) setQ('')
          }}
          onSearch={(val) => setQ(val.trim())}
          enterButton={<SearchOutlined />}
        />
        <Button icon={<ReloadOutlined />} onClick={() => billingQuery.refetch()} loading={billingQuery.isFetching}>
          Tải lại
        </Button>
      </div>

      {billingQuery.isError && (
        <Alert type="error" showIcon style={{ marginBottom: 12 }} message={errorMessage(billingQuery.error)} />
      )}

      <Table
        rowKey="appointmentId"
        size="middle"
        loading={billingQuery.isLoading}
        dataSource={rows}
        columns={columns}
        pagination={{ pageSize: 15, showSizeChanger: false, showTotal: (t) => `${t} lượt khám` }}
      />

      <CheckoutModal
        appointmentId={checkoutApptId}
        onClose={() => setCheckoutApptId(null)}
        onCheckedOut={(inv) => {
          setViewInvoiceId(inv.id)
          setPrintedInvoice(inv)
        }}
        onViewInvoice={(invId) => {
          setPrintedInvoice(null)
          setViewInvoiceId(invId)
        }}
      />

      <InvoicePrintModal
        invoiceId={viewInvoiceId}
        initialData={printedInvoice}
        onClose={() => {
          setViewInvoiceId(null)
          setPrintedInvoice(null)
        }}
      />
    </div>
  )
}
