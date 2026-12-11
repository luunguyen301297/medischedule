import { ArrowDownOutlined, ArrowUpOutlined, EditOutlined, ReloadOutlined, SoundOutlined, VerticalAlignTopOutlined } from '@ant-design/icons'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { App, Button, Empty, Form, Modal, Select, Spin, Tag, Tooltip } from 'antd'
import dayjs from 'dayjs'
import { useMemo, useState } from 'react'
import { errorMessage } from '@/shared/api/http'
import { CHANNEL_LABEL, receptionApi, STATUS_LABEL, type AppointmentStatus } from '../booking/api'
import { receptionDeskApi, type DoctorQueueCard, type QueueItem, type ReorderQueueAction } from './api'

const STATUS_TAG: Record<AppointmentStatus, string> = {
  BOOKED: 'processing',
  CHECKED_IN: 'warning',
  IN_PROGRESS: 'processing',
  DONE: 'success',
  CANCELLED: 'default',
  NO_SHOW: 'error',
}

interface SetQueueTarget {
  card: DoctorQueueCard
  item: QueueItem
  waitingItems: QueueItem[]
}

/**
 * Tab 4: Dashboard điều phối & đổi STT thủ công — hiển thị tổng quan hàng đợi hôm nay theo ca bác sĩ,
 * cho phép Lễ tân đẩy Lên / Xuống / Ưu tiên / Đổi sang STT cụ thể đối với các lượt đang chờ (CHECKED_IN)
 * theo cơ chế Chèn & Dịch chuyển (không cần lý do), đồng thời khóa cứng Đang khám / Đã khám / Vắng mặt.
 */
export default function QueueDispatchTab() {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [workShiftId, setWorkShiftId] = useState<number>()
  const [specialtyId, setSpecialtyId] = useState<number>()
  const [setTarget, setSetTarget] = useState<SetQueueTarget | null>(null)
  const [pendingId, setPendingId] = useState<number | null>(null)
  const [setForm] = Form.useForm<{ targetQueueNumber: number }>()

  const shifts = useQuery({ queryKey: ['reception', 'shifts'], queryFn: receptionApi.shifts, staleTime: 60_000 })
  const specialties = useQuery({ queryKey: ['reception', 'specialties'], queryFn: receptionApi.specialties, staleTime: 60_000 })
  const queue = useQuery({
    queryKey: ['reception', 'queue', workShiftId, specialtyId],
    queryFn: () => receptionDeskApi.queue(workShiftId, specialtyId),
    refetchInterval: 15_000,
    refetchIntervalInBackground: false,
  })

  const reorderMut = useMutation({
    mutationFn: ({ id, action, targetQueueNumber }: { id: number; action: ReorderQueueAction; targetQueueNumber?: number }) =>
      receptionDeskApi.reorderQueue(id, { action, targetQueueNumber }),
    onMutate: ({ id }) => setPendingId(id),
    onSuccess: (updated) => {
      message.success(`Đã cập nhật STT của ${updated.patientName} thành #${updated.queueNumber ?? '—'} và gửi thông báo`)
      setSetTarget(null)
      qc.invalidateQueries({ queryKey: ['reception'] })
    },
    onError: (e) => message.error(errorMessage(e)),
    onSettled: () => setPendingId(null),
  })

  const summary = useMemo(() => {
    const cards = queue.data ?? []
    let waiting = 0
    let inProgress = 0
    let done = 0
    let waitWarn = 0
    for (const c of cards) {
      waiting += c.waitingCount
      inProgress += c.inProgressCount
      done += c.doneCount
      for (const item of c.items) {
        if (item.status === 'CHECKED_IN' && item.waitWarning) {
          waitWarn += 1
        }
      }
    }
    return { shiftsCount: cards.length, waiting, inProgress, done, waitWarn }
  }, [queue.data])

  const openSetModal = (card: DoctorQueueCard, item: QueueItem, waitingItems: QueueItem[]) => {
    setForm.resetFields()
    setSetTarget({ card, item, waitingItems })
  }

  return (
    <div>
      <div className="rcp-dispatch-kpi" aria-label="Tổng quan hàng đợi hôm nay">
        <div className="rcp-kpi-card">
          <span className="rcp-kpi-label">Đang chờ khám</span>
          <strong className="rcp-kpi-value">{summary.waiting}</strong>
          <span className="rcp-kpi-sub">{summary.shiftsCount} ca trực đang mở</span>
        </div>
        <div className="rcp-kpi-card">
          <span className="rcp-kpi-label">Đang khám</span>
          <strong className="rcp-kpi-value">{summary.inProgress}</strong>
          <span className="rcp-kpi-sub">Khóa cố định STT</span>
        </div>
        <div className="rcp-kpi-card">
          <span className="rcp-kpi-label">Đã hoàn tất</span>
          <strong className="rcp-kpi-value">{summary.done}</strong>
          <span className="rcp-kpi-sub">Trong bộ lọc hiện tại</span>
        </div>
        <div className={summary.waitWarn > 0 ? 'rcp-kpi-card is-warn' : 'rcp-kpi-card'}>
          <span className="rcp-kpi-label">Chờ quá lâu</span>
          <strong className="rcp-kpi-value">{summary.waitWarn}</strong>
          <span className="rcp-kpi-sub">{summary.waitWarn > 0 ? 'Cần cân nhắc ưu tiên' : 'Chưa có cảnh báo'}</span>
        </div>
      </div>

      <div className="admin-toolbar">
        <Select
          id="rcp-dispatch-shift"
          allowClear
          placeholder="Tất cả buổi hôm nay"
          style={{ width: 190 }}
          value={workShiftId}
          onChange={setWorkShiftId}
          options={shifts.data?.map((s) => ({ value: s.id, label: `${s.name} (${s.startTime.slice(0, 5)}–${s.endTime.slice(0, 5)})` }))}
        />
        <Select
          id="rcp-dispatch-specialty"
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
          {queue.data.map((card) => {
            const waitingItems = card.items.filter((i) => i.status === 'CHECKED_IN' && i.queueNumber != null)
            const canReorderShift = waitingItems.length >= 2

            return (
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
                    {card.items.map((item) => {
                      const isWaiting = item.status === 'CHECKED_IN' && item.queueNumber != null
                      const waitIndex = isWaiting ? waitingItems.findIndex((w) => w.appointmentId === item.appointmentId) : -1
                      const isFirst = waitIndex === 0
                      const isLast = waitIndex === waitingItems.length - 1
                      const prevIsCalling = waitIndex > 0 && waitingItems[waitIndex - 1].callCount > 0
                      const anyAboveIsCalling = waitIndex > 0 && waitingItems.slice(0, waitIndex).some((w) => w.callCount > 0)
                      const selfIsCalling = item.callCount > 0
                      const isRowBusy = reorderMut.isPending && pendingId === item.appointmentId

                      return (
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
                            {isWaiting && (
                              <div className="rcp-dispatch-actions">
                                <Tooltip title={prevIsCalling ? 'Ca liền trước đang được bác sĩ gọi loa' : 'Đẩy lên 1 bậc'}>
                                  <Button
                                    size="small"
                                    icon={<ArrowUpOutlined />}
                                    disabled={!canReorderShift || isFirst || prevIsCalling || reorderMut.isPending}
                                    loading={isRowBusy}
                                    onClick={() => reorderMut.mutate({ id: item.appointmentId, action: 'UP' })}
                                    aria-label={`Đẩy lên 1 bậc cho ${item.patientName}`}
                                  >
                                    Lên
                                  </Button>
                                </Tooltip>
                                <Tooltip title={selfIsCalling ? 'Ca đang được bác sĩ gọi loa, không thể đẩy lùi' : 'Đẩy xuống 1 bậc'}>
                                  <Button
                                    size="small"
                                    icon={<ArrowDownOutlined />}
                                    disabled={!canReorderShift || isLast || selfIsCalling || reorderMut.isPending}
                                    loading={isRowBusy}
                                    onClick={() => reorderMut.mutate({ id: item.appointmentId, action: 'DOWN' })}
                                    aria-label={`Đẩy xuống 1 bậc cho ${item.patientName}`}
                                  >
                                    Xuống
                                  </Button>
                                </Tooltip>
                                <Tooltip title={anyAboveIsCalling ? 'Phía trước có ca đang được bác sĩ gọi loa' : 'Đôn lên đầu hàng đợi chờ'}>
                                  <Button
                                    size="small"
                                    type="primary"
                                    ghost
                                    icon={<VerticalAlignTopOutlined />}
                                    disabled={!canReorderShift || isFirst || anyAboveIsCalling || reorderMut.isPending}
                                    loading={isRowBusy}
                                    onClick={() => reorderMut.mutate({ id: item.appointmentId, action: 'TOP' })}
                                    aria-label={`Ưu tiên lên đầu cho ${item.patientName}`}
                                  >
                                    Ưu tiên
                                  </Button>
                                </Tooltip>
                                <Tooltip title="Chèn sang STT cụ thể">
                                  <Button
                                    size="small"
                                    icon={<EditOutlined />}
                                    disabled={!canReorderShift || reorderMut.isPending}
                                    onClick={() => openSetModal(card, item, waitingItems)}
                                    aria-label={`Đổi STT cho ${item.patientName}`}
                                  >
                                    Đổi STT
                                  </Button>
                                </Tooltip>
                              </div>
                            )}
                          </div>
                        </li>
                      )
                    })}
                  </ul>
                )}
              </section>
            )
          })}
        </div>
      )}

      <Modal
        title={setTarget ? `Đổi STT · ${setTarget.item.patientName} (hiện tại #${setTarget.item.queueNumber})` : ''}
        open={!!setTarget}
        okText="Xác nhận đổi STT"
        okButtonProps={{ loading: reorderMut.isPending }}
        cancelText="Đóng"
        onCancel={() => setSetTarget(null)}
        onOk={() => setForm.submit()}
        destroyOnClose
      >
        {setTarget && (
          <>
            <div className="rcp-summary-box">
              <div><b>Bác sĩ:</b> {setTarget.card.doctorName}{setTarget.card.roomName ? ` · Phòng ${setTarget.card.roomName}` : ''}</div>
              <div>Các bệnh nhân đang chờ nằm giữa vị trí cũ và vị trí mới sẽ tự động dịch chuyển STT và nhận thông báo.</div>
            </div>
            <Form
              form={setForm}
              layout="vertical"
              onFinish={(v) =>
                reorderMut.mutate({
                  id: setTarget.item.appointmentId,
                  action: 'SET',
                  targetQueueNumber: v.targetQueueNumber,
                })
              }
            >
              <Form.Item
                name="targetQueueNumber"
                label="Chọn STT mới muốn chèn vào"
                rules={[{ required: true, message: 'Chọn số thứ tự mới' }]}
              >
                <Select
                  id="rcp-dispatch-target-stt"
                  placeholder="Chọn STT đang chờ trong ca"
                  options={setTarget.waitingItems
                    .filter((w) => {
                      if (w.queueNumber == null || w.queueNumber === setTarget.item.queueNumber) return false
                      const curQ = setTarget.item.queueNumber!
                      // Nếu chính ca đang chọn đang được gọi loa thì không được lùi xuống STT lớn hơn
                      if (setTarget.item.callCount > 0 && w.queueNumber > curQ) return false
                      // Nếu chèn lên trước (w.queueNumber < curQ), không được đẩy lùi bất kỳ ca nào đang gọi loa ở khoảng [w.queueNumber, curQ)
                      if (w.queueNumber < curQ) {
                        const pushesCalling = setTarget.waitingItems.some(
                          (x) => x.queueNumber != null && x.queueNumber >= w.queueNumber! && x.queueNumber < curQ && x.callCount > 0,
                        )
                        if (pushesCalling) return false
                      }
                      return true
                    })
                    .map((w) => ({
                      value: w.queueNumber!,
                      label: `STT #${w.queueNumber} — đang là ${w.patientName} (${w.patientCode})`,
                    }))}
                />
              </Form.Item>
            </Form>
          </>
        )}
      </Modal>
    </div>
  )
}
