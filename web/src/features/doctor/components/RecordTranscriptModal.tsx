import { FileSearchOutlined, PrinterOutlined } from '@ant-design/icons'
import { App, Button, Modal, Space, Table, Tag } from 'antd'
import dayjs from 'dayjs'
import { errorMessage } from '@/shared/api/http'
import { openDoctorLabFile, type DoctorSignedRecord } from '../api'

interface Props {
  record: DoctorSignedRecord | null
  title?: string
  printable?: boolean
  onClose: () => void
}

const fmtDate = (d?: string | null) => (d ? dayjs(d).format('DD/MM/YYYY') : '—')
const fmtDateTime = (d?: string | null) => (d ? dayjs(d).format('DD/MM/YYYY HH:mm') : '—')

export default function RecordTranscriptModal({ record, title, printable, onClose }: Props) {
  const { message } = App.useApp()

  return (
    <Modal
      open={record != null}
      title={title ?? 'Bản trích sao bệnh án ngoại trú'}
      onCancel={onClose}
      width={840}
      footer={
        <Space>
          <Button onClick={onClose}>Đóng</Button>
          {printable && (
            <Button type="primary" icon={<PrinterOutlined />} onClick={() => window.print()}>
              In / Lưu PDF trích sao
            </Button>
          )}
        </Space>
      }
    >
      {record && (
        <div className="doc-transcript doc-printable">
          <div className="doc-transcript-head">
            <div className="doc-muted">PHÒNG KHÁM ĐA KHOA MEDISCHEDULE</div>
            <h2>TRÍCH SAO HỒ SƠ BỆNH ÁN NGOẠI TRÚ</h2>
            <div className="doc-muted">
              Mã lịch khám: <b>{record.visit.bookingCode}</b> · Ngày khám: <b>{fmtDate(record.visit.visitDate)}</b>
            </div>
          </div>

          <dl className="doc-kv">
            <div><dt>Họ và tên bệnh nhân</dt><dd>{record.patient.fullName} ({record.patient.patientCode})</dd></div>
            <div><dt>Ngày sinh / Giới tính</dt><dd>{fmtDate(record.patient.dateOfBirth)} · {record.patient.gender ?? '—'}</dd></div>
            <div><dt>Số điện thoại / CCCD</dt><dd>{record.patient.phone} {record.patient.nationalId ? `· ${record.patient.nationalId}` : ''}</dd></div>
            <div><dt>Thẻ BHYT</dt><dd>{record.patient.bhytNumber ? `${record.patient.bhytNumber} (${record.patient.bhytRate ?? '—'}%)` : 'Không có'}</dd></div>
            <div><dt>Ghi chú dị ứng</dt><dd>{record.patient.allergyNote || 'Không ghi nhận'}</dd></div>
            <div><dt>Chuyên khoa / Phòng</dt><dd>{record.visit.specialtyName ?? '—'} · {record.visit.roomName ?? '—'}</dd></div>
          </dl>

          <div className="doc-transcript-sec">
            <h3>1. Lâm sàng & Sinh hiệu</h3>
            <p style={{ margin: '0 0 6px' }}>
              <b>Sinh hiệu:</b>{' '}
              {[
                record.vitals.bp && `HA ${record.vitals.bp} mmHg`,
                record.vitals.pulse && `Mạch ${record.vitals.pulse} l/p`,
                record.vitals.temp && `Nhiệt độ ${record.vitals.temp} °C`,
                record.vitals.spo2 && `SpO2 ${record.vitals.spo2}%`,
                record.vitals.weight && `Cân nặng ${record.vitals.weight} kg`,
              ].filter(Boolean).join(' · ') || 'Không ghi nhận'}
            </p>
            <p style={{ margin: '0 0 6px' }}><b>Triệu chứng:</b> {record.symptoms || '—'}</p>
            <p style={{ margin: '0 0 6px' }}><b>Tiền sử bệnh:</b> {record.medicalHistory || '—'}</p>
            <p style={{ margin: '0 0 6px' }}>
              <b>Chẩn đoán xác định:</b> <Tag color="cyan">{record.icd10Code}</Tag> {record.diagnosis}
            </p>
            <p style={{ margin: '0 0 6px' }}><b>Lời dặn bác sĩ:</b> {record.advice || '—'}</p>
            <p style={{ margin: 0 }}><b>Hẹn tái khám:</b> {fmtDate(record.followUpDate)}</p>
          </div>

          <div className="doc-transcript-sec">
            <h3>2. Kết quả Cận lâm sàng</h3>
            {record.labOrders.length === 0 ? (
              <div className="doc-muted">Không có chỉ định cận lâm sàng</div>
            ) : (
              record.labOrders.map((lo) => (
                <div key={lo.id} style={{ marginBottom: 10 }}>
                  <Space wrap>
                    <b>{lo.serviceName}</b>
                    <Tag color={lo.status === 'DONE' ? 'success' : 'processing'}>
                      {lo.status === 'DONE' ? 'Đã có kết quả' : 'Đang chờ'}
                    </Tag>
                    {lo.hasFile && (
                      <Button
                        size="small"
                        type="link"
                        icon={<FileSearchOutlined />}
                        onClick={() => openDoctorLabFile(lo.id).catch((e) => message.error(errorMessage(e)))}
                      >
                        Xem tệp kết quả
                      </Button>
                    )}
                  </Space>
                  {lo.resultText && <div style={{ marginTop: 4 }}>Kết luận: {lo.resultText}</div>}
                  {lo.values.length > 0 && (
                    <Table
                      size="small"
                      pagination={false}
                      rowKey={(v, idx) => `${v.code}-${idx}`}
                      style={{ marginTop: 6 }}
                      dataSource={lo.values}
                      columns={[
                        { title: 'Chỉ số', dataIndex: 'code' },
                        { title: 'Kết quả', render: (_, v) => `${v.value}${v.unit ? ` ${v.unit}` : ''}` },
                        { title: 'Tham chiếu', render: (_, v) => [v.refLow, v.refHigh].filter(Boolean).join(' – ') || '—' },
                        {
                          title: 'Đánh giá',
                          render: (_, v) =>
                            v.flag === 'HIGH' ? <Tag color="error">Cao</Tag> : v.flag === 'LOW' ? <Tag color="warning">Thấp</Tag> : '—',
                        },
                      ]}
                    />
                  )}
                </div>
              ))
            )}
          </div>

          <div className="doc-transcript-sec">
            <h3>3. Đơn thuốc đã kê</h3>
            {!record.prescription ? (
              <div className="doc-muted">Không kê đơn thuốc</div>
            ) : (
              <>
                <div style={{ marginBottom: 8 }}>
                  Mã đơn liên thông: <b>{record.prescription.nationalRxCode ?? '—'}</b> · Trạng thái:{' '}
                  <Tag color="success">{record.prescription.status === 'DISPENSED' ? 'Đã cấp phát' : 'Đã ký'}</Tag>
                </div>
                <Table
                  size="small"
                  pagination={false}
                  rowKey={(i, idx) => `${i.drugName}-${idx}`}
                  dataSource={record.prescription.items}
                  columns={[
                    { title: 'Tên thuốc', render: (_, i) => <>{i.drugName} ({i.activeIngredient}){i.substituted && <Tag style={{ marginLeft: 6 }}>Đã duyệt thay thế</Tag>}</> },
                    { title: 'Số lượng', render: (_, i) => `${i.quantity} ${i.unit}` },
                    { title: 'Liều dùng', render: (_, i) => <>{i.dosage}{i.intakeText && <div>{i.intakeText}</div>}</> },
                    { title: 'Số ngày', render: (_, i) => `${i.days} ngày` },
                  ]}
                />
              </>
            )}
          </div>

          <div className="doc-transcript-sec" style={{ display: 'flex', justifyContent: 'space-between' }}>
            <span className="doc-muted">Thời điểm ký bệnh án: {fmtDateTime(record.signedAt)}</span>
            <span><b>Bác sĩ khám & ký:</b> {record.visit.doctorName ?? '—'}</span>
          </div>
        </div>
      )}
    </Modal>
  )
}
