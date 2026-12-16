import { CloseOutlined, LeftOutlined, PlusOutlined, RightOutlined, SwapOutlined } from '@ant-design/icons'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Alert, App, Badge, Button, DatePicker, Empty, Form, Input, Modal, Segmented, Select, Space, Spin, Table, Tag } from 'antd'
import dayjs, { type Dayjs } from 'dayjs'
import 'dayjs/locale/vi'
import { useMemo, useState } from 'react'
import { ROLE_LABEL, type Role } from '@/features/auth'
import { errorMessage } from '@/shared/api/http'
import { hhmm, shiftTime, workShiftApi, type AdminShiftRequestItem, type Assignment, type WorkShift } from './api'

type Mode = 'day' | 'week' | 'month'
const UNIT: Record<Mode, 'day' | 'week' | 'month'> = { day: 'day', week: 'week', month: 'month' }
const ISO = 'YYYY-MM-DD'
const WEEKDAYS = ['T2', 'T3', 'T4', 'T5', 'T6', 'T7', 'CN']
// Quản trị viên không đi ca
const STAFF_ROLES = (Object.keys(ROLE_LABEL) as Role[]).filter((r) => r !== 'PATIENT' && r !== 'ADMIN')

/** Nhóm nhân viên theo vai trò, theo thứ tự ROLE_LABEL; vai trò không rõ (null) xếp cuối. */
function byRole(people: Assignment[]): [Role | null, Assignment[]][] {
  return [...STAFF_ROLES, null]
    .map((r): [Role | null, Assignment[]] => [r, people.filter((p) => p.role === r)])
    .filter(([, list]) => list.length > 0)
}

/** Thứ Hai của tuần chứa d (không phụ thuộc locale dayjs). */
const monday = (d: Dayjs) => d.subtract((d.day() + 6) % 7, 'day').startOf('day')

/** Các ngày hiển thị: 1 ngày, 7 ngày, hoặc lưới tháng 6 tuần bắt đầu thứ Hai. */
function visibleDays(mode: Mode, anchor: Dayjs): Dayjs[] {
  if (mode === 'day') return [anchor.startOf('day')]
  const start = mode === 'week' ? monday(anchor) : monday(anchor.startOf('month'))
  return Array.from({ length: mode === 'week' ? 7 : 42 }, (_, i) => start.add(i, 'day'))
}

/** Quản trị › Lịch làm việc: ai làm ca nào theo ngày / tuần / tháng; admin phân ca ở chế độ Ngày. */
export default function WorkSchedulePage() {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [mode, setMode] = useState<Mode>('week')
  const [anchor, setAnchor] = useState(() => dayjs().startOf('day'))
  const [role, setRole] = useState<Role>()
  // Ca đang mở hộp thoại thêm nhân viên (chế độ Ngày)
  const [adding, setAdding] = useState<WorkShift>()
  const [picked, setPicked] = useState<number[]>([])
  const [requestsOpen, setRequestsOpen] = useState(false)
  const [decisionNotes, setDecisionNotes] = useState<Record<number, string>>({})

  const days = useMemo(() => visibleDays(mode, anchor), [mode, anchor])
  const from = days[0].format(ISO)
  const to = days[days.length - 1].format(ISO)
  const today = dayjs().startOf('day')

  const shifts = useQuery({ queryKey: ['admin', 'work-shifts'], queryFn: workShiftApi.list })
  const schedule = useQuery({ queryKey: ['admin', 'work-schedule', from, to], queryFn: () => workShiftApi.schedule(from, to) })
  const staff = useQuery({ queryKey: ['admin', 'work-staff'], queryFn: workShiftApi.staff, enabled: !!adding })
  const pendingSwaps = useQuery({
    queryKey: ['admin', 'pending-swap-count'],
    queryFn: workShiftApi.pendingSwapCount,
    refetchInterval: 30_000,
  })
  const shiftRequests = useQuery({
    queryKey: ['admin', 'shift-requests'],
    queryFn: () => workShiftApi.shiftRequests(),
  })

  // ngày → ca → nhân viên (đã lọc vai trò)
  const byDay = useMemo(() => {
    const map = new Map<string, Map<number, Assignment[]>>()
    for (const a of schedule.data ?? []) {
      if (role && a.role !== role) continue
      const day = map.get(a.date) ?? new Map<number, Assignment[]>()
      day.set(a.shiftId, [...(day.get(a.shiftId) ?? []), a])
      map.set(a.date, day)
    }
    return map
  }, [schedule.data, role])

  const refresh = () => {
    qc.invalidateQueries({ queryKey: ['admin', 'work-schedule'] })
    qc.invalidateQueries({ queryKey: ['admin', 'shift-requests'] })
    qc.invalidateQueries({ queryKey: ['admin', 'pending-swap-count'] })
  }
  const approveSwap = useMutation({
    mutationFn: ({ id, note }: { id: number; note?: string }) => workShiftApi.approveSwap(id, note),
    onSuccess: (res) => {
      message.success(
        res.affectedAppointments > 0
          ? `Đã duyệt đổi ca cho ${res.doctorName}. Lưu ý: ca gốc có ${res.affectedAppointments} lịch hẹn cần phối hợp Lễ tân điều phối.`
          : `Đã duyệt đổi ca và tự động cập nhật phân ca cho ${res.doctorName}`,
      )
      refresh()
    },
    onError: (e) => message.error(errorMessage(e)),
  })
  const rejectSwap = useMutation({
    mutationFn: ({ id, note }: { id: number; note: string }) => workShiftApi.rejectSwap(id, note),
    onSuccess: () => {
      message.success('Đã từ chối yêu cầu đổi ca')
      refresh()
    },
    onError: (e) => message.error(errorMessage(e)),
  })
  const assign = useMutation({
    mutationFn: workShiftApi.assign,
    onSuccess: (created) => {
      message.success(created.length ? `Đã thêm ${created.length} nhân viên` : 'Nhân viên đã có trong ca')
      setAdding(undefined)
    },
    onError: (e) => { message.error(errorMessage(e)) },
    onSettled: refresh,
  })
  const unassign = useMutation({
    mutationFn: workShiftApi.unassign,
    onSuccess: () => { message.success('Đã gỡ khỏi ca') },
    onError: (e) => { message.error(errorMessage(e)) },
    onSettled: refresh,
  })

  const allShifts = shifts.data ?? []
  /** Ca hiện trong một ngày: ca đang bật, cộng ca đã tắt nhưng ngày đó có người làm. */
  const shiftsOf = (day?: Map<number, Assignment[]>) => allShifts.filter((s) => s.active || day?.has(s.id))
  const openDay = (d: Dayjs) => {
    setAnchor(d)
    setMode('day')
  }

  const title =
    mode === 'day'
      ? anchor.locale('vi').format('dddd, DD/MM/YYYY')
      : mode === 'week'
        ? `${days[0].format('DD/MM')} – ${days[6].format('DD/MM/YYYY')}`
        : `Tháng ${anchor.format('MM/YYYY')}`

  const renderDay = () => {
    const day = byDay.get(from)
    const past = anchor.isBefore(today)
    const list = shiftsOf(day)
    if (!list.length) return <Empty description="Chưa có ca làm việc. Hãy thêm ở Cài đặt › Ca làm việc." />
    return (
      <>
        {past && <Alert className="ws-past" type="info" showIcon message="Ngày đã qua: chỉ xem, không sửa được lịch." />}
        {/* Mỗi ca một cột, nhân viên nhóm theo vai trò như chế độ Tuần */}
        <div className="ws-day">
        {list.map((s) => {
          const people = day?.get(s.id) ?? []
          return (
            <section key={s.id} className="ws-shift">
              <div className="ws-shift-head">
                <div>
                  <span className="ws-dot ws-dot-lead" style={{ background: s.color }} aria-hidden="true" />
                  <b>{s.name}</b> <span className="ws-sub">{shiftTime(s)} · {people.length} người</span>
                  {!s.active && <Tag className="ws-tag">Đang tắt</Tag>}
                </div>
                {!past && s.active && (
                  <Button
                    type="primary"
                    size="small"
                    icon={<PlusOutlined />}
                    onClick={() => {
                      setPicked([])
                      setAdding(s)
                    }}
                  >
                    Thêm nhân viên
                  </Button>
                )}
              </div>
              {people.length ? (
                byRole(people).map(([r, group]) => (
                  <div key={r} className="ws-role-group">
                    <span className="ws-role-label">{r ? ROLE_LABEL[r] : 'Khác'}</span>
                    <ul className="ws-people">
                      {group.map((p) => (
                        <li key={p.id}>
                          <span className="ws-person">{p.fullName}</span>
                          {!past && (
                            <Button
                              type="text"
                              size="small"
                              icon={<CloseOutlined />}
                              disabled={unassign.isPending}
                              aria-label={`Gỡ ${p.fullName} khỏi ca ${s.name}`}
                              onClick={() => unassign.mutate(p.id)}
                            />
                          )}
                        </li>
                      ))}
                    </ul>
                  </div>
                ))
              ) : (
                <div className="ws-sub">Chưa phân</div>
              )}
            </section>
          )
        })}
        </div>
      </>
    )
  }

  const renderGrid = () => (
    <div className={`ws-grid ws-grid-${mode}`}>
      {WEEKDAYS.map((w) => (
        <div key={w} className="ws-weekday">{w}</div>
      ))}
      {days.map((d) => {
        const key = d.format(ISO)
        const day = byDay.get(key)
        const outside = mode === 'month' && d.month() !== anchor.month()
        const cls = ['ws-cell', outside && 'is-outside', d.isSame(today) && 'is-today'].filter(Boolean).join(' ')
        return (
          <button key={key} type="button" className={cls} onClick={() => openDay(d)} aria-label={`Xem ngày ${d.format('DD/MM/YYYY')}`}>
            <span className="ws-date">{mode === 'week' ? d.format('DD/MM') : d.date()}</span>
            {allShifts
              .filter((s) => day?.has(s.id))
              .map((s) => {
                const people = day!.get(s.id)!
                return mode === 'month' ? (
                  <span key={s.id} className="ws-chip">
                    <span className="ws-dot" style={{ background: s.color }} aria-hidden="true" />
                    {s.name} · {people.length}
                  </span>
                ) : (
                  <span key={s.id} className="ws-block" style={{ borderInlineStartColor: s.color }}>
                    <span className="ws-block-head">
                      <b>{s.name}</b> <span className="ws-sub">{shiftTime(s)}</span>
                    </span>
                    {byRole(people).map(([r, list]) => (
                      <span key={r} className="ws-role-group">
                        <span className="ws-role-label">{r ? ROLE_LABEL[r] : 'Khác'}</span>
                        {list.map((p) => (
                          <span key={p.id} className="ws-person">{p.fullName}</span>
                        ))}
                      </span>
                    ))}
                  </span>
                )
              })}
          </button>
        )
      })}
    </div>
  )

  const roleOf = new Map(staff.data?.map((s) => [s.userId, s.role]))
  const assigned = new Set(adding ? (byDay.get(from)?.get(adding.id) ?? []).map((a) => a.userId) : [])
  const loading = shifts.isLoading || schedule.isLoading
  const error = shifts.error ?? schedule.error

  return (
    <div className="admin-page">
      <div className="admin-head">
        <div>
          <h1>Lịch làm việc</h1>
          <p>Nhân viên đi làm theo ca. Chọn một ngày để phân ca hoặc duyệt yêu cầu đổi ca của bác sĩ.</p>
        </div>
        <Badge count={pendingSwaps.data ?? 0} size="small">
          <Button icon={<SwapOutlined />} onClick={() => setRequestsOpen(true)}>
            Yêu cầu đổi ca & Báo bận
          </Button>
        </Badge>
      </div>

      {(shiftRequests.data ?? []).some((r) => r.type === 'UNAVAILABLE' && r.status === 'PENDING') && (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 12 }}
          message={`Có ${(shiftRequests.data ?? []).filter((r) => r.type === 'UNAVAILABLE' && r.status === 'PENDING').length} ca bác sĩ báo bận đột xuất đang được Lễ tân điều phối (màn Lễ tân › Bác sĩ báo bận).`}
          action={
            <Button size="small" onClick={() => setRequestsOpen(true)}>
              Xem chi tiết
            </Button>
          }
        />
      )}

      <div className="ws-toolbar">
        <Segmented<Mode>
          value={mode}
          onChange={setMode}
          options={[
            { value: 'day', label: 'Ngày' },
            { value: 'week', label: 'Tuần' },
            { value: 'month', label: 'Tháng' },
          ]}
        />
        <Button icon={<LeftOutlined />} aria-label="Trước" onClick={() => setAnchor(anchor.subtract(1, UNIT[mode]))} />
        <Button onClick={() => setAnchor(today)}>Hôm nay</Button>
        <Button icon={<RightOutlined />} aria-label="Sau" onClick={() => setAnchor(anchor.add(1, UNIT[mode]))} />
        <DatePicker
          picker={mode === 'day' ? 'date' : mode}
          value={anchor}
          allowClear={false}
          format={mode === 'month' ? 'MM/YYYY' : mode === 'week' ? () => title : 'DD/MM/YYYY'}
          onChange={(d) => d && setAnchor(d.startOf('day'))}
          aria-label="Chọn thời gian"
        />
        <Select
          allowClear
          placeholder="Tất cả vai trò"
          className="ws-role"
          value={role}
          onChange={setRole}
          options={STAFF_ROLES.map((r) => ({ value: r, label: ROLE_LABEL[r] }))}
          aria-label="Lọc vai trò"
        />
        <span className="ws-title">{title}</span>
      </div>

      <div className="admin-scroll">
        {error && <Alert type="error" showIcon message={errorMessage(error)} />}
        <Spin spinning={loading}>{mode === 'day' ? renderDay() : renderGrid()}</Spin>
      </div>

      <Modal
        title={adding && `Thêm nhân viên · ${adding.name} ${anchor.format('DD/MM/YYYY')}`}
        open={!!adding}
        okText="Thêm"
        cancelText="Hủy"
        okButtonProps={{ disabled: !picked.length }}
        confirmLoading={assign.isPending}
        onOk={() => adding && assign.mutate({ date: from, shiftId: adding.id, userIds: picked })}
        onCancel={() => setAdding(undefined)}
      >
        {/* Mỗi vai trò một ô chọn; vai trò không có tài khoản nhân viên nào thì ẩn */}
        <Spin spinning={staff.isLoading}>
          <Form layout="vertical" component="div">
            {(role ? [role] : STAFF_ROLES)
              .filter((r) => staff.data?.some((s) => s.role === r))
              .map((r) => (
                <Form.Item key={r} label={ROLE_LABEL[r]} htmlFor={`ws-pick-${r}`}>
                  <Select
                    id={`ws-pick-${r}`}
                    mode="multiple"
                    allowClear
                    placeholder={`Chọn ${ROLE_LABEL[r].toLowerCase()}`}
                    optionFilterProp="label"
                    value={picked.filter((id) => roleOf.get(id) === r)}
                    onChange={(ids) => setPicked([...picked.filter((id) => roleOf.get(id) !== r), ...ids])}
                    notFoundContent={<Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Không còn ai để thêm" />}
                    options={staff.data
                      ?.filter((s) => s.role === r && !assigned.has(s.userId))
                      .map((s) => ({ value: s.userId, label: s.fullName }))}
                  />
                </Form.Item>
              ))}
            {staff.isSuccess && !staff.data.length && <Empty description="Không có nhân viên" />}
          </Form>
        </Spin>
      </Modal>

      <Modal
        title="Yêu cầu đổi ca & Cảnh báo bác sĩ báo bận (D4 / A3)"
        open={requestsOpen}
        width={940}
        footer={<Button onClick={() => setRequestsOpen(false)}>Đóng</Button>}
        onCancel={() => setRequestsOpen(false)}
      >
        <Table<AdminShiftRequestItem>
          rowKey="id"
          size="small"
          loading={shiftRequests.isFetching}
          dataSource={shiftRequests.data ?? []}
          pagination={{ pageSize: 6, hideOnSinglePage: true }}
          scroll={{ x: 'max-content' }}
          columns={[
            {
              title: 'Bác sĩ',
              key: 'doc',
              width: 170,
              render: (_, r) => (
                <div>
                  <b>{r.doctorName}</b>
                  <div style={{ fontSize: 12, color: 'var(--ms-ink-soft)' }}>{r.specialtyName ?? '—'}</div>
                </div>
              ),
            },
            {
              title: 'Loại',
              dataIndex: 'type',
              width: 120,
              render: (t: AdminShiftRequestItem['type']) =>
                t === 'SWAP' ? <Tag color="processing">Đổi ca</Tag> : <Tag color="error">Báo bận</Tag>,
            },
            {
              title: 'Ca trực & Nội dung',
              key: 'detail',
              render: (_, r) => (
                <div style={{ fontSize: 13 }}>
                  <div>
                    Gốc: <b>{dayjs(r.workDate).format('DD/MM/YYYY')}</b> · {r.workShiftName} (
                    {r.workShiftStart ? hhmm(r.workShiftStart) : ''}–{r.workShiftEnd ? hhmm(r.workShiftEnd) : ''})
                    {r.affectedAppointments > 0 && (
                      <Tag color="warning" style={{ marginInlineStart: 6 }}>
                        {r.affectedAppointments} lịch hẹn
                      </Tag>
                    )}
                  </div>
                  {r.type === 'SWAP' && (
                    <div>
                      Đổi sang: <b>{r.targetWorkDate ? dayjs(r.targetWorkDate).format('DD/MM/YYYY') : '—'}</b> ·{' '}
                      {r.targetWorkShiftName}
                      {r.targetDoctorName ? ` (hoán đổi với ${r.targetDoctorName})` : ' (ca trống)'}
                    </div>
                  )}
                  <div style={{ color: 'var(--ms-ink-soft)' }}>Lý do: {r.reason}</div>
                </div>
              ),
            },
            {
              title: 'Xử lý',
              key: 'action',
              width: 280,
              render: (_, r) => {
                if (r.type === 'UNAVAILABLE') {
                  return (
                    <Tag color={r.status === 'HANDLED' ? 'cyan' : r.status === 'CANCELLED' ? 'default' : 'warning'}>
                      {r.status === 'HANDLED'
                        ? `Lễ tân đã điều phối${r.handledByName ? ` (${r.handledByName})` : ''}`
                        : r.status === 'CANCELLED'
                          ? 'Đã thu hồi'
                          : 'Chờ Lễ tân điều phối (R3)'}
                    </Tag>
                  )
                }
                if (r.status !== 'PENDING') {
                  return (
                    <Tag color={r.status === 'APPROVED' ? 'success' : r.status === 'REJECTED' ? 'error' : 'default'}>
                      {r.status === 'APPROVED'
                        ? 'Đã duyệt (đã đổi phân ca)'
                        : r.status === 'REJECTED'
                          ? `Từ chối${r.decisionNote ? `: ${r.decisionNote}` : ''}`
                          : 'Đã thu hồi'}
                    </Tag>
                  )
                }
                return (
                  <div style={{ display: 'grid', gap: 6 }}>
                    <Space>
                      <Button
                        size="small"
                        type="primary"
                        loading={approveSwap.isPending}
                        onClick={() => approveSwap.mutate({ id: r.id, note: decisionNotes[r.id] })}
                      >
                        Duyệt đổi ca
                      </Button>
                      <Button
                        size="small"
                        danger
                        loading={rejectSwap.isPending}
                        onClick={() =>
                          rejectSwap.mutate({
                            id: r.id,
                            note: decisionNotes[r.id]?.trim() || 'Không phù hợp định biên ca trực',
                          })
                        }
                      >
                        Từ chối
                      </Button>
                    </Space>
                    <Input
                      size="small"
                      placeholder="Ghi chú duyệt / lý do từ chối"
                      value={decisionNotes[r.id] ?? ''}
                      onChange={(e) => setDecisionNotes((prev) => ({ ...prev, [r.id]: e.target.value }))}
                    />
                  </div>
                )
              },
            },
          ]}
        />
      </Modal>
    </div>
  )
}
