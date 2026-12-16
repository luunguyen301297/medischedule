import { CheckCircleOutlined, CloseCircleOutlined, ReloadOutlined, SwapOutlined } from '@ant-design/icons'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Alert, App, Button, Checkbox, Empty, Form, Input, Modal, Radio, Select, Space, Spin, Table, Tag } from 'antd'
import dayjs from 'dayjs'
import { useState } from 'react'
import { errorCode, errorMessage } from '@/shared/api/http'
import { receptionApi, type AppointmentRow } from '../booking/api'
import { receptionDeskApi, type ShiftUnavailableAlert } from './api'

const hm = (t: string | null | undefined) => (t ? t.slice(0, 5) : '')

/**
 * Tab 4 màn Lễ tân (/admin/reception): Điều phối ca Bác sĩ báo bận đột xuất (D4 -> R3).
 * Lễ tân xem các lịch hẹn bị ảnh hưởng, chuyển sang bác sĩ khác cùng buổi hoặc hủy/dời lịch sau khi liên hệ khách,
 * rồi đánh dấu Đã điều phối (HANDLED).
 */
export default function DoctorUnavailableTab() {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [statusFilter, setStatusFilter] = useState<string>('PENDING')
  const [selectedAlert, setSelectedAlert] = useState<ShiftUnavailableAlert | null>(null)
  const [reassignApt, setReassignApt] = useState<AppointmentRow | null>(null)
  const [cancelApt, setCancelApt] = useState<AppointmentRow | null>(null)
  const [cancelReason, setCancelReason] = useState('Bác sĩ báo bận đột xuất, bệnh nhân hẹn đặt lại ngày khác')
  const [handleNote, setHandleNote] = useState('')
  const [forceHandle, setForceHandle] = useState(false)
  const [reassignForm] = Form.useForm<{ doctorUserId: number; startTime?: string }>()

  const targetDoctorId = Form.useWatch('doctorUserId', reassignForm)

  const alertsQuery = useQuery({
    queryKey: ['reception', 'shift-alerts', statusFilter],
    queryFn: () => receptionDeskApi.shiftAlerts(statusFilter || undefined),
  })

  const affectedQuery = useQuery({
    queryKey: ['reception', 'shift-alert-appointments', selectedAlert?.id],
    queryFn: () => receptionDeskApi.shiftAlertAppointments(selectedAlert!.id),
    enabled: !!selectedAlert,
  })

  const doctorsQuery = useQuery({
    queryKey: ['reception', 'shift-doctors', selectedAlert?.workDate, selectedAlert?.workShiftId],
    queryFn: () =>
      receptionDeskApi.shiftDoctors(selectedAlert!.workShiftId!, undefined, selectedAlert!.workDate),
    enabled: !!reassignApt && !!selectedAlert?.workShiftId,
  })

  const slotsQuery = useQuery({
    queryKey: ['reception', 'r3-slots', selectedAlert?.workDate, selectedAlert?.workShiftId, targetDoctorId],
    queryFn: () =>
      receptionApi.slots(selectedAlert!.workDate, selectedAlert!.workShiftId!, targetDoctorId!, true),
    enabled:
      !!reassignApt &&
      reassignApt.channel !== 'WALK_IN' &&
      !!selectedAlert?.workShiftId &&
      !!targetDoctorId,
    retry: false,
  })

  const refreshAll = () => {
    qc.invalidateQueries({ queryKey: ['reception'] })
    qc.invalidateQueries({ queryKey: ['admin', 'work-schedule'] })
    qc.invalidateQueries({ queryKey: ['admin', 'shift-requests'] })
  }

  const reassignMut = useMutation({
    mutationFn: (v: { doctorUserId: number; startTime?: string }) =>
      receptionDeskApi.reassignBookedOrCheckedIn(reassignApt!.id, {
        doctorUserId: v.doctorUserId,
        startTime: reassignApt!.channel !== 'WALK_IN' && v.startTime ? hm(v.startTime) : undefined,
      }),
    onSuccess: (updated) => {
      message.success(`Đã chuyển lịch hẹn của ${updated.patientName} sang ${updated.doctorName ?? 'bác sĩ mới'}`)
      setReassignApt(null)
      reassignForm.resetFields()
      refreshAll()
    },
    onError: (e) => {
      message.error(errorMessage(e))
      if (errorCode(e) === 'SLOT_TAKEN' || errorCode(e) === 'SLOT_INVALID') {
        slotsQuery.refetch()
      }
    },
  })

  const cancelMut = useMutation({
    mutationFn: () => receptionApi.cancel(cancelApt!.id, cancelReason.trim()),
    onSuccess: () => {
      message.success('Đã hủy lịch hẹn sau khi liên hệ bệnh nhân')
      setCancelApt(null)
      refreshAll()
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const handleAlertMut = useMutation({
    mutationFn: () =>
      receptionDeskApi.handleShiftAlert(selectedAlert!.id, {
        force: forceHandle,
        note: handleNote.trim() || undefined,
      }),
    onSuccess: () => {
      message.success('Đã hoàn tất điều phối ca báo bận (R3) và gỡ bác sĩ khỏi buổi trực')
      setSelectedAlert(null)
      setHandleNote('')
      setForceHandle(false)
      refreshAll()
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const affectedRows = affectedQuery.data ?? []

  return (
    <div style={{ display: 'grid', gap: 14 }}>
      <div className="admin-toolbar">
        <Select
          value={statusFilter}
          onChange={setStatusFilter}
          style={{ width: 220 }}
          options={[
            { value: 'PENDING', label: 'Chờ điều phối (PENDING)' },
            { value: 'HANDLED', label: 'Đã điều phối (HANDLED)' },
            { value: '', label: 'Tất cả trạng thái' },
          ]}
        />
        <Button icon={<ReloadOutlined />} onClick={() => alertsQuery.refetch()}>
          Tải lại
        </Button>
      </div>

      {alertsQuery.isLoading ? (
        <Spin />
      ) : !(alertsQuery.data ?? []).length ? (
        <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Không có cảnh báo bác sĩ báo bận nào cần điều phối" />
      ) : (
        <Table<ShiftUnavailableAlert>
          rowKey="id"
          size="small"
          dataSource={alertsQuery.data ?? []}
          pagination={{ pageSize: 10, hideOnSinglePage: true }}
          columns={[
            {
              title: 'Bác sĩ báo bận',
              key: 'doc',
              width: 220,
              render: (_, r) => (
                <div>
                  <b>{r.doctorName}</b>
                  <div style={{ fontSize: 12, color: 'var(--ms-ink-soft)' }}>
                    {r.specialtyName ?? '—'} {r.roomName ? `· Phòng ${r.roomName}` : ''}
                  </div>
                </div>
              ),
            },
            {
              title: 'Buổi trực bị ảnh hưởng',
              key: 'shift',
              width: 210,
              render: (_, r) => (
                <div>
                  <b>{dayjs(r.workDate).format('DD/MM/YYYY')}</b> · {r.workShiftName ?? '—'}
                  <div style={{ fontSize: 12, color: 'var(--ms-ink-soft)' }}>
                    {hm(r.workShiftStart)}–{hm(r.workShiftEnd)}
                  </div>
                </div>
              ),
            },
            { title: 'Lý do báo bận', dataIndex: 'reason' },
            {
              title: 'Lịch hẹn tồn đọng',
              dataIndex: 'affectedAppointments',
              width: 150,
              align: 'center',
              render: (n: number) =>
                n > 0 ? <Tag color="error">{n} bệnh nhân</Tag> : <Tag color="success">0 bệnh nhân</Tag>,
            },
            {
              title: 'Trạng thái',
              dataIndex: 'status',
              width: 160,
              render: (st: ShiftUnavailableAlert['status'], r) =>
                st === 'PENDING' ? (
                  <Tag color="warning">Chờ điều phối</Tag>
                ) : st === 'HANDLED' ? (
                  <div>
                    <Tag color="cyan">Đã điều phối</Tag>
                    {r.handledByName && (
                      <div style={{ fontSize: 12, color: 'var(--ms-ink-soft)' }}>{r.handledByName}</div>
                    )}
                  </div>
                ) : (
                  <Tag>Bác sĩ đã thu hồi</Tag>
                ),
            },
            {
              title: 'Thao tác',
              key: 'act',
              width: 160,
              render: (_, r) => (
                <Button
                  size="small"
                  type={r.status === 'PENDING' ? 'primary' : 'default'}
                  onClick={() => {
                    setSelectedAlert(r)
                    setHandleNote(r.decisionNote ?? '')
                    setForceHandle(false)
                  }}
                >
                  {r.status === 'PENDING' ? 'Điều phối (R3)' : 'Xem chi tiết'}
                </Button>
              ),
            },
          ]}
        />
      )}

      <Modal
        title={
          selectedAlert
            ? `Điều phối ca Bác sĩ báo bận (R3) · ${selectedAlert.doctorName} (${dayjs(selectedAlert.workDate).format('DD/MM/YYYY')} · ${selectedAlert.workShiftName})`
            : 'Điều phối ca báo bận'
        }
        open={!!selectedAlert}
        width={900}
        onCancel={() => setSelectedAlert(null)}
        footer={
          selectedAlert?.status === 'PENDING' ? (
            <Space>
              <Button onClick={() => setSelectedAlert(null)}>Đóng</Button>
              <Button
                type="primary"
                icon={<CheckCircleOutlined />}
                loading={handleAlertMut.isPending}
                onClick={() => handleAlertMut.mutate()}
              >
                Đánh dấu đã điều phối xong
              </Button>
            </Space>
          ) : (
            <Button onClick={() => setSelectedAlert(null)}>Đóng</Button>
          )
        }
      >
        {selectedAlert && (
          <div style={{ display: 'grid', gap: 14 }}>
            <Alert
              type="warning"
              showIcon
              message={`Lý do báo bận: ${selectedAlert.reason}`}
              description="Hệ thống đã tự động khóa nhận đặt lịch mới cho bác sĩ này ở buổi trên. Vui lòng chuyển các lịch hẹn bên dưới sang bác sĩ khác cùng buổi hoặc liên hệ hủy/dời lịch cho bệnh nhân."
            />

            <Table<AppointmentRow>
              rowKey="id"
              size="small"
              loading={affectedQuery.isFetching}
              dataSource={affectedRows}
              locale={{ emptyText: 'Không còn lịch hẹn nào tồn đọng trong buổi trực này' }}
              pagination={false}
              columns={[
                { title: 'Mã lịch', dataIndex: 'bookingCode', width: 105 },
                {
                  title: 'Bệnh nhân & SĐT',
                  key: 'pt',
                  render: (_, a) => (
                    <div>
                      <b>{a.patientName}</b> · {a.phone}
                    </div>
                  ),
                },
                {
                  title: 'Giờ / STT',
                  key: 'slot',
                  width: 130,
                  render: (_, a) => (
                    <span>
                      {a.startAt ? dayjs(a.startAt).format('HH:mm') : 'Chưa xếp giờ'}
                      {a.queueNumber ? ` · STT #${a.queueNumber}` : ''}
                    </span>
                  ),
                },
                {
                  title: 'Trạng thái',
                  dataIndex: 'status',
                  width: 120,
                  render: (st: string) => <Tag color={st === 'CHECKED_IN' ? 'processing' : 'default'}>{st}</Tag>,
                },
                ...(selectedAlert.status === 'PENDING'
                  ? [
                      {
                        title: 'Điều phối',
                        key: 'coord',
                        width: 220,
                        render: (_: unknown, a: AppointmentRow) => (
                          <Space size={6}>
                            {(a.status === 'BOOKED' || a.status === 'CHECKED_IN') && (
                              <Button
                                size="small"
                                type="primary"
                                ghost
                                icon={<SwapOutlined />}
                                onClick={() => {
                                  reassignForm.resetFields()
                                  setReassignApt(a)
                                }}
                              >
                                Đổi bác sĩ
                              </Button>
                            )}
                            {a.status === 'IN_PROGRESS' && <Tag color="processing">Đang khám tại phòng</Tag>}
                            {(a.status === 'BOOKED' || a.status === 'CHECKED_IN') && (
                              <Button
                                size="small"
                                danger
                                icon={<CloseCircleOutlined />}
                                onClick={() => setCancelApt(a)}
                              >
                                Hủy lịch
                              </Button>
                            )}
                          </Space>
                        ),
                      },
                    ]
                  : []),
              ]}
            />

            {selectedAlert.status === 'PENDING' && (
              <div
                style={{
                  border: '1px solid var(--ms-border)',
                  borderRadius: 8,
                  padding: 12,
                  display: 'grid',
                  gap: 8,
                }}
              >
                <Input.TextArea
                  rows={2}
                  maxLength={500}
                  value={handleNote}
                  onChange={(e) => setHandleNote(e.target.value)}
                  placeholder="Ghi chú kết quả điều phối (VD: Đã gọi điện báo 2 bệnh nhân và chuyển sang BS. Bình)"
                />
                {affectedRows.length > 0 && (
                  <Checkbox checked={forceHandle} onChange={(e) => setForceHandle(e.target.checked)}>
                    Tôi xác nhận đã liên hệ phương án xử lý riêng cho {affectedRows.length} lịch hẹn còn lại (bắt buộc nhập ghi chú ở trên)
                  </Checkbox>
                )}
              </div>
            )}
          </div>
        )}
      </Modal>

      <Modal
        title={reassignApt ? `Chuyển bác sĩ cho ${reassignApt.patientName} (${reassignApt.bookingCode})` : 'Chuyển bác sĩ'}
        open={!!reassignApt}
        okText="Xác nhận chuyển bác sĩ"
        cancelText="Hủy"
        confirmLoading={reassignMut.isPending}
        onOk={() => reassignForm.submit()}
        onCancel={() => setReassignApt(null)}
        destroyOnClose
      >
        {reassignApt && (
          <Form
            form={reassignForm}
            layout="vertical"
            requiredMark={false}
            onValuesChange={(c) => {
              if ('doctorUserId' in c) reassignForm.setFieldValue('startTime', undefined)
            }}
            onFinish={(v) => reassignMut.mutate(v)}
          >
            <Form.Item
              name="doctorUserId"
              label="Chọn bác sĩ trực thay trong cùng buổi"
              rules={[{ required: true, message: 'Chọn bác sĩ đích' }]}
            >
              <Select
                placeholder="Chọn bác sĩ đang trực"
                loading={doctorsQuery.isFetching}
                options={(doctorsQuery.data ?? [])
                  .filter((d) => d.userId !== selectedAlert?.doctorUserId)
                  .map((d) => ({
                    value: d.userId,
                    label: `${d.fullName}${d.specialtyName ? ` (${d.specialtyName})` : ''}${d.roomName ? ` · Phòng ${d.roomName}` : ''} · Đã nhận: ${d.activeTotal}/${d.maxPatients || '—'}`,
                  }))}
              />
            </Form.Item>

            {reassignApt.channel !== 'WALK_IN' && targetDoctorId && (
              <Form.Item
                name="startTime"
                label="Ô giờ trống của bác sĩ đích (bỏ trống hệ thống tự chọn ô sớm nhất)"
              >
                {slotsQuery.isFetching ? (
                  <Spin size="small" />
                ) : slotsQuery.data?.slots.length ? (
                  <Radio.Group
                    optionType="button"
                    className="booking-chips booking-slots"
                    options={slotsQuery.data.slots.map((s) => ({
                      value: s.time,
                      label: hm(s.time),
                      disabled: !s.available,
                    }))}
                  />
                ) : (
                  <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Không còn ô giờ trống" />
                )}
              </Form.Item>
            )}
          </Form>
        )}
      </Modal>

      <Modal
        title={cancelApt ? `Hủy lịch hẹn · ${cancelApt.patientName} (${cancelApt.bookingCode})` : 'Hủy lịch hẹn'}
        open={!!cancelApt}
        okText="Xác nhận hủy lịch"
        okButtonProps={{ danger: true }}
        cancelText="Đóng"
        confirmLoading={cancelMut.isPending}
        onOk={() => cancelMut.mutate()}
        onCancel={() => setCancelApt(null)}
      >
        <Input.TextArea
          rows={3}
          maxLength={255}
          value={cancelReason}
          onChange={(e) => setCancelReason(e.target.value)}
          placeholder="Nhập lý do hủy lịch sau khi trao đổi với bệnh nhân"
        />
      </Modal>
    </div>
  )
}
