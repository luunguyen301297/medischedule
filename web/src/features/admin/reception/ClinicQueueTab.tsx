import { PrinterOutlined, ReloadOutlined, SoundOutlined, SwapOutlined, UserAddOutlined } from '@ant-design/icons'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { App, Button, Empty, Form, Input, Modal, Select, Spin, Tag } from 'antd'
import dayjs from 'dayjs'
import { useState } from 'react'
import { errorMessage } from '@/shared/api/http'
import { CHANNEL_LABEL, receptionApi, STATUS_LABEL, type AppointmentStatus } from '../booking/api'
import { receptionDeskApi, type DoctorQueueCard, type QueueItem } from './api'
import PatientQuickModal from './PatientQuickModal'
import QueueTicketModal, { ticketFromAppointment, ticketFromQueueItem, type QueueTicketData } from './QueueTicketModal'
import ReassignDoctorDialog from './ReassignDoctorDialog'
import WalkInDialog, { type WalkInPrefill } from './WalkInDialog'

const STATUS_TAG: Record<AppointmentStatus, string> = {
  BOOKED: 'processing',
  CHECKED_IN: 'warning',
  IN_PROGRESS: 'processing',
  DONE: 'success',
  CANCELLED: 'default',
  NO_SHOW: 'error',
}

/**
 * Tab 2: Hàng đợi phòng khám hôm nay — hiển thị STT theo từng ca bác sĩ/phòng, cảnh báo chờ quá lâu (tính tại server),
 * chỉ xem đối với Đang khám / Đã khám (AC-18), hỗ trợ Đổi bác sĩ và Hủy khi khách xin về cho người đang chờ (AC-15..20).
 */
export default function ClinicQueueTab() {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [workShiftId, setWorkShiftId] = useState<number>()
  const [specialtyId, setSpecialtyId] = useState<number>()
  const [reassignTarget, setReassignTarget] = useState<{ card: DoctorQueueCard; item: QueueItem } | null>(null)
  const [editingPatientId, setEditingPatientId] = useState<number | null>(null)
  const [leaving, setLeaving] = useState<QueueItem | null>(null)
  const [ticket, setTicket] = useState<QueueTicketData | null>(null)
  const [reAdmit, setReAdmit] = useState<WalkInPrefill | null>(null)
  const [leaveForm] = Form.useForm<{ reason: string }>()

  const shifts = useQuery({ queryKey: ['reception', 'shifts'], queryFn: receptionApi.shifts, staleTime: 60_000 })
  const specialties = useQuery({ queryKey: ['reception', 'specialties'], queryFn: receptionApi.specialties, staleTime: 60_000 })
  const queue = useQuery({
    queryKey: ['reception', 'queue', workShiftId, specialtyId],
    queryFn: () => receptionDeskApi.queue(workShiftId, specialtyId),
    refetchInterval: 15_000,
    refetchIntervalInBackground: false,
  })

  const cancelMut = useMutation({
    mutationFn: ({ id, reason }: { id: number; reason: string }) => receptionApi.cancel(id, reason),
    onSuccess: (a) => {
      message.success(`Đã hủy lượt khám của ${a.patientName} ra khỏi hàng đợi`)
      setLeaving(null)
      qc.invalidateQueries({ queryKey: ['reception'] })
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  return (
    <div>
      <div className="admin-toolbar">
        <Select
          id="rcp-queue-shift"
          allowClear
          placeholder="Tất cả buổi hôm nay"
          style={{ width: 190 }}
          value={workShiftId}
          onChange={setWorkShiftId}
          options={shifts.data?.map((s) => ({ value: s.id, label: `${s.name} (${s.startTime.slice(0, 5)}–${s.endTime.slice(0, 5)})` }))}
        />
        <Select
          id="rcp-queue-specialty"
          allowClear
          showSearch
          optionFilterProp="label"
          placeholder="Tất cả chuyên khoa"
          style={{ width: 210 }}
          value={specialtyId}
          onChange={setSpecialtyId}
          options={specialties.data?.map((s) => ({ value: s.id, label: s.name }))}
        />
        <Button icon={<ReloadOutlined />} onClick={() => queue.refetch()} loading={queue.isFetching}>
          Làm mới hàng đợi
        </Button>
      </div>

      {queue.isLoading ? (
        <div className="booking-loading"><Spin /></div>
      ) : queue.isError ? (
        <Empty description={errorMessage(queue.error)} />
      ) : !queue.data?.length ? (
        <Empty description="Chưa có ca trực hoặc bệnh nhân nào trong hàng đợi hôm nay" />
      ) : (
        <div className="rcp-queue-grid">
          {queue.data.map((card) => (
            <section key={`${card.workShiftId}-${card.doctorUserId}`} className="rcp-queue-card">
              <header className="rcp-queue-head">
                <div>
                  <div className="rcp-queue-title">
                    {card.doctorName}
                    {card.roomName ? ` · Phòng ${card.roomName}` : ''}
                  </div>
                  <div className="rcp-queue-meta">
                    {[card.specialtyName, card.workShiftName && `${card.workShiftName} (${card.workShiftStart}–${card.workShiftEnd})`]
                      .filter(Boolean)
                      .join(' · ')}
                  </div>
                </div>
                <div className="rcp-queue-stats">
                  <Tag color="warning">Chờ: {card.waitingCount}</Tag>
                  <Tag color="processing">Đang khám: {card.inProgressCount}</Tag>
                  <Tag color="success">Đã khám: {card.doneCount}</Tag>
                  {card.noShowCount > 0 && <Tag color="error">Vắng mặt: {card.noShowCount}</Tag>}
                </div>
              </header>

              {card.items.length === 0 ? (
                <div className="rcp-queue-empty">Phòng khám hiện chưa có bệnh nhân check-in</div>
              ) : (
                <ul className="rcp-queue-list">
                  {card.items.map((item) => (
                    <li key={item.appointmentId} className="rcp-queue-row">
                      <div className="rcp-queue-left">
                        <span className="rcp-stt">#{item.queueNumber ?? '—'}</span>
                        <div className="rcp-queue-info">
                          <div className="rcp-patient-head">
                            <b>{item.patientName}</b>
                            <span className="appt-sub">({item.patientCode})</span>
                            {item.allergyNote && (
                              <Tag color="error" className="rcp-allergy-tag">
                                Dị ứng: {item.allergyNote}
                              </Tag>
                            )}
                          </div>
                          <div className="rcp-queue-sub">
                            <span>{CHANNEL_LABEL[item.channel]}{item.designated ? ' · Chỉ định' : ''}</span>
                            {item.checkedInAt && <span>· Check-in {dayjs(item.checkedInAt).format('HH:mm')}</span>}
                            {item.status === 'CHECKED_IN' && item.callCount > 0 && (
                              <Tag color="cyan" icon={<SoundOutlined />}>
                                Đang gọi ({item.callCount}/3)
                              </Tag>
                            )}
                            {item.status === 'NO_SHOW' && item.callCount > 0 && (
                              <span>· Đã gọi {item.callCount} lần</span>
                            )}
                            {item.status === 'CHECKED_IN' && (
                              item.waitWarning ? (
                                <Tag color="error">Chờ lâu: {item.waitedMinutes} phút</Tag>
                              ) : (
                                <span>· Đã chờ {item.waitedMinutes} phút</span>
                              )
                            )}
                          </div>
                          {item.symptoms && <div className="appt-sub rcp-symptoms">Triệu chứng: {item.symptoms}</div>}
                        </div>
                      </div>

                      <div className="rcp-queue-right">
                        <Tag color={STATUS_TAG[item.status]}>{STATUS_LABEL[item.status]}</Tag>
                        {(item.queueNumber != null || item.status === 'CHECKED_IN' || item.status === 'NO_SHOW') && (
                          <div className="rcp-queue-actions">
                            {item.queueNumber != null && item.status !== 'NO_SHOW' && (
                              <Button
                                size="small"
                                icon={<PrinterOutlined />}
                                onClick={() => setTicket(ticketFromQueueItem(card, item))}
                                aria-label={`In STT cho ${item.patientName}`}
                              >
                                In STT
                              </Button>
                            )}
                            {item.status === 'NO_SHOW' && (
                              <Button
                                size="small"
                                type="primary"
                                ghost
                                icon={<UserAddOutlined />}
                                onClick={() =>
                                  setReAdmit({
                                    workShiftId: card.workShiftId,
                                    specialtyId: card.specialtyId,
                                    doctorUserId: card.doctorUserId,
                                    phone: item.phone,
                                    patientId: item.patientId,
                                    symptoms: item.symptoms,
                                  })
                                }
                                aria-label={`Tiếp nhận lại ${item.patientName}`}
                              >
                                Nhận lại
                              </Button>
                            )}
                            {item.status === 'CHECKED_IN' && (
                              <>
                                <Button
                                  size="small"
                                  icon={<SwapOutlined />}
                                  onClick={() => setReassignTarget({ card, item })}
                                  aria-label={`Đổi bác sĩ cho ${item.patientName}`}
                                >
                                  Đổi BS
                                </Button>
                                <Button
                                  size="small"
                                  onClick={() => setEditingPatientId(item.patientId)}
                                  aria-label={`Hồ sơ ${item.patientName}`}
                                >
                                  Hồ sơ
                                </Button>
                                <Button
                                  size="small"
                                  danger
                                  onClick={() => {
                                    leaveForm.resetFields()
                                    setLeaving(item)
                                  }}
                                  aria-label={`Hủy khám ${item.patientName}`}
                                >
                                  Hủy khám
                                </Button>
                              </>
                            )}
                          </div>
                        )}
                      </div>
                    </li>
                  ))}
                </ul>
              )}
            </section>
          ))}
        </div>
      )}

      <ReassignDoctorDialog target={reassignTarget} onClose={() => setReassignTarget(null)} />
      <PatientQuickModal patientId={editingPatientId} onClose={() => setEditingPatientId(null)} />
      <QueueTicketModal ticket={ticket} onClose={() => setTicket(null)} />
      <WalkInDialog
        open={!!reAdmit}
        initial={reAdmit}
        onClose={() => setReAdmit(null)}
        onCreated={(a) => setTicket(ticketFromAppointment(a))}
      />

      <Modal
        title={leaving ? `Hủy lượt khám · ${leaving.patientName} (STT #${leaving.queueNumber ?? '—'})` : ''}
        open={!!leaving}
        okText="Xác nhận hủy khám"
        okButtonProps={{ danger: true, loading: cancelMut.isPending }}
        cancelText="Đóng"
        onCancel={() => setLeaving(null)}
        onOk={() => leaveForm.submit()}
        destroyOnClose
      >
        <Form
          form={leaveForm}
          layout="vertical"
          onFinish={(v) => leaving && cancelMut.mutate({ id: leaving.appointmentId, reason: v.reason.trim() })}
        >
          <Form.Item
            name="reason"
            label="Lý do hủy lượt khám"
            rules={[
              { required: true, whitespace: true, message: 'Nhập lý do' },
              { max: 255, message: 'Tối đa 255 ký tự' },
            ]}
          >
            <Input.TextArea id="rcp-leave-reason" rows={3} maxLength={255} placeholder="Ví dụ: Bệnh nhân có việc đột xuất, không tiếp tục chờ khám..." />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  )
}
