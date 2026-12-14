import { PrinterOutlined, RollbackOutlined } from '@ant-design/icons'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Alert, App, Button, Input, Modal, Spin, Tag } from 'antd'
import dayjs from 'dayjs'
import { useState } from 'react'
import { contentApi, withDefaults } from '@/features/landing'
import { errorMessage } from '@/shared/api/http'
import { receptionBillingApi, type InvoiceDetail, type PaymentMethod } from './api'

const PAYMENT_LABEL: Record<PaymentMethod, string> = {
  CASH: 'Tiền mặt',
  QR: 'Chuyển khoản QR',
  CARD: 'Thẻ ngân hàng',
}

const fmtVnd = (n: number | null | undefined) => `${(n ?? 0).toLocaleString('vi-VN')} đ`

interface Props {
  invoiceId: number | null
  initialData?: InvoiceDetail | null
  onClose: () => void
}

/** Xem chi tiết, in hóa đơn thu phí khám/CLS và hỗ trợ hoàn tiền khi cần. */
export default function InvoicePrintModal({ invoiceId, initialData, onClose }: Props) {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [refundOpen, setRefundOpen] = useState(false)
  const [refundReason, setRefundReason] = useState('')

  const open = invoiceId != null || !!initialData
  const targetId = invoiceId ?? initialData?.id ?? null

  const homepage = useQuery({
    queryKey: ['homepage'],
    queryFn: contentApi.homepage,
    staleTime: 5 * 60_000,
    enabled: open,
  })
  const clinicName = withDefaults(homepage.data).intro.brandName

  const detail = useQuery({
    queryKey: ['reception', 'billing', 'invoice', targetId],
    queryFn: () => receptionBillingApi.invoiceDetail(targetId!),
    enabled: open && targetId != null,
    initialData: initialData ?? undefined,
  })

  const refundMut = useMutation({
    mutationFn: () => receptionBillingApi.refund(targetId!, refundReason.trim()),
    onSuccess: (updated) => {
      message.success(`Đã hoàn tiền hóa đơn ${updated.invoiceNo}`)
      setRefundOpen(false)
      setRefundReason('')
      qc.setQueryData(['reception', 'billing', 'invoice', updated.id], updated)
      qc.invalidateQueries({ queryKey: ['reception', 'billing'] })
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const inv = detail.data

  return (
    <Modal
      title={inv ? `Hóa đơn thu phí · ${inv.invoiceNo}` : 'Hóa đơn thu phí'}
      open={open}
      width={680}
      centered
      rootClassName="ms-invoice-modal"
      onCancel={() => {
        setRefundOpen(false)
        setRefundReason('')
        onClose()
      }}
      footer={[
        inv?.status === 'PAID' && !refundOpen ? (
          <Button
            key="refund"
            danger
            icon={<RollbackOutlined />}
            onClick={() => setRefundOpen(true)}
          >
            Hoàn tiền
          </Button>
        ) : null,
        <Button key="close" onClick={onClose}>
          Đóng
        </Button>,
        <Button
          key="print"
          type="primary"
          icon={<PrinterOutlined />}
          disabled={!inv}
          onClick={() => window.print()}
        >
          In hóa đơn
        </Button>,
      ]}
    >
      {detail.isLoading && !inv ? (
        <div className="booking-loading"><Spin /></div>
      ) : detail.isError && !inv ? (
        <Alert type="error" showIcon message={errorMessage(detail.error)} />
      ) : inv ? (
        <>
          {refundOpen && (
            <div className="rcp-refund-box no-print">
              <div style={{ fontWeight: 600, marginBottom: 6 }}>Xác nhận hoàn tiền hóa đơn {inv.invoiceNo}</div>
              <Input
                value={refundReason}
                onChange={(e) => setRefundReason(e.target.value)}
                placeholder="Nhập lý do hoàn tiền (ví dụ: Nhập nhầm dịch vụ, khách hủy CLS...)"
                maxLength={255}
              />
              <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginTop: 8 }}>
                <Button size="small" onClick={() => { setRefundOpen(false); setRefundReason('') }}>
                  Hủy
                </Button>
                <Button
                  size="small"
                  danger
                  type="primary"
                  loading={refundMut.isPending}
                  disabled={!refundReason.trim()}
                  onClick={() => refundMut.mutate()}
                >
                  Xác nhận hoàn tiền
                </Button>
              </div>
            </div>
          )}

          <div className="ms-invoice-sheet">
            <div className="ms-invoice-head">
              <div>
                <div className="ms-invoice-brand">{clinicName}</div>
                <div className="ms-invoice-sub">PHIẾU THU & HÓA ĐƠN DỊCH VỤ KHÁM CHỮA BỆNH</div>
              </div>
              <div className="ms-invoice-meta">
                <div><b>Số HĐ:</b> {inv.invoiceNo}</div>
                {inv.einvoiceCode && <div><b>Mã HĐĐT:</b> {inv.einvoiceCode}</div>}
                <div>
                  <b>Trạng thái:</b>{' '}
                  {inv.status === 'PAID' ? (
                    <Tag color="success" style={{ margin: 0 }}>Đã thanh toán</Tag>
                  ) : inv.status === 'REFUNDED' ? (
                    <Tag color="error" style={{ margin: 0 }}>Đã hoàn tiền</Tag>
                  ) : (
                    <Tag color="warning" style={{ margin: 0 }}>Chưa thanh toán</Tag>
                  )}
                </div>
              </div>
            </div>

            {inv.status === 'REFUNDED' && inv.refundReason && (
              <Alert
                type="error"
                showIcon
                style={{ marginBottom: 12 }}
                message={`Hóa đơn đã hoàn tiền: ${inv.refundReason}`}
              />
            )}

            <div className="ms-invoice-info-grid">
              <div><b>Bệnh nhân:</b> {inv.patientName ?? '—'} {inv.patientCode ? `(${inv.patientCode})` : ''}</div>
              <div><b>Số điện thoại:</b> {inv.phone ?? '—'}</div>
              <div><b>Mã lịch hẹn:</b> {inv.bookingCode ?? '—'}</div>
              <div><b>Ngày khám:</b> {inv.visitDate ? dayjs(inv.visitDate).format('DD/MM/YYYY') : '—'}</div>
              <div><b>Bác sĩ / Chuyên khoa:</b> {[inv.doctorName, inv.specialtyName].filter(Boolean).join(' · ') || '—'}</div>
              <div><b>Phòng khám:</b> {inv.roomName ?? '—'}</div>
              {inv.bhytNumber && <div><b>Số thẻ BHYT:</b> {inv.bhytNumber}</div>}
              {inv.address && <div><b>Địa chỉ:</b> {inv.address}</div>}
            </div>

            <table className="ms-invoice-table">
              <thead>
                <tr>
                  <th style={{ width: 40 }}>STT</th>
                  <th>Dịch vụ</th>
                  <th style={{ width: 64, textAlign: 'right' }}>SL</th>
                  <th style={{ width: 120, textAlign: 'right' }}>Đơn giá</th>
                  <th style={{ width: 130, textAlign: 'right' }}>Thành tiền</th>
                </tr>
              </thead>
              <tbody>
                {inv.items.map((item, idx) => (
                  <tr key={item.id}>
                    <td>{idx + 1}</td>
                    <td>{item.serviceName}</td>
                    <td style={{ textAlign: 'right' }}>{item.quantity}</td>
                    <td style={{ textAlign: 'right' }}>{fmtVnd(item.unitPrice)}</td>
                    <td style={{ textAlign: 'right', fontWeight: 500 }}>{fmtVnd(item.amount)}</td>
                  </tr>
                ))}
              </tbody>
            </table>

            <div className="ms-invoice-totals">
              <div className="ms-invoice-total-row">
                <span>Tổng tiền dịch vụ:</span>
                <b>{fmtVnd(inv.total)}</b>
              </div>
              {inv.insuranceAmount > 0 && (
                <div className="ms-invoice-total-row">
                  <span>BHYT chi trả:</span>
                  <span>-{fmtVnd(inv.insuranceAmount)}</span>
                </div>
              )}
              {inv.discountAmount > 0 && (
                <div className="ms-invoice-total-row">
                  <span>Giảm giá:</span>
                  <span>-{fmtVnd(inv.discountAmount)}</span>
                </div>
              )}
              <div className="ms-invoice-total-row is-grand">
                <span>Khách đã thanh toán:</span>
                <span>{fmtVnd(inv.payableAmount)}</span>
              </div>
              <div className="ms-invoice-total-row">
                <span>Phương thức:</span>
                <span>
                  {inv.paymentMethod ? PAYMENT_LABEL[inv.paymentMethod] : '—'}
                  {inv.gatewayTxnId ? ` · Mã GD: ${inv.gatewayTxnId}` : ''}
                </span>
              </div>
              {inv.note && (
                <div className="ms-invoice-total-row">
                  <span>Ghi chú:</span>
                  <span>{inv.note}</span>
                </div>
              )}
            </div>

            <div className="ms-invoice-footer">
              <div>
                <div><b>Thời điểm thu:</b> {inv.paidAt ? dayjs(inv.paidAt).format('HH:mm DD/MM/YYYY') : '—'}</div>
                <div><b>Thu ngân / Lễ tân:</b> {inv.cashierName ?? '—'}</div>
              </div>
              <div className="ms-invoice-sign">
                <div><b>Người lập phiếu</b></div>
                <div className="ms-invoice-sign-hint">(Ký và ghi rõ họ tên)</div>
              </div>
            </div>
          </div>
        </>
      ) : null}
    </Modal>
  )
}
