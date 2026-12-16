import { DeleteOutlined, PlusOutlined, PrinterOutlined } from '@ant-design/icons'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Alert, App, Button, Input, InputNumber, Modal, Radio, Select, Spin, Tag } from 'antd'
import dayjs from 'dayjs'
import { useEffect, useMemo, useState } from 'react'
import { errorMessage } from '@/shared/api/http'
import {
  receptionBillingApi,
  type InvoiceDetail,
  type MedicalServiceType,
  type PaymentMethod,
} from './api'

const fmtVnd = (n: number | null | undefined) => `${(n ?? 0).toLocaleString('vi-VN')} đ`

const SERVICE_TYPE_LABEL: Record<MedicalServiceType, string> = {
  CONSULT: 'Phí khám',
  LAB: 'Cận lâm sàng',
  DESIGNATION_FEE: 'Phụ phí chỉ định',
}

interface DraftLine {
  serviceId: number
  serviceName: string
  serviceType: MedicalServiceType
  unitPrice: number
  quantity: number
}

interface Props {
  appointmentId: number | null
  onClose: () => void
  onCheckedOut: (invoice: InvoiceDetail) => void
  onViewInvoice: (invoiceId: number) => void
}

/** Hộp thoại Check-out, Thanh toán & Xuất hóa đơn cho 1 lượt khám (thu phí khám/CLS, tách riêng tiền thuốc). */
export default function CheckoutModal({ appointmentId, onClose, onCheckedOut, onViewInvoice }: Props) {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const open = appointmentId != null

  const [lines, setLines] = useState<DraftLine[]>([])
  const [pickServiceId, setPickServiceId] = useState<number | undefined>()
  const [paymentMethod, setPaymentMethod] = useState<PaymentMethod>('CASH')
  const [insuranceAmount, setInsuranceAmount] = useState<number>(0)
  const [discountAmount, setDiscountAmount] = useState<number>(0)
  const [cashReceived, setCashReceived] = useState<number | null>(null)
  const [gatewayTxnId, setGatewayTxnId] = useState('')
  const [note, setNote] = useState('')

  const preview = useQuery({
    queryKey: ['reception', 'billing', 'preview', appointmentId],
    queryFn: () => receptionBillingApi.preview(appointmentId!),
    enabled: open,
  })

  useEffect(() => {
    if (!open) {
      setLines([])
      setPickServiceId(undefined)
      setPaymentMethod('CASH')
      setInsuranceAmount(0)
      setDiscountAmount(0)
      setCashReceived(null)
      setGatewayTxnId('')
      setNote('')
      return
    }
    if (preview.data) {
      setLines(
        preview.data.unpaidItems.map((it) => ({
          serviceId: it.serviceId,
          serviceName: it.serviceName,
          serviceType: it.serviceType,
          unitPrice: it.unitPrice,
          quantity: it.quantity,
        })),
      )
      setInsuranceAmount(preview.data.suggestedInsuranceAmount ?? 0)
      setDiscountAmount(0)
      setCashReceived(null)
      setGatewayTxnId('')
      setNote('')
    }
  }, [open, preview.data])

  const total = useMemo(
    () => lines.reduce((sum, l) => sum + l.unitPrice * l.quantity, 0),
    [lines],
  )

  const bhytEligibleTotal = useMemo(
    () =>
      lines
        .filter((l) => l.serviceType === 'LAB')
        .reduce((sum, l) => sum + l.unitPrice * l.quantity, 0),
    [lines],
  )

  const bhytSuggestedForCurrentTotal = useMemo(() => {
    const d = preview.data
    if (!d?.bhytActive || !d.bhytRate || bhytEligibleTotal <= 0) return 0
    return Math.round((bhytEligibleTotal * d.bhytRate) / 100)
  }, [preview.data, bhytEligibleTotal])

  const payable = Math.max(0, total - insuranceAmount - discountAmount)
  const deductionInvalid = insuranceAmount + discountAmount > total
  const cashChange = cashReceived != null ? cashReceived - payable : null

  const handleAddService = () => {
    if (!pickServiceId || !preview.data) return
    const svc = preview.data.activeServices.find((s) => s.id === pickServiceId)
    if (!svc) return
    setLines((prev) => {
      const idx = prev.findIndex((l) => l.serviceId === svc.id)
      if (idx >= 0) {
        return prev.map((l, i) => (i === idx ? { ...l, quantity: Math.min(99, l.quantity + 1) } : l))
      }
      return [
        ...prev,
        {
          serviceId: svc.id,
          serviceName: svc.name,
          serviceType: svc.type,
          unitPrice: svc.price,
          quantity: 1,
        },
      ]
    })
    setPickServiceId(undefined)
  }

  const checkoutMut = useMutation({
    mutationFn: () =>
      receptionBillingApi.checkout(appointmentId!, {
        items: lines.map((l) => ({ serviceId: l.serviceId, quantity: l.quantity })),
        paymentMethod,
        insuranceAmount,
        discountAmount,
        gatewayTxnId: paymentMethod === 'CASH' ? undefined : gatewayTxnId.trim() || undefined,
        note: note.trim() || undefined,
      }),
    onSuccess: (invoice) => {
      message.success(`Đã xuất hóa đơn ${invoice.invoiceNo} · ${fmtVnd(invoice.payableAmount)}`)
      qc.invalidateQueries({ queryKey: ['reception', 'billing'] })
      onClose()
      onCheckedOut(invoice)
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const d = preview.data

  return (
    <Modal
      title={d ? `Check-out & Thanh toán · ${d.bookingCode}` : 'Check-out & Thanh toán'}
      open={open}
      width={800}
      centered
      destroyOnClose
      onCancel={onClose}
      footer={
        <div className="booking-footer">
          <span className="booking-footer-summary">
            Khách cần trả: <b style={{ color: 'var(--ms-primary)' }}>{fmtVnd(payable)}</b>
          </span>
          <Button onClick={onClose}>Đóng</Button>
          <Button
            type="primary"
            loading={checkoutMut.isPending}
            disabled={!d || lines.length === 0 || deductionInvalid}
            onClick={() => checkoutMut.mutate()}
          >
            Xác nhận thanh toán & Xuất hóa đơn
          </Button>
        </div>
      }
    >
      {preview.isLoading ? (
        <div className="booking-loading"><Spin /></div>
      ) : preview.isError ? (
        <Alert type="error" showIcon message={errorMessage(preview.error)} />
      ) : d ? (
        <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
          <div className="rcp-summary-box">
            <div style={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: 8 }}>
              <div>
                <b>Bệnh nhân:</b> {d.patientName} {d.patientCode ? `(${d.patientCode})` : ''} · {d.phone}
              </div>
              <div>
                {d.bhytNumber ? (
                  <Tag color={d.bhytActive ? 'success' : 'default'} style={{ margin: 0 }}>
                    BHYT: {d.bhytNumber} ({d.bhytRate ?? 0}%{d.bhytActive ? ' · Còn hạn' : ' · Hết hạn'})
                  </Tag>
                ) : (
                  <Tag style={{ margin: 0 }}>Không có BHYT</Tag>
                )}
              </div>
            </div>
            <div>
              <b>Lượt khám:</b> {dayjs(d.visitDate).format('DD/MM/YYYY')}
              {d.workShiftName ? ` · ${d.workShiftName}` : ''}
              {d.queueNumber != null ? ` · STT #${d.queueNumber}` : ''}
              {d.doctorName ? ` · ${d.doctorName}` : ''}
              {d.specialtyName ? ` (${d.specialtyName})` : ''}
              {d.roomName ? ` · ${d.roomName}` : ''}
              {d.designated && <Tag color="blue" style={{ marginLeft: 8 }}>Chỉ định bác sĩ</Tag>}
            </div>
          </div>

          {d.invoices.length > 0 && (
            <div className="rcp-prev-invoices">
              <div style={{ fontWeight: 600, marginBottom: 6, fontSize: 13 }}>
                Hóa đơn đã xuất cho lượt khám này ({d.invoices.length})
              </div>
              <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
                {d.invoices.map((inv) => (
                  <div key={inv.id} className="rcp-prev-invoice-row">
                    <span>
                      <b>{inv.invoiceNo}</b> · {fmtVnd(inv.payableAmount)} ·{' '}
                      <Tag color={inv.status === 'PAID' ? 'success' : 'error'} style={{ margin: 0 }}>
                        {inv.status === 'PAID' ? 'Đã thanh toán' : 'Đã hoàn tiền'}
                      </Tag>
                      {inv.paidAt && (
                        <span style={{ color: 'var(--ms-muted)', marginLeft: 6, fontSize: 12 }}>
                          {dayjs(inv.paidAt).format('HH:mm DD/MM/YYYY')}
                        </span>
                      )}
                    </span>
                    <Button size="small" icon={<PrinterOutlined />} onClick={() => onViewInvoice(inv.id)}>
                      Xem / In
                    </Button>
                  </div>
                ))}
              </div>
            </div>
          )}

          <section>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 8, gap: 8, flexWrap: 'wrap' }}>
              <h3 style={{ margin: 0, fontSize: 15 }}>Bảng kê dịch vụ thu phí (tiền thuốc thu riêng ở Dược)</h3>
              <div style={{ display: 'flex', gap: 6, alignItems: 'center' }}>
                <Select
                  showSearch
                  allowClear
                  optionFilterProp="label"
                  placeholder="Thêm dịch vụ từ bảng giá..."
                  style={{ width: 290 }}
                  value={pickServiceId}
                  onChange={setPickServiceId}
                  options={d.activeServices.map((s) => ({
                    value: s.id,
                    label: `[${SERVICE_TYPE_LABEL[s.type]}] ${s.name} — ${fmtVnd(s.price)}`,
                  }))}
                />
                <Button icon={<PlusOutlined />} disabled={!pickServiceId} onClick={handleAddService}>
                  Thêm
                </Button>
              </div>
            </div>

            {lines.length === 0 ? (
              <Alert
                type="info"
                showIcon
                message="Chưa có dịch vụ chưa thu nào. Bạn có thể chọn thêm dịch vụ từ bảng giá phía trên để lập hóa đơn."
              />
            ) : (
              <table className="ms-invoice-table">
                <thead>
                  <tr>
                    <th>Dịch vụ</th>
                    <th style={{ width: 120 }}>Loại</th>
                    <th style={{ width: 90, textAlign: 'right' }}>SL</th>
                    <th style={{ width: 115, textAlign: 'right' }}>Đơn giá</th>
                    <th style={{ width: 120, textAlign: 'right' }}>Thành tiền</th>
                    <th style={{ width: 44 }}></th>
                  </tr>
                </thead>
                <tbody>
                  {lines.map((line) => (
                    <tr key={line.serviceId}>
                      <td style={{ fontWeight: 500 }}>{line.serviceName}</td>
                      <td><Tag style={{ margin: 0 }}>{SERVICE_TYPE_LABEL[line.serviceType]}</Tag></td>
                      <td style={{ textAlign: 'right' }}>
                        <InputNumber
                          size="small"
                          min={1}
                          max={99}
                          value={line.quantity}
                          style={{ width: 64 }}
                          onChange={(val) =>
                            setLines((prev) =>
                              prev.map((l) => (l.serviceId === line.serviceId ? { ...l, quantity: val ?? 1 } : l)),
                            )
                          }
                        />
                      </td>
                      <td style={{ textAlign: 'right' }}>{fmtVnd(line.unitPrice)}</td>
                      <td style={{ textAlign: 'right', fontWeight: 600 }}>{fmtVnd(line.unitPrice * line.quantity)}</td>
                      <td style={{ textAlign: 'center' }}>
                        <Button
                          size="small"
                          type="text"
                          danger
                          icon={<DeleteOutlined />}
                          onClick={() => setLines((prev) => prev.filter((l) => l.serviceId !== line.serviceId))}
                        />
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </section>

          <div className="rcp-checkout-grid">
            <div className="rcp-checkout-panel">
              <div style={{ fontWeight: 600, marginBottom: 10 }}>Phương thức thanh toán</div>
              <Radio.Group
                value={paymentMethod}
                onChange={(e) => setPaymentMethod(e.target.value)}
                optionType="button"
                buttonStyle="solid"
                style={{ marginBottom: 12, width: '100%' }}
              >
                <Radio.Button value="CASH">Tiền mặt</Radio.Button>
                <Radio.Button value="QR">Chuyển khoản QR</Radio.Button>
                <Radio.Button value="CARD">Thẻ</Radio.Button>
              </Radio.Group>

              {paymentMethod === 'CASH' ? (
                <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                  <div>
                    <div className="rcp-field-label">Tiền khách đưa (VND, tùy chọn)</div>
                    <InputNumber
                      style={{ width: '100%' }}
                      min={0}
                      step={10000}
                      value={cashReceived}
                      onChange={(v) => setCashReceived(v)}
                      formatter={(v) => (v != null ? `${v}`.replace(/\B(?=(\d{3})+(?!\d))/g, ',') : '')}
                      parser={(v) => Number((v ?? '').replace(/,/g, ''))}
                      placeholder="Nhập số tiền khách đưa để tính tiền thối"
                    />
                  </div>
                  {cashChange != null && (
                    <div style={{ fontSize: 13 }}>
                      {cashChange >= 0 ? (
                        <span>Tiền trả lại khách: <b style={{ color: 'var(--ms-primary)' }}>{fmtVnd(cashChange)}</b></span>
                      ) : (
                        <span style={{ color: 'var(--ms-danger)' }}>Còn thiếu: <b>{fmtVnd(Math.abs(cashChange))}</b></span>
                      )}
                    </div>
                  )}
                </div>
              ) : (
                <div>
                  <div className="rcp-field-label">Mã giao dịch ngân hàng / POS (tùy chọn)</div>
                  <Input
                    value={gatewayTxnId}
                    onChange={(e) => setGatewayTxnId(e.target.value)}
                    placeholder="VD: FT26347123456"
                    maxLength={60}
                  />
                </div>
              )}

              <div style={{ marginTop: 10 }}>
                <div className="rcp-field-label">Ghi chú hóa đơn (tùy chọn)</div>
                <Input
                  value={note}
                  onChange={(e) => setNote(e.target.value)}
                  placeholder="Ghi chú thêm nếu cần..."
                  maxLength={500}
                />
              </div>
            </div>

            <div className="rcp-checkout-panel">
              <div style={{ fontWeight: 600, marginBottom: 10 }}>Chi tiết thanh toán</div>
              <div className="rcp-calc-row">
                <span>Tổng tiền dịch vụ</span>
                <b>{fmtVnd(total)}</b>
              </div>
              <div className="rcp-calc-row">
                <span>
                  BHYT chi trả
                  {d.bhytActive && bhytSuggestedForCurrentTotal > 0 && (
                    <Button
                      type="link"
                      size="small"
                      style={{ padding: '0 4px', height: 'auto' }}
                      onClick={() => setInsuranceAmount(bhytSuggestedForCurrentTotal)}
                    >
                      (Gợi ý {d.bhytRate}% CLS)
                    </Button>
                  )}
                  {d.bhytActive && bhytEligibleTotal === 0 && total > 0 && (
                    <span className="rcp-muted" style={{ fontSize: 12, marginLeft: 4 }}>
                      (Không áp dụng cho phí khám)
                    </span>
                  )}
                </span>
                <InputNumber
                  size="small"
                  min={0}
                  max={total}
                  step={1000}
                  value={insuranceAmount}
                  onChange={(v) => setInsuranceAmount(v ?? 0)}
                  style={{ width: 140 }}
                />
              </div>
              <div className="rcp-calc-row">
                <span>Giảm giá / Ưu đãi</span>
                <InputNumber
                  size="small"
                  min={0}
                  max={total}
                  step={1000}
                  value={discountAmount}
                  onChange={(v) => setDiscountAmount(v ?? 0)}
                  style={{ width: 140 }}
                />
              </div>
              {deductionInvalid && (
                <Alert
                  type="error"
                  showIcon
                  style={{ margin: '8px 0' }}
                  message="BHYT + Giảm giá không được vượt quá tổng tiền dịch vụ"
                />
              )}
              <div className="rcp-calc-row is-total">
                <span>Khách cần thanh toán</span>
                <span>{fmtVnd(payable)}</span>
              </div>
            </div>
          </div>
        </div>
      ) : null}
    </Modal>
  )
}
