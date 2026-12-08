import {
  DesktopOutlined,
  NotificationOutlined,
  PlayCircleOutlined,
  ReloadOutlined,
  SwapOutlined,
  UserDeleteOutlined,
} from '@ant-design/icons'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Alert, App, Button, Empty, Popconfirm, Result, Select, Space, Spin, Table, Tag, Tooltip } from 'antd'
import dayjs from 'dayjs'
import { useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { errorCode, errorMessage } from '@/shared/api/http'
import { doctorApi, type DoctorQueueItem } from '../api'
import TransferModal from '../components/TransferModal'

const CHANNEL_LABEL: Record<string, string> = {
  WALK_IN: 'Vãng lai',
  WEB: 'Đặt web',
  GUEST: 'Khách đặt',
  STAFF: 'Lễ tân đặt',
  APP: 'App',
  AI: 'Trợ lý AI',
}

export default function QueuePage() {
  const { message } = App.useApp()
  const navigate = useNavigate()
  const qc = useQueryClient()
  const [workShiftId, setWorkShiftId] = useState<number | undefined>()
  const [transferTarget, setTransferTarget] = useState<{ id: number; name: string } | null>(null)

  const { data, isLoading, isFetching, isError, error, refetch } = useQuery({
    queryKey: ['doctor', 'queue', workShiftId ?? 'all'],
    queryFn: () => doctorApi.queue(workShiftId ? { workShiftId } : undefined),
    refetchInterval: (query) =>
      errorCode(query.state.error) === 'DOCTOR_PROFILE_REQUIRED' ? false : 15_000,
  })

  const refresh = () => qc.invalidateQueries({ queryKey: ['doctor', 'queue'] })

  const callNextMut = useMutation({
    mutationFn: () => doctorApi.callNext(workShiftId),
    onSuccess: (item) => {
      message.success(`Đang gọi STT ${item.queueNumber ?? '-'} — ${item.patientName}`)
      refresh()
      navigate(`/doctor/visits/${item.appointmentId}`)
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const callOneMut = useMutation({
    mutationFn: (id: number) => doctorApi.callAppointment(id),
    onSuccess: (item) => {
      message.success(`Đã mở lượt khám STT ${item.queueNumber ?? '-'} — ${item.patientName}`)
      refresh()
      navigate(`/doctor/visits/${item.appointmentId}`)
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const recallMut = useMutation({
    mutationFn: (id: number) => doctorApi.recallAppointment(id),
    onSuccess: (item) => {
      message.info(`Đã nhắc gọi loa lần ${item.callCount} cho ${item.patientName}`)
      refresh()
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const noShowMut = useMutation({
    mutationFn: (id: number) => doctorApi.markNoShow(id),
    onSuccess: (item) => {
      message.success(`Đã đánh dấu vắng mặt cho ${item.patientName}`)
      refresh()
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  if (isLoading) {
    return (
      <div className="doc-page" style={{ alignItems: 'center', paddingTop: 64 }}>
        <Spin size="large" />
      </div>
    )
  }

  if (isError) {
    if (errorCode(error) === 'DOCTOR_PROFILE_REQUIRED') {
      return (
        <div className="doc-page">
          <Result
            status="info"
            title="Tài khoản chưa gắn hồ sơ Bác sĩ trực phòng khám"
            subTitle="Bạn có thể mở mục Tra cứu EMR, xem Duyệt thay thế thuốc hoặc mở Màn hình gọi số công khai."
            extra={
              <Space wrap>
                <Button type="primary" onClick={() => navigate('/doctor/emr')}>Mở Tra cứu EMR</Button>
                <Button onClick={() => navigate('/doctor/substitutions')}>Xem đề xuất thay thế thuốc</Button>
                <Button icon={<DesktopOutlined />} onClick={() => window.open('/queue-display', '_blank')}>
                  Màn hình gọi số
                </Button>
              </Space>
            }
          />
        </div>
      )
    }
    return (
      <div className="doc-page">
        <Result status="error" title={errorMessage(error)} extra={<Button onClick={() => refetch()}>Thử lại</Button>} />
      </div>
    )
  }

  if (!data) return null

  const activeItem = data.items.find((i) => i.status === 'IN_PROGRESS') ?? null
  const isStaleActive = activeItem != null && activeItem.visitDate != null && activeItem.visitDate !== data.date
  const canNoShowActive = activeItem != null && (isStaleActive || activeItem.callCount >= 3)
  const waitingItems = data.items.filter((i) => i.status === 'CHECKED_IN')
  const finishedItems = data.items.filter((i) => i.status === 'DONE' || i.status === 'NO_SHOW')
  const busy = data.inProgressCount > 0

  return (
    <div className="doc-page">
      <div className="doc-head">
        <div>
          <h1>Hàng đợi phòng khám hôm nay</h1>
          <p>
            {data.doctorName}
            {data.specialtyName ? ` · Chuyên khoa ${data.specialtyName}` : ''} · Ngày {dayjs(data.date).format('DD/MM/YYYY')}
          </p>
        </div>
        <Space wrap>
          <Select
            allowClear
            placeholder="Tất cả buổi trực hôm nay"
            style={{ minWidth: 230 }}
            value={workShiftId}
            onChange={(v) => setWorkShiftId(v)}
            options={data.shifts.map((s) => ({
              value: s.workShiftId,
              label: `${s.name} (${s.startTime}–${s.endTime})`,
            }))}
          />
          <Button icon={<ReloadOutlined />} loading={isFetching} onClick={() => refetch()}>
            Làm mới
          </Button>
          <Button
            icon={<DesktopOutlined />}
            onClick={() => window.open('/queue-display', '_blank', 'noopener,noreferrer')}
          >
            Màn hình gọi số
          </Button>
          <Tooltip
            title={
              busy
                ? 'Đang có 1 bệnh nhân đang khám — cần hoàn tất hoặc chuyển phòng trước'
                : waitingItems.length === 0
                  ? 'Không có bệnh nhân đang chờ'
                  : undefined
            }
          >
            <Button
              type="primary"
              size="large"
              icon={<PlayCircleOutlined />}
              disabled={busy || waitingItems.length === 0}
              loading={callNextMut.isPending}
              onClick={() => callNextMut.mutate()}
            >
              Gọi số tiếp theo
            </Button>
          </Tooltip>
        </Space>
      </div>

      <div className="doc-stats">
        <div className={busy ? 'doc-stat doc-stat-highlight' : 'doc-stat'}>
          <span className="doc-stat-label">Đang khám</span>
          <span className="doc-stat-val">{data.inProgressCount}</span>
        </div>
        <div className="doc-stat">
          <span className="doc-stat-label">Đang chờ khám</span>
          <span className="doc-stat-val">{data.waitingCount}</span>
        </div>
        <div className="doc-stat">
          <span className="doc-stat-label">Đã hoàn tất</span>
          <span className="doc-stat-val">{data.doneCount}</span>
        </div>
        <div className="doc-stat">
          <span className="doc-stat-label">Vắng mặt</span>
          <span className="doc-stat-val">{data.noShowCount}</span>
        </div>
      </div>

      {activeItem && (
        <div className="doc-card doc-card-active">
          <div className="doc-toolbar">
            <Space direction="vertical" size={4}>
              <Space wrap>
                <Tag color="processing">ĐANG KHÁM · STT {activeItem.queueNumber ?? '—'}</Tag>
                {isStaleActive && (
                  <Tag color="warning">
                    Ca tồn đọng ngày {dayjs(activeItem.visitDate).format('DD/MM/YYYY')} — cần hoàn tất hoặc đánh dấu vắng mặt
                  </Tag>
                )}
                <b style={{ fontSize: 18 }}>{activeItem.patientName}</b>
                <span className="doc-muted">({activeItem.patientCode})</span>
                {activeItem.roomName && <Tag>{activeItem.roomName}</Tag>}
                <Tag>Đã gọi {activeItem.callCount} lần</Tag>
              </Space>
              {activeItem.allergyNote && (
                <Alert
                  type="error"
                  banner
                  showIcon
                  message={`Cảnh báo dị ứng: ${activeItem.allergyNote}`}
                />
              )}
              {activeItem.symptoms && <div className="doc-muted">Triệu chứng ban đầu: {activeItem.symptoms}</div>}
            </Space>

            <Space wrap>
              <Button type="primary" onClick={() => navigate(`/doctor/visits/${activeItem.appointmentId}`)}>
                Tiếp tục khám bệnh
              </Button>
              <Button
                icon={<NotificationOutlined />}
                loading={recallMut.isPending}
                onClick={() => recallMut.mutate(activeItem.appointmentId)}
              >
                Nhắc gọi ({activeItem.callCount}/3)
              </Button>
              <Tooltip title={!canNoShowActive ? 'Cần gọi đủ 3 lần mới được đánh dấu vắng mặt' : undefined}>
                <Popconfirm
                  title="Đánh dấu bệnh nhân vắng mặt?"
                  okText="Xác nhận vắng mặt"
                  cancelText="Hủy"
                  disabled={!canNoShowActive}
                  onConfirm={() => noShowMut.mutate(activeItem.appointmentId)}
                >
                  <Button
                    danger
                    icon={<UserDeleteOutlined />}
                    disabled={!canNoShowActive}
                    loading={noShowMut.isPending}
                  >
                    Đánh dấu vắng mặt
                  </Button>
                </Popconfirm>
              </Tooltip>
              {!isStaleActive && !activeItem.hasSignedRecord && (
                <Button
                  icon={<SwapOutlined />}
                  onClick={() => setTransferTarget({ id: activeItem.appointmentId, name: activeItem.patientName })}
                >
                  Chuyển phòng
                </Button>
              )}
            </Space>
          </div>
        </div>
      )}

      <div className="doc-card">
        <h2>Danh sách bệnh nhân đang chờ ({waitingItems.length})</h2>
        {waitingItems.length === 0 ? (
          <Empty description="Chưa có bệnh nhân nào đang chờ trong ca" />
        ) : (
          <Table<DoctorQueueItem>
            rowKey="appointmentId"
            pagination={false}
            dataSource={waitingItems}
            columns={[
              {
                title: 'STT',
                width: 80,
                render: (_, r) => <b style={{ fontSize: 16 }}>{r.queueNumber ?? '—'}</b>,
              },
              {
                title: 'Bệnh nhân',
                render: (_, r) => (
                  <Space direction="vertical" size={2}>
                    <Space wrap size={6}>
                      <b>{r.patientName}</b>
                      <span className="doc-muted">{r.patientCode}</span>
                      {r.designated && <Tag color="cyan">Chỉ định BS</Tag>}
                    </Space>
                    {r.allergyNote && <Tag color="error">Dị ứng: {r.allergyNote}</Tag>}
                  </Space>
                ),
              },
              {
                title: 'Kênh / Buổi',
                width: 170,
                render: (_, r) => (
                  <div>
                    <div>{CHANNEL_LABEL[r.channel] ?? r.channel}</div>
                    <div className="doc-muted">{r.workShiftName ?? '—'} · {r.roomName ?? '—'}</div>
                  </div>
                ),
              },
              {
                title: 'Triệu chứng ban đầu',
                render: (_, r) => r.symptoms || <span className="doc-muted">—</span>,
              },
              {
                title: 'Check-in / Gọi loa',
                width: 150,
                render: (_, r) => (
                  <div>
                    <div>{r.checkedInAt ? dayjs(r.checkedInAt).format('HH:mm') : '—'}</div>
                    <Tag color={r.callCount >= 3 ? 'warning' : 'default'}>Đã gọi {r.callCount}/3</Tag>
                  </div>
                ),
              },
              {
                title: 'Thao tác',
                width: 340,
                render: (_, r) => (
                  <Space wrap size="small">
                    <Tooltip title={busy ? 'Hoàn tất ca đang khám trước khi gọi bệnh nhân mới' : undefined}>
                      <Button
                        size="small"
                        type="primary"
                        disabled={busy}
                        loading={callOneMut.isPending}
                        onClick={() => callOneMut.mutate(r.appointmentId)}
                      >
                        Gọi khám
                      </Button>
                    </Tooltip>
                    <Button
                      size="small"
                      icon={<NotificationOutlined />}
                      loading={recallMut.isPending}
                      onClick={() => recallMut.mutate(r.appointmentId)}
                    >
                      Nhắc loa
                    </Button>
                    <Tooltip title={r.callCount < 3 ? 'Cần gọi đủ 3 lần trước khi đánh dấu vắng mặt' : undefined}>
                      <Popconfirm
                        title="Đánh dấu bệnh nhân vắng mặt?"
                        okText="Vắng mặt"
                        cancelText="Hủy"
                        disabled={r.callCount < 3}
                        onConfirm={() => noShowMut.mutate(r.appointmentId)}
                      >
                        <Button
                          size="small"
                          danger
                          disabled={r.callCount < 3}
                          loading={noShowMut.isPending}
                        >
                          Vắng mặt
                        </Button>
                      </Popconfirm>
                    </Tooltip>
                    <Button
                      size="small"
                      icon={<SwapOutlined />}
                      onClick={() => setTransferTarget({ id: r.appointmentId, name: r.patientName })}
                    >
                      Chuyển phòng
                    </Button>
                  </Space>
                ),
              },
            ]}
          />
        )}
      </div>

      {finishedItems.length > 0 && (
        <div className="doc-card">
          <h2>Đã hoàn tất / Vắng mặt trong ngày ({finishedItems.length})</h2>
          <Table<DoctorQueueItem>
            rowKey="appointmentId"
            size="small"
            pagination={{ pageSize: 10, hideOnSinglePage: true }}
            dataSource={finishedItems}
            columns={[
              { title: 'STT', dataIndex: 'queueNumber', width: 70 },
              { title: 'Bệnh nhân', render: (_, r) => `${r.patientName} (${r.patientCode})` },
              { title: 'Buổi / Phòng', render: (_, r) => `${r.workShiftName ?? '—'} · ${r.roomName ?? '—'}` },
              {
                title: 'Trạng thái',
                width: 140,
                render: (_, r) =>
                  r.status === 'DONE' ? <Tag color="success">Đã khám xong</Tag> : <Tag color="default">Vắng mặt</Tag>,
              },
              {
                title: '',
                width: 140,
                render: (_, r) =>
                  r.status === 'DONE' ? (
                    <Link to={`/doctor/visits/${r.appointmentId}`}>Xem bệnh án</Link>
                  ) : null,
              },
            ]}
          />
        </div>
      )}

      <TransferModal
        appointmentId={transferTarget?.id ?? null}
        patientName={transferTarget?.name}
        onClose={() => setTransferTarget(null)}
      />
    </div>
  )
}
