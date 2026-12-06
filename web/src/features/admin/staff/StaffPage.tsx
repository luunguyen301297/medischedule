import { CopyOutlined, PlusOutlined, ReloadOutlined, SolutionOutlined } from '@ant-design/icons'
import { keepPreviousData, useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { App, Button, Form, Input, Modal, Radio, Select, Spin, Switch, Table, Tag, Typography } from 'antd'
import type { ColumnsType } from 'antd/es/table'
import { useEffect, useRef, useState } from 'react'
import { authApi, ROLE_LABEL, type Role, type UserResponse } from '@/features/auth'
import { errorCode, errorMessage, fieldErrors } from '@/shared/api/http'
import { STAFF_ROLES, usersApi, type CreateUserRequest, type UserGroup } from './api'
import PatientProfileDialog from './PatientProfileDialog'
import StaffProfileDialog from './StaffProfileDialog'

const ROLE_COLOR: Record<Role, string> = {
  ADMIN: 'geekblue',
  DOCTOR: 'blue',
  RECEPTIONIST: 'cyan',
  PHARMACIST: 'green',
  PATIENT: 'default',
  SUPPORT: 'purple',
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
  const [form] = Form.useForm<CreateUserRequest>()

  const { data: me } = useQuery({ queryKey: ['me'], queryFn: authApi.me })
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
  const create = useMutation({
    mutationFn: usersApi.create,
    onSuccess: (u, req) => {
      setCreating(false)
      form.resetFields()
      refresh()
      // Hiện thông tin đăng nhập một lần để admin gửi cho nhân viên
      modal.success({
        title: 'Đã tạo tài khoản',
        width: 460,
        content: (
          <div style={{ display: 'grid', gap: 6, marginTop: 8 }}>
            <div>{u.fullName} · {ROLE_LABEL[u.role]}</div>
            <div>Đăng nhập: <b>{u.username ?? u.email}</b></div>
            <div>
              Mật khẩu: <Typography.Text code copyable={{ icon: <CopyOutlined /> }}>{req.password}</Typography.Text>
            </div>
            <div>Hãy gửi thông tin này cho nhân viên. Mật khẩu sẽ không hiện lại.</div>
          </div>
        ),
      })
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
          <Button type="primary" icon={<PlusOutlined />} onClick={openCreate}>
            Tạo tài khoản
          </Button>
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
    </div>
  )
}
