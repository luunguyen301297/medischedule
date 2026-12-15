import { AlertOutlined, CopyOutlined, KeyOutlined, PlusOutlined, ReloadOutlined, SafetyCertificateOutlined, SolutionOutlined } from '@ant-design/icons'
import { keepPreviousData, useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Alert, App, Badge, Button, Form, Input, Modal, Popconfirm, Radio, Select, Space, Spin, Switch, Table, Tag, Tooltip, Typography } from 'antd'
import type { ColumnsType } from 'antd/es/table'
import dayjs from 'dayjs'
import { useEffect, useRef, useState } from 'react'
import { authApi, ROLE_LABEL, type Role, type UserResponse } from '@/features/auth'
import { errorCode, errorMessage, fieldErrors } from '@/shared/api/http'
import { STAFF_ROLES, usersApi, type CreateUserRequest, type DoctorRecoveryRow, type UserGroup } from './api'
import PatientProfileDialog from './PatientProfileDialog'
import StaffProfileDialog from './StaffProfileDialog'

const ROLE_COLOR: Record<Role, string> = {
  ADMIN: 'geekblue',
  DOCTOR: 'blue',
  RECEPTIONIST: 'cyan',
  PHARMACIST: 'green',
  PATIENT: 'default',
  SUPPORT: 'purple',
  LAB_TECH: 'orange',
}

/** Mật khẩu tạm 12 ký tự, tránh ký tự dễ nhầm (0/O, 1/l). */
function randomPassword() {
  const chars = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789@#$'
  const buf = new Uint32Array(12)
  crypto.getRandomValues(buf)
  return Array.from(buf, (n) => chars[n % chars.length]).join('')
}

const PAGE_SIZE = 20

const TITLE: Record<UserGroup, string> = { staff: 'Tài khoản nhân viên', patient: 'Tài khoản bệnh nhân' }

/** Danh sách tài khoản theo nhóm: nhân viên (/admin/staff) hoặc bệnh nhân (/admin/patients). */
export default function StaffPage({ group }: { group: UserGroup }) {
  const isStaff = group === 'staff'
  const { message, modal } = App.useApp()
  const qc = useQueryClient()
  const [role, setRole] = useState<Role | undefined>()
  const [q, setQ] = useState('')
  const [creating, setCreating] = useState(false)
  const [viewing, setViewing] = useState<UserResponse | null>(null)
  const [recoveryModalOpen, setRecoveryModalOpen] = useState(false)
  const [dismissNote, setDismissNote] = useState<Record<number, string>>({})
  const [form] = Form.useForm<CreateUserRequest>()

  const { data: me } = useQuery({ queryKey: ['me'], queryFn: authApi.me })
  const pendingRecovery = useQuery({
    queryKey: ['admin-doctor-recovery-count'],
    queryFn: usersApi.pendingRecoveryCount,
    enabled: isStaff,
    refetchInterval: 30_000,
  })
  const recoveryList = useQuery({
    queryKey: ['admin-doctor-recovery-list'],
    queryFn: () => usersApi.recoveryRequests(),
    enabled: isStaff && recoveryModalOpen,
  })
  const { data, isFetching, isFetchingNextPage, hasNextPage, fetchNextPage, refetch } = useInfiniteQuery({
    queryKey: ['admin-users', group, role, q],
    queryFn: ({ pageParam }) => usersApi.list({ group, role, q: q || undefined, page: pageParam, size: PAGE_SIZE }),
    initialPageParam: 0,
    getNextPageParam: (last) => (last.page.number + 1 < last.page.totalPages ? last.page.number + 1 : undefined),
    placeholderData: keepPreviousData,
  })

  const rows = data?.pages.flatMap((p) => p.content) ?? []

  // Cuộn tới cuối bảng thì tải trang kế tiếp
  const sentinel = useRef<HTMLDivElement>(null)
  useEffect(() => {
    const el = sentinel.current
    if (!el || !hasNextPage) return
    const io = new IntersectionObserver(([e]) => { if (e.isIntersecting && !isFetching) fetchNextPage() }, { root: el.closest('.admin-scroll'), rootMargin: '200px' })
    io.observe(el)
    return () => io.disconnect()
  }, [hasNextPage, isFetching, fetchNextPage])

  const refresh = () => qc.invalidateQueries({ queryKey: ['admin-users'] })

  const changeRole = useMutation({
    mutationFn: ({ id, role }: { id: number; role: Role }) => usersApi.changeRole(id, role),
    onSuccess: () => { message.success('Đã đổi vai trò'); refresh() },
    onError: (e) => message.error(errorMessage(e)),
  })
  const setEnabled = useMutation({
    mutationFn: ({ id, value }: { id: number; value: boolean }) => usersApi.setEnabled(id, value),
    onSuccess: (u) => { message.success(u.enabled ? 'Đã mở khóa tài khoản' : 'Đã khóa tài khoản'); refresh() },
    onError: (e) => message.error(errorMessage(e)),
  })
  const showActivationSuccess = (
    title: string,
    u: UserResponse,
    activationCode?: string | null,
    activationExpiresAt?: string | null,
    doctorCode?: string | null,
    tempPassword?: string,
  ) => {
    modal.success({
      title,
      width: 500,
      content: (
        <div style={{ display: 'grid', gap: 6, marginTop: 8 }}>
          <div>
            <b>{u.fullName}</b> · {ROLE_LABEL[u.role]}
            {doctorCode ? ` · Mã BS: ${doctorCode}` : ''}
          </div>
          <div>
            Đăng nhập: <b>{u.username ?? u.email}</b>
          </div>
          {activationCode ? (
            <>
              <div>
                Mã kích hoạt lần đầu (D0-B):{' '}
                <Typography.Text code copyable={{ icon: <CopyOutlined /> }}>
                  {activationCode}
                </Typography.Text>
              </div>
              {activationExpiresAt && (
                <div style={{ fontSize: 13, color: 'var(--ms-ink-soft)' }}>
                  Hiệu lực đến: {dayjs(activationExpiresAt).format('DD/MM/YYYY HH:mm')} · Trang kích hoạt:{' '}
                  <b>/activate-doctor</b>
                </div>
              )}
              <div style={{ fontSize: 13 }}>
                Gửi mã kích hoạt này cho bác sĩ để tự đặt mật khẩu mới, quét mã 2FA TOTP và ký cam kết bảo mật bệnh án.
              </div>
            </>
          ) : tempPassword ? (
            <>
              <div>
                Mật khẩu:{' '}
                <Typography.Text code copyable={{ icon: <CopyOutlined /> }}>
                  {tempPassword}
                </Typography.Text>
              </div>
              <div>Hãy gửi thông tin này cho nhân viên. Mật khẩu sẽ không hiện lại.</div>
            </>
          ) : null}
        </div>
      ),
    })
  }

  const resetDoctorAuth = useMutation({
    mutationFn: usersApi.resetDoctorAuth,
    onSuccess: (res) => {
      refresh()
      showActivationSuccess(
        'Đã cấp lại Mã kích hoạt & đặt lại 2FA',
        res.user,
        res.activationCode,
        res.activationExpiresAt,
        res.doctorCode,
      )
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const resolveRecovery = useMutation({
    mutationFn: ({ id, action, note }: { id: number; action: 'RESET' | 'DISMISS'; note?: string }) =>
      usersApi.resolveRecoveryRequest(id, action, note),
    onSuccess: (res, vars) => {
      qc.invalidateQueries({ queryKey: ['admin-doctor-recovery-count'] })
      qc.invalidateQueries({ queryKey: ['admin-doctor-recovery-list'] })
      refresh()
      if (vars.action === 'RESET' && res.activationCode) {
        showActivationSuccess(
          'Đã xác minh & cấp Mã kích hoạt mới cho Bác sĩ',
          res.user,
          res.activationCode,
          res.activationExpiresAt,
          res.doctorCode,
        )
      } else {
        message.success('Đã từ chối yêu cầu khôi phục')
      }
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const create = useMutation({
    mutationFn: usersApi.create,
    onSuccess: (u, req) => {
      setCreating(false)
      form.resetFields()
      refresh()
      // Hiện thông tin đăng nhập / mã kích hoạt một lần để admin gửi cho nhân viên (A1b / D0-B)
      showActivationSuccess(
        'Đã tạo tài khoản',
        u,
        u.activationCode,
        u.activationExpiresAt,
        u.doctorCode,
        req.password,
      )
    },
    onError: (e) => {
      const fields = fieldErrors(e)
      const code = errorCode(e)
      if (fields) form.setFields(Object.entries(fields).map(([name, err]) => ({ name: name as keyof CreateUserRequest, errors: [err] })))
      else if (code === 'EMAIL_EXISTS') form.setFields([{ name: 'email', errors: [errorMessage(e)] }])
      else if (code === 'USERNAME_EXISTS') form.setFields([{ name: 'username', errors: [errorMessage(e)] }])
      else if (code === 'PHONE_EXISTS') form.setFields([{ name: 'phone', errors: [errorMessage(e)] }])
      else message.error(errorMessage(e))
    },
  })

  const openCreate = () => {
    form.resetFields()
    form.setFieldsValue({ role: 'DOCTOR', password: randomPassword() })
    setCreating(true)
  }

  const columns: ColumnsType<UserResponse> = [
    { title: 'Họ tên', dataIndex: 'fullName', render: (v: string) => <span style={{ fontWeight: 600 }}>{v}</span> },
    { title: 'Số điện thoại', dataIndex: 'phone', width: 140, render: (v: string | null) => v ?? '—' },
    { title: 'Email', dataIndex: 'email', ellipsis: true },
    // Bệnh nhân đăng nhập bằng email / SĐT, không dùng tên đăng nhập
    ...(isStaff ? [{ title: 'Tên đăng nhập', dataIndex: 'username', width: 160, render: (v: string | null) => v ?? '—' }] : []),
    // Bệnh nhân luôn là PATIENT nên không cần cột vai trò
    ...(isStaff
      ? [
          {
            title: 'Vai trò',
            dataIndex: 'role',
            width: 190,
            render: (r: Role, u: UserResponse) =>
              u.id === me?.id ? (
                <Tag color={ROLE_COLOR[r]}>{ROLE_LABEL[r]}</Tag>
              ) : (
                <Select
                  id={`row-role-${u.id}`}
                  size="small"
                  value={r}
                  style={{ width: 160 }}
                  disabled={changeRole.isPending}
                  onChange={(v) => changeRole.mutate({ id: u.id, role: v })}
                  options={STAFF_ROLES.map((k) => ({ value: k, label: ROLE_LABEL[k] }))}
                />
              ),
          },
        ]
      : []),
    {
      title: 'Hoạt động',
      dataIndex: 'enabled',
      width: 140,
      align: 'center',
      onHeaderCell: () => ({ style: { whiteSpace: 'nowrap' } }),
      render: (v: boolean, u) => (
        <Switch
          checked={v}
          disabled={u.id === me?.id}
          loading={setEnabled.isPending && setEnabled.variables?.id === u.id}
          onChange={(value) => setEnabled.mutate({ id: u.id, value })}
          aria-label={v ? 'Khóa tài khoản' : 'Mở khóa tài khoản'}
        />
      ),
    },
    ...(isStaff
      ? [
          {
            title: '2FA / Kích hoạt',
            key: 'mfa',
            width: 190,
            render: (_: unknown, u: UserResponse) =>
              u.role !== 'DOCTOR' ? (
                <span style={{ color: 'var(--ms-ink-soft)' }}>—</span>
              ) : (
                <Space size={6} wrap>
                  {u.activationRequired ? (
                    <Tag color="warning">Chờ kích hoạt</Tag>
                  ) : u.totpEnabled ? (
                    <Tag color="success" icon={<SafetyCertificateOutlined />}>
                      2FA Bật
                    </Tag>
                  ) : (
                    <Tag>Chưa bật 2FA</Tag>
                  )}
                  <Popconfirm
                    title={`Cấp lại Mã kích hoạt & đặt lại 2FA cho ${u.fullName}?`}
                    description="Toàn bộ thiết bị ghi nhớ 30 ngày và cấu hình 2FA cũ sẽ bị thu hồi."
                    okText="Cấp lại mã"
                    cancelText="Hủy"
                    onConfirm={() => resetDoctorAuth.mutate(u.id)}
                  >
                    <Tooltip title="Cấp lại mã kích hoạt / đặt lại 2FA">
                      <Button
                        type="text"
                        size="small"
                        icon={<KeyOutlined />}
                        loading={resetDoctorAuth.isPending && resetDoctorAuth.variables === u.id}
                        aria-label={`Cấp lại mã kích hoạt cho ${u.fullName}`}
                      />
                    </Tooltip>
                  </Popconfirm>
                </Space>
              ),
          },
        ]
      : []),
    {
      title: 'Hồ sơ',
      key: 'profile',
      width: 80,
      align: 'center',
      render: (_, u) => (
        <Button type="text" icon={<SolutionOutlined />} onClick={() => setViewing(u)} aria-label={`Xem hồ sơ ${u.fullName}`} />
      ),
    },
  ]

  return (
    <div className="admin-page">
      <div className="admin-head">
        <h1>{TITLE[group]}</h1>
        {isStaff && (
          <Space wrap>
            <Badge count={pendingRecovery.data ?? 0} size="small">
              <Button icon={<AlertOutlined />} onClick={() => setRecoveryModalOpen(true)}>
                Khôi phục 2FA Bác sĩ
              </Button>
            </Badge>
            <Button type="primary" icon={<PlusOutlined />} onClick={openCreate}>
              Tạo tài khoản
            </Button>
          </Space>
        )}
      </div>

      <div className="admin-toolbar">
        <Input.Search
          id="staff-search"
          allowClear
          placeholder={isStaff ? 'Tìm theo họ tên, email, tên đăng nhập, SĐT' : 'Tìm theo họ tên, email, số điện thoại'}
          style={{ width: 360, maxWidth: '100%' }}
          onSearch={(v) => setQ(v.trim())}
        />
        {isStaff && (
          <Select
            id="staff-role-filter"
            allowClear
            placeholder="Tất cả vai trò"
            style={{ width: 200 }}
            value={role}
            onChange={(v) => setRole(v)}
            options={STAFF_ROLES.map((k) => ({ value: k, label: ROLE_LABEL[k] }))}
          />
        )}
        <Button icon={<ReloadOutlined />} onClick={() => refetch()}>Tải lại</Button>
      </div>

      <div className="admin-scroll">
        <Table
          rowKey="id"
          columns={columns}
          dataSource={rows}
          loading={isFetching && !isFetchingNextPage}
          pagination={false}
          scroll={{ x: 'max-content' }}
          rowClassName="admin-row-clickable"
          onRow={(u) => ({
            // Bấm vào dòng mở hồ sơ; bỏ qua khi bấm vào công tắc, ô chọn vai trò, nút
            onClick: (e) => {
              if ((e.target as HTMLElement).closest('button, .ant-switch, .ant-select, a, input')) return
              setViewing(u)
            },
          })}
        />
        <div ref={sentinel} className="admin-list-end">
          {isFetchingNextPage ? <Spin size="small" /> : data && `${rows.length} / ${data.pages[0].page.totalElements} tài khoản`}
        </div>
      </div>

      {isStaff ? (
        <StaffProfileDialog user={viewing} onClose={() => setViewing(null)} />
      ) : (
        <PatientProfileDialog user={viewing} onClose={() => setViewing(null)} />
      )}

      <Modal
        title="Tạo tài khoản nhân viên"
        open={creating}
        width={560}
        okText="Tạo tài khoản"
        cancelText="Hủy"
        confirmLoading={create.isPending}
        onOk={() => form.submit()}
        onCancel={() => setCreating(false)}
        destroyOnClose
      >
        <Form
          form={form}
          name="staff"
          layout="vertical"
          requiredMark={false}
          onFinish={(v) => create.mutate({ ...v, username: v.username || undefined, phone: v.phone || undefined })}
          style={{ marginTop: 16 }}
        >
          <Form.Item name="role" label="Vai trò" htmlFor="staff_role_0" rules={[{ required: true }]}>
            <Radio.Group
              name="role"
              optionType="button"
              buttonStyle="solid"
              options={STAFF_ROLES.map((r, i) => ({ value: r, label: ROLE_LABEL[r], id: `staff_role_${i}` }))}
            />
          </Form.Item>
          <Form.Item name="fullName" label="Họ và tên" rules={[{ required: true, whitespace: true, message: 'Nhập họ và tên' }, { max: 120 }]}>
            <Input placeholder="BS. Nguyễn Văn A" />
          </Form.Item>
          <div className="auth-row">
            <Form.Item name="email" label="Email" rules={[{ required: true, type: 'email', message: 'Nhập email hợp lệ' }]}>
              <Input placeholder="ten@phongkham.vn" />
            </Form.Item>
            <Form.Item
              name="username"
              label="Tên đăng nhập"
              tooltip="Không bắt buộc. Nhân viên đăng nhập được bằng email hoặc tên này."
              rules={[{ pattern: /^[a-zA-Z0-9._-]{3,50}$/, message: '3–50 ký tự: chữ, số, dấu chấm, gạch' }]}
            >
              <Input placeholder="bs.nguyenvana" />
            </Form.Item>
          </div>
          <div className="auth-row">
            <Form.Item name="phone" label="Số điện thoại" rules={[{ pattern: /^0\d{9}$/, message: '10 số, bắt đầu bằng 0' }]}>
              <Input placeholder="Không bắt buộc" maxLength={10} />
            </Form.Item>
            <Form.Item label="Mật khẩu tạm" required>
              <div style={{ display: 'flex', gap: 8 }}>
                <Form.Item name="password" noStyle rules={[{ required: true, message: 'Nhập mật khẩu' }, { min: 8, message: 'Ít nhất 8 ký tự' }]}>
                  <Input />
                </Form.Item>
                <Button onClick={() => form.setFieldsValue({ password: randomPassword() })}>Tạo mới</Button>
              </div>
            </Form.Item>
          </div>
        </Form>
      </Modal>
      <Modal
        title="Yêu cầu khôi phục mật khẩu / mất thiết bị 2FA từ Bác sĩ"
        open={recoveryModalOpen}
        width={820}
        footer={<Button onClick={() => setRecoveryModalOpen(false)}>Đóng</Button>}
        onCancel={() => setRecoveryModalOpen(false)}
      >
        <Alert
          type="info"
          showIcon
          style={{ marginBottom: 12 }}
          message="Xác minh trực tiếp danh tính bác sĩ trước khi bấm 'Cấp lại mã kích hoạt'. Thao tác này sẽ thu hồi TOTP cũ và toàn bộ thiết bị 30 ngày."
        />
        <Table<DoctorRecoveryRow>
          rowKey="id"
          size="small"
          loading={recoveryList.isFetching}
          dataSource={recoveryList.data ?? []}
          pagination={{ pageSize: 6, hideOnSinglePage: true }}
          columns={[
            {
              title: 'Bác sĩ',
              key: 'doc',
              width: 200,
              render: (_, r) => (
                <div>
                  <b>{r.fullName}</b> {r.doctorCode ? `(${r.doctorCode})` : ''}
                  <div style={{ fontSize: 12, color: 'var(--ms-ink-soft)' }}>
                    {r.username ?? r.email} · gửi lúc {dayjs(r.createdAt).format('DD/MM HH:mm')}
                  </div>
                </div>
              ),
            },
            { title: 'Lý do bác sĩ báo', dataIndex: 'reason' },
            {
              title: 'Trạng thái / Xử lý',
              key: 'action',
              width: 280,
              render: (_, r) =>
                r.status !== 'PENDING' ? (
                  <Tag color={r.status === 'RESOLVED' ? 'success' : 'default'}>
                    {r.status === 'RESOLVED' ? 'Đã cấp lại mã' : `Đã từ chối${r.handledNote ? `: ${r.handledNote}` : ''}`}
                  </Tag>
                ) : (
                  <div style={{ display: 'grid', gap: 6 }}>
                    <Space>
                      <Button
                        size="small"
                        type="primary"
                        loading={resolveRecovery.isPending}
                        onClick={() => resolveRecovery.mutate({ id: r.id, action: 'RESET' })}
                      >
                        Cấp lại mã kích hoạt
                      </Button>
                      <Button
                        size="small"
                        danger
                        loading={resolveRecovery.isPending}
                        onClick={() =>
                          resolveRecovery.mutate({
                            id: r.id,
                            action: 'DISMISS',
                            note: dismissNote[r.id] || 'Chưa xác minh được yêu cầu',
                          })
                        }
                      >
                        Từ chối
                      </Button>
                    </Space>
                    <Input
                      size="small"
                      placeholder="Ghi chú xác minh / lý do từ chối"
                      value={dismissNote[r.id] ?? ''}
                      onChange={(e) => setDismissNote((prev) => ({ ...prev, [r.id]: e.target.value }))}
                    />
                  </div>
                ),
            },
          ]}
        />
      </Modal>
    </div>
  )
}
