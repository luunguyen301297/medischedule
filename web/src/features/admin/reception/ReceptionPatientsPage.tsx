import { HistoryOutlined, KeyOutlined, PlusOutlined, ReloadOutlined, UserAddOutlined } from '@ant-design/icons'
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { App, Button, Empty, Form, Input, Modal, Popconfirm, Table, Tag, Tooltip } from 'antd'
import type { ColumnsType } from 'antd/es/table'
import dayjs from 'dayjs'
import { useRef, useState } from 'react'
import { errorMessage } from '@/shared/api/http'
import {
  CHANNEL_LABEL,
  STATUS_LABEL,
  type AppointmentRow,
  type AppointmentStatus,
  type PatientLite,
} from '../booking/api'
import { receptionDeskApi, type PatientAccountCreated } from './api'
import PatientAccountCredentialsModal from './PatientAccountCredentialsModal'
import PatientFormFields, { buildPatientRequest, type PatientFieldsModel } from './PatientFormFields'
import PatientQuickModal from './PatientQuickModal'
import './reception.css'

const GENDER_LABEL: Record<string, string> = {
  NAM: 'Nam',
  NU: 'Nữ',
  KHAC: 'Khác',
}

const STATUS_TAG: Record<AppointmentStatus, string> = {
  BOOKED: 'processing',
  CHECKED_IN: 'warning',
  IN_PROGRESS: 'processing',
  DONE: 'success',
  CANCELLED: 'default',
  NO_SHOW: 'error',
}

/** Trang Hồ sơ bệnh nhân cho Lễ tân (/admin/reception-patients): tra cứu, tạo mới, cập nhật và xem lịch sử khám. */
export default function ReceptionPatientsPage() {
  const { message } = App.useApp()
  const qc = useQueryClient()

  const [q, setQ] = useState('')
  const [page, setPage] = useState(0)
  const [createOpen, setCreateOpen] = useState(false)
  const [editingPatientId, setEditingPatientId] = useState<number | null>(null)
  const [historyPatient, setHistoryPatient] = useState<PatientLite | null>(null)
  const [historyPage, setHistoryPage] = useState(0)
  const [createdAccount, setCreatedAccount] = useState<PatientAccountCreated | null>(null)
  const [credMode, setCredMode] = useState<'created' | 'reset'>('created')
  const createWithAccountRef = useRef(false)
  const [createForm] = Form.useForm<PatientFieldsModel>()

  const patientsQuery = useQuery({
    queryKey: ['reception', 'patients-search', q, page],
    queryFn: () => receptionDeskApi.patientsSearch(q, page, 20),
    placeholderData: keepPreviousData,
  })

  const historyQuery = useQuery({
    queryKey: ['reception', 'patient-appointments', historyPatient?.id, historyPage],
    queryFn: () => receptionDeskApi.patientAppointments(historyPatient!.id, historyPage, 10),
    enabled: !!historyPatient,
    placeholderData: keepPreviousData,
  })

  const createMut = useMutation({
    mutationFn: async ({ v, withAccount }: { v: PatientFieldsModel; withAccount: boolean }) => {
      const created = await receptionDeskApi.createPatient(buildPatientRequest(v, v.phone?.trim() ?? ''))
      if (!withAccount) {
        return { created, account: null as PatientAccountCreated | null, accountError: null as string | null }
      }
      try {
        const account = await receptionDeskApi.createPatientAccount(created.id)
        return { created, account, accountError: null as string | null }
      } catch (err) {
        return { created, account: null as PatientAccountCreated | null, accountError: errorMessage(err) }
      }
    },
    onSuccess: ({ created, account, accountError }) => {
      if (account) {
        message.success(`Đã tạo hồ sơ ${created.fullName} (${created.patientCode}) và cấp tài khoản`)
        setCredMode('created')
        setCreatedAccount(account)
      } else if (accountError) {
        message.warning(`Đã tạo hồ sơ ${created.patientCode}, nhưng chưa tạo được tài khoản: ${accountError}`)
      } else {
        message.success(`Đã tạo hồ sơ ${created.fullName} (${created.patientCode})`)
      }
      setCreateOpen(false)
      createForm.resetFields()
      setPage(0)
      qc.invalidateQueries({ queryKey: ['reception'] })
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const createAccountMut = useMutation({
    mutationFn: (patientId: number) => receptionDeskApi.createPatientAccount(patientId),
    onSuccess: (res) => {
      setCredMode('created')
      setCreatedAccount(res)
      qc.invalidateQueries({ queryKey: ['reception'] })
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const resetPasswordMut = useMutation({
    mutationFn: (patientId: number) => receptionDeskApi.resetPatientPassword(patientId),
    onSuccess: (res) => {
      setCredMode('reset')
      setCreatedAccount(res)
      qc.invalidateQueries({ queryKey: ['reception'] })
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const columns: ColumnsType<PatientLite> = [
    {
      title: 'Mã BN',
      dataIndex: 'patientCode',
      width: 96,
      render: (code: string) => <Tag>{code}</Tag>,
    },
    {
      title: 'Bệnh nhân',
      key: 'patient',
      render: (_, p) => (
        <div>
          <b>{p.fullName}</b>
          <div className="appt-sub">
            {[
              p.gender ? (GENDER_LABEL[p.gender] ?? p.gender) : null,
              p.dateOfBirth ? `Sinh ${dayjs(p.dateOfBirth).format('DD/MM/YYYY')}` : null,
            ]
              .filter(Boolean)
              .join(' · ') || 'Chưa cập nhật ngày sinh / giới tính'}
          </div>
        </div>
      ),
    },
    {
      title: 'SĐT & CCCD',
      key: 'contact',
      width: 145,
      render: (_, p) => (
        <div>
          <div>{p.phone}</div>
          <div className="appt-sub">{p.nationalId ? `CCCD: ${p.nationalId}` : 'CCCD: —'}</div>
        </div>
      ),
    },
    {
      title: 'BHYT & Dị ứng',
      key: 'bhyt',
      render: (_, p) => (
        <div>
          {p.bhytNumber ? (
            <div>
              <div>{p.bhytNumber}{p.bhytRate != null ? ` (${p.bhytRate}%)` : ''}</div>
              {p.bhytValidTo && <div className="appt-sub">Hạn {dayjs(p.bhytValidTo).format('DD/MM/YYYY')}</div>}
            </div>
          ) : (
            <span className="appt-sub">Không BHYT</span>
          )}
          {p.allergyNote && (
            <div style={{ marginTop: 4 }}>
              <Tag color="error" className="rcp-allergy-tag">Dị ứng: {p.allergyNote}</Tag>
            </div>
          )}
        </div>
      ),
    },
    {
      title: 'Tài khoản',
      key: 'account',
      width: 150,
      render: (_, p) =>
        p.ownerUserId ? (
          <div>
            <Tag color="success">Đã có TK</Tag>
            {p.accountEmail && <div className="appt-sub" style={{ wordBreak: 'break-word' }}>{p.accountEmail}</div>}
          </div>
        ) : p.phoneUsedByOtherAccount ? (
          <Tooltip title="Số điện thoại này đang dùng cho một tài khoản khác (người thân). Cập nhật sang SĐT riêng nếu khách cần tạo tài khoản độc lập.">
            <Tag color="warning">SĐT đã gắn TK khác</Tag>
          </Tooltip>
        ) : (
          <Tag>Chưa có TK</Tag>
        ),
    },
    {
      title: 'Thao tác',
      key: 'actions',
      width: 204,
      render: (_, p) => (
        <div className="rcp-actions rcp-actions-wide">
          <Button
            size="small"
            onClick={() => setEditingPatientId(p.id)}
            aria-label={`Sửa hồ sơ ${p.patientCode}`}
          >
            Cập nhật
          </Button>
          {p.ownerUserId ? (
            <Popconfirm
              title="Cấp lại mật khẩu tạm?"
              description={`Sinh mật khẩu mới 6 ký tự cho tài khoản SĐT ${p.phone}. Mật khẩu cũ hết hiệu lực.`}
              okText="Cấp lại MK"
              cancelText="Đóng"
              onConfirm={() => resetPasswordMut.mutate(p.id)}
            >
              <Button
                size="small"
                icon={<KeyOutlined />}
                loading={resetPasswordMut.isPending && resetPasswordMut.variables === p.id}
                aria-label={`Cấp lại mật khẩu ${p.patientCode}`}
              >
                Cấp lại MK
              </Button>
            </Popconfirm>
          ) : p.phoneUsedByOtherAccount ? (
            <Tooltip title="SĐT đã gắn với tài khoản khác. Đổi sang SĐT riêng trước khi tạo tài khoản.">
              <span>
                <Button size="small" icon={<UserAddOutlined />} disabled aria-label={`Tạo tài khoản ${p.patientCode}`}>
                  Tạo TK
                </Button>
              </span>
            </Tooltip>
          ) : (
            <Popconfirm
              title="Tạo tài khoản bằng SĐT?"
              description={`Đăng nhập bằng SĐT ${p.phone}, mật khẩu 6 ký tự ngẫu nhiên.`}
              okText="Tạo tài khoản"
              cancelText="Đóng"
              onConfirm={() => createAccountMut.mutate(p.id)}
            >
              <Button
                size="small"
                type="primary"
                ghost
                icon={<UserAddOutlined />}
                loading={createAccountMut.isPending && createAccountMut.variables === p.id}
                aria-label={`Tạo tài khoản ${p.patientCode}`}
              >
                Tạo TK
              </Button>
            </Popconfirm>
          )}
          <Button
            size="small"
            icon={<HistoryOutlined />}
            onClick={() => {
              setHistoryPage(0)
              setHistoryPatient(p)
            }}
            aria-label={`Lịch sử khám ${p.patientCode}`}
          >
            Lịch sử khám
          </Button>
        </div>
      ),
    },
  ]

  const historyColumns: ColumnsType<AppointmentRow> = [
    {
      title: 'Mã lịch',
      dataIndex: 'bookingCode',
      width: 110,
      render: (code: string) => <Tag>{code}</Tag>,
    },
    {
      title: 'Ngày / Ca khám',
      key: 'visit',
      width: 185,
      render: (_, a) => (
        <div>
          <b>{dayjs(a.visitDate).format('DD/MM/YYYY')}</b>
          <div className="appt-sub">
            {a.startAt ? dayjs(a.startAt).format('HH:mm') : a.workShiftName ?? '—'}
            {a.workShiftName && a.startAt ? ` · ${a.workShiftName}` : ''}
          </div>
        </div>
      ),
    },
    {
      title: 'Bác sĩ / Chuyên khoa',
      key: 'doctor',
      width: 210,
      render: (_, a) => (
        <div>
          <div>{a.doctorName ?? 'Chưa phân công'}</div>
          <div className="appt-sub">
            {[a.specialtyName, a.roomName ? `Phòng ${a.roomName}` : null].filter(Boolean).join(' · ')}
          </div>
        </div>
      ),
    },
    {
      title: 'Kênh / Trạng thái',
      key: 'status',
      width: 170,
      render: (_, a) => (
        <div>
          <Tag color={STATUS_TAG[a.status]}>{STATUS_LABEL[a.status]}</Tag>
          <div className="appt-sub">{CHANNEL_LABEL[a.channel]}{a.queueNumber ? ` · STT #${a.queueNumber}` : ''}</div>
        </div>
      ),
    },
    {
      title: 'Ghi chú / Triệu chứng',
      key: 'note',
      render: (_, a) => a.cancelReason ? `Hủy: ${a.cancelReason}` : a.symptoms || '—',
    },
  ]

  return (
    <div className="admin-page">
      <div className="admin-head">
        <div>
          <h1>Hồ sơ bệnh nhân</h1>
          <p>Tra cứu thông tin bệnh nhân theo tên, SĐT, CCCD hoặc mã bệnh nhân; tạo mới, cập nhật và xem lịch sử khám</p>
        </div>
      </div>

      <div className="admin-toolbar">
          <Input.Search
            id="rcp-patient-search"
            allowClear
            placeholder="Tìm theo tên, SĐT, CCCD, mã BN..."
            style={{ width: 320, maxWidth: '100%' }}
            onChange={(e) => {
              if (!e.target.value) {
                setQ('')
                setPage(0)
              }
            }}
            onSearch={(v) => {
              setQ(v.trim())
              setPage(0)
            }}
          />
          <Button icon={<ReloadOutlined />} onClick={() => patientsQuery.refetch()} loading={patientsQuery.isFetching}>
            Tải lại
          </Button>
          <Button
            type="primary"
            icon={<PlusOutlined />}
            style={{ marginLeft: 'auto' }}
            onClick={() => {
              createForm.resetFields()
              setCreateOpen(true)
            }}
          >
            Tạo hồ sơ mới
          </Button>
        </div>

      <div className="admin-scroll">
        <Table
          rowKey="id"
          size="small"
          className="booking-table"
          columns={columns}
          dataSource={patientsQuery.data?.content ?? []}
          loading={patientsQuery.isFetching}
          pagination={{
            current: page + 1,
            pageSize: 20,
            total: patientsQuery.data?.page.totalElements ?? 0,
            showSizeChanger: false,
            showTotal: (t) => `${t} hồ sơ`,
            onChange: (p) => setPage(p - 1),
          }}
          locale={{
            emptyText: (
              <Empty description={patientsQuery.isError ? errorMessage(patientsQuery.error) : 'Chưa tìm thấy hồ sơ bệnh nhân phù hợp'} />
            ),
          }}
        />
      </div>

      <Modal
        title="Tạo hồ sơ bệnh nhân mới"
        open={createOpen}
        width={640}
        centered
        onCancel={() => setCreateOpen(false)}
        footer={[
          <Button key="cancel" onClick={() => setCreateOpen(false)}>
            Đóng
          </Button>,
          <Button
            key="create-only"
            loading={createMut.isPending && !createWithAccountRef.current}
            onClick={() => {
              createWithAccountRef.current = false
              createForm.submit()
            }}
          >
            Chỉ tạo hồ sơ
          </Button>,
          <Button
            key="create-account"
            type="primary"
            icon={<UserAddOutlined />}
            loading={createMut.isPending && createWithAccountRef.current}
            onClick={() => {
              createWithAccountRef.current = true
              createForm.submit()
            }}
          >
            Tạo hồ sơ & Tài khoản
          </Button>,
        ]}
        destroyOnClose
      >
        <Form
          form={createForm}
          layout="vertical"
          requiredMark={false}
          onFinish={(v) => createMut.mutate({ v, withAccount: createWithAccountRef.current })}
        >
          <PatientFormFields form={createForm} prefix="rcp-new-patient" />
        </Form>
      </Modal>

      <PatientQuickModal patientId={editingPatientId} onClose={() => setEditingPatientId(null)} />
      <PatientAccountCredentialsModal
        account={createdAccount}
        mode={credMode}
        onClose={() => setCreatedAccount(null)}
      />

      <Modal
        title={historyPatient ? `Lịch sử khám · ${historyPatient.fullName} (${historyPatient.patientCode})` : 'Lịch sử khám'}
        open={!!historyPatient}
        width={880}
        centered
        footer={<Button onClick={() => setHistoryPatient(null)}>Đóng</Button>}
        onCancel={() => setHistoryPatient(null)}
        destroyOnClose
      >
        <Table
          rowKey="id"
          size="small"
          className="booking-table"
          columns={historyColumns}
          dataSource={historyQuery.data?.content ?? []}
          loading={historyQuery.isFetching}
          pagination={{
            current: historyPage + 1,
            pageSize: 10,
            total: historyQuery.data?.page.totalElements ?? 0,
            showSizeChanger: false,
            showTotal: (t) => `${t} lượt khám`,
            onChange: (p) => setHistoryPage(p - 1),
          }}
          locale={{
            emptyText: (
              <Empty description={historyQuery.isError ? errorMessage(historyQuery.error) : 'Bệnh nhân chưa có lịch sử khám'} />
            ),
          }}
        />
      </Modal>
    </div>
  )
}
