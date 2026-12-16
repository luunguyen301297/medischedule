import { AlertOutlined, LeftOutlined, ReloadOutlined, RightOutlined, SwapOutlined } from '@ant-design/icons'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Alert, App, Button, Empty, Popconfirm, Segmented, Space, Spin, Table, Tag } from 'antd'
import type { ColumnsType } from 'antd/es/table'
import dayjs, { type Dayjs } from 'dayjs'
import 'dayjs/locale/vi'
import { useMemo, useState } from 'react'
import { errorMessage } from '@/shared/api/http'
import { doctorApi, type DoctorShiftAssignmentItem, type DoctorShiftRequestItem } from '../api'
import SwapRequestModal from '../components/SwapRequestModal'
import UnavailableModal from '../components/UnavailableModal'

type Mode = 'week' | 'month'
const WEEKDAYS = ['T2', 'T3', 'T4', 'T5', 'T6', 'T7', 'CN']
const ISO = 'YYYY-MM-DD'
const hm = (t: string | null) => (t ? t.slice(0, 5) : '')

const monday = (d: Dayjs) => d.subtract((d.day() + 6) % 7, 'day').startOf('day')

function visibleDays(mode: Mode, anchor: Dayjs): Dayjs[] {
  const start = mode === 'week' ? monday(anchor) : monday(anchor.startOf('month'))
  return Array.from({ length: mode === 'week' ? 7 : 42 }, (_, i) => start.add(i, 'day'))
}

const REQ_STATUS_TAG: Record<DoctorShiftRequestItem['status'], { color: string; label: string }> = {
  PENDING: { color: 'warning', label: 'Chờ xử lý' },
  APPROVED: { color: 'success', label: 'Đã duyệt đổi ca' },
  REJECTED: { color: 'error', label: 'Từ chối' },
  HANDLED: { color: 'cyan', label: 'Lễ tân đã điều phối' },
  CANCELLED: { color: 'default', label: 'Đã thu hồi' },
}

/** Trang Lịch trực cá nhân, Đăng ký đổi ca (SWAP) & Báo bận đột xuất (UNAVAILABLE -> R3) (/doctor/schedule — D4). */
export default function SchedulePage() {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [mode, setMode] = useState<Mode>('week')
  const [anchor, setAnchor] = useState(() => dayjs().startOf('day'))
  const [swapTarget, setSwapTarget] = useState<DoctorShiftAssignmentItem | null>(null)
  const [unavailableTarget, setUnavailableTarget] = useState<DoctorShiftAssignmentItem | null>(null)

  const days = useMemo(() => visibleDays(mode, anchor), [mode, anchor])
  const from = days[0].format(ISO)
  const to = days[days.length - 1].format(ISO)
  const today = dayjs().startOf('day')

  const scheduleQuery = useQuery({
    queryKey: ['doctor', 'schedule', from, to],
    queryFn: () => doctorApi.schedule(from, to),
  })

  const cancelReq = useMutation({
    mutationFn: doctorApi.cancelScheduleRequest,
    onSuccess: () => {
      message.success('Đã thu hồi yêu cầu')
      qc.invalidateQueries({ queryKey: ['doctor', 'schedule'] })
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const byDate = useMemo(() => {
    const map = new Map<string, DoctorShiftAssignmentItem[]>()
    for (const a of scheduleQuery.data?.assignments ?? []) {
      map.set(a.date, [...(map.get(a.date) ?? []), a])
    }
    return map
  }, [scheduleQuery.data?.assignments])

  const title =
    mode === 'week'
      ? `${days[0].format('DD/MM')} – ${days[6].format('DD/MM/YYYY')}`
      : `Tháng ${anchor.format('MM/YYYY')}`

  const reqColumns: ColumnsType<DoctorShiftRequestItem> = [
    {
      title: 'Loại yêu cầu',
      dataIndex: 'type',
      width: 150,
      render: (t: DoctorShiftRequestItem['type']) =>
        t === 'SWAP' ? <Tag color="processing">Đổi ca trực</Tag> : <Tag color="error">Báo bận đột xuất</Tag>,
    },
    {
      title: 'Ca trực gốc',
      key: 'source',
      width: 200,
      render: (_, r) => (
        <div>
          <b>{dayjs(r.workDate).format('DD/MM/YYYY')}</b> · {r.workShiftName ?? '—'}
          {r.workShiftStart && (
            <div className="doc-muted" style={{ fontSize: 12 }}>
              {hm(r.workShiftStart)}–{hm(r.workShiftEnd)}
            </div>
          )}
        </div>
      ),
    },
    {
      title: 'Chi tiết chuyển đổi / Điều phối',
      key: 'target',
      render: (_, r) =>
        r.type === 'SWAP' ? (
          <div>
            <div>
              Sang: <b>{r.targetWorkDate ? dayjs(r.targetWorkDate).format('DD/MM/YYYY') : '—'}</b> ·{' '}
              {r.targetWorkShiftName ?? '—'}
            </div>
            <div className="doc-muted" style={{ fontSize: 12 }}>
              {r.targetDoctorName ? `Hoán đổi với ${r.targetDoctorName}` : 'Chuyển sang ca trống'}
            </div>
          </div>
        ) : (
          <span className="doc-muted">
            Chuyển Lễ tân điều phối ({r.affectedAppointments} lịch hẹn đang hoạt động)
          </span>
        ),
    },
    { title: 'Lý do', dataIndex: 'reason', ellipsis: true },
    {
      title: 'Trạng thái',
      dataIndex: 'status',
      width: 170,
      render: (st: DoctorShiftRequestItem['status'], r) => (
        <div>
          <Tag color={REQ_STATUS_TAG[st].color}>{REQ_STATUS_TAG[st].label}</Tag>
          {r.decisionNote && (
            <div className="doc-muted" style={{ fontSize: 12, marginTop: 2 }}>
              Ghi chú: {r.decisionNote}
            </div>
          )}
        </div>
      ),
    },
    {
      title: 'Thao tác',
      key: 'actions',
      width: 110,
      render: (_, r) =>
        r.status === 'PENDING' ? (
          <Popconfirm
            title="Thu hồi yêu cầu này?"
            okText="Thu hồi"
            cancelText="Không"
            onConfirm={() => cancelReq.mutate(r.id)}
          >
            <Button size="small" loading={cancelReq.isPending && cancelReq.variables === r.id}>
              Thu hồi
            </Button>
          </Popconfirm>
        ) : null,
    },
  ]

  const data = scheduleQuery.data

  return (
    <div className="doc-page">
      <div className="doc-head">
        <div>
          <h1>Lịch trực & Báo bận đột xuất</h1>
          <p>
            Theo dõi lịch làm việc cá nhân, gửi yêu cầu đổi ca (chờ Quản trị viên duyệt) hoặc báo bận đột xuất (chuyển
            thẳng Lễ tân điều phối bệnh nhân)
          </p>
        </div>
        <Button icon={<ReloadOutlined />} onClick={() => scheduleQuery.refetch()}>
          Tải lại
        </Button>
      </div>

      {data && data.doctorStaffId == null && (
        <Alert
          type="info"
          showIcon
          message="Tài khoản Quản trị viên hiện không gắn hồ sơ bác sĩ trực tiếp. Để duyệt yêu cầu đổi ca của toàn phòng khám, hãy mở Quản trị › Lịch làm việc."
        />
      )}

      <div className="doc-card">
        <div className="doc-toolbar" style={{ marginBottom: 14 }}>
          <Space wrap>
            <Segmented<Mode>
              value={mode}
              onChange={setMode}
              options={[
                { value: 'week', label: 'Tuần' },
                { value: 'month', label: 'Tháng' },
              ]}
            />
            <Button
              icon={<LeftOutlined />}
              aria-label="Trước"
              onClick={() => setAnchor(anchor.subtract(1, mode))}
            />
            <Button onClick={() => setAnchor(today)}>Hôm nay</Button>
            <Button
              icon={<RightOutlined />}
              aria-label="Sau"
              onClick={() => setAnchor(anchor.add(1, mode))}
            />
            <b style={{ fontSize: 16 }}>{title}</b>
          </Space>
          {data?.specialtyName && (
            <span className="doc-muted">
              Chuyên khoa: <b>{data.specialtyName}</b> {data.roomName ? `· Phòng ${data.roomName}` : ''}
            </span>
          )}
        </div>

        <Spin spinning={scheduleQuery.isLoading}>
          <div style={{ overflowX: 'auto' }}>
            <div className="doc-sched-grid">
              {WEEKDAYS.map((w) => (
                <div key={w} className="doc-sched-weekday">
                  {w}
                </div>
              ))}
              {days.map((d) => {
                const key = d.format(ISO)
                const list = byDate.get(key) ?? []
                const outside = mode === 'month' && d.month() !== anchor.month()
                const cls = [
                  'doc-sched-cell',
                  d.isSame(today, 'day') && 'is-today',
                  outside && 'is-outside',
                ]
                  .filter(Boolean)
                  .join(' ')
                return (
                  <div key={key} className={cls}>
                    <div className="doc-sched-date">
                      <span>{mode === 'week' ? d.format('DD/MM') : d.date()}</span>
                      {d.isSame(today, 'day') && <Tag color="cyan" style={{ margin: 0 }}>Hôm nay</Tag>}
                    </div>
                    {list.length === 0 ? (
                      <span className="doc-muted" style={{ fontSize: 12.5 }}>
                        Không có ca
                      </span>
                    ) : (
                      list.map((a) => (
                        <div
                          key={a.assignmentId}
                          className="doc-sched-shift"
                          style={{ borderInlineStartColor: a.color }}
                        >
                          <div>
                            <b>{a.workShiftName}</b>{' '}
                            <span className="doc-muted">
                              ({hm(a.startTime)}–{hm(a.endTime)})
                            </span>
                          </div>
                          <div className="doc-muted" style={{ fontSize: 12 }}>
                            {a.roomName ? `Phòng ${a.roomName} · ` : ''}
                            Đã đặt: <b>{a.activeAppointmentCount}</b> BN
                          </div>
                          {a.latestRequest && (
                            <div>
                              <Tag color={REQ_STATUS_TAG[a.latestRequest.status].color} style={{ margin: 0 }}>
                                {a.latestRequest.type === 'UNAVAILABLE' ? 'Báo bận: ' : 'Đổi ca: '}
                                {REQ_STATUS_TAG[a.latestRequest.status].label}
                              </Tag>
                            </div>
                          )}
                          {a.modifiable && (
                            <div className="doc-sched-actions">
                              <Button
                                size="small"
                                icon={<SwapOutlined />}
                                onClick={() => setSwapTarget(a)}
                              >
                                Đổi ca
                              </Button>
                              <Button
                                size="small"
                                danger
                                icon={<AlertOutlined />}
                                onClick={() => setUnavailableTarget(a)}
                              >
                                Báo bận
                              </Button>
                            </div>
                          )}
                        </div>
                      ))
                    )}
                  </div>
                )
              })}
            </div>
          </div>
        </Spin>
      </div>

      <section className="doc-card">
        <h2>Lịch sử yêu cầu đổi ca & báo bận của tôi</h2>
        {!data?.requests.length ? (
          <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Chưa có yêu cầu đổi ca hoặc báo bận nào" />
        ) : (
          <Table
            rowKey="id"
            size="small"
            columns={reqColumns}
            dataSource={data.requests}
            pagination={{ pageSize: 8, hideOnSinglePage: true }}
            scroll={{ x: 'max-content' }}
          />
        )}
      </section>

      <SwapRequestModal
        source={swapTarget}
        workShifts={data?.activeWorkShifts ?? []}
        onClose={() => setSwapTarget(null)}
      />
      <UnavailableModal source={unavailableTarget} onClose={() => setUnavailableTarget(null)} />
    </div>
  )
}
