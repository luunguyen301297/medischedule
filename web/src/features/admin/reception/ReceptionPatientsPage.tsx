import { HistoryOutlined, PlusOutlined, ReloadOutlined } from '@ant-design/icons'
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { App, Button, Empty, Form, Input, Modal, Table, Tag } from 'antd'
import type { ColumnsType } from 'antd/es/table'
import dayjs from 'dayjs'
import { useState } from 'react'
import { errorMessage } from '@/shared/api/http'
import {
  CHANNEL_LABEL,
  STATUS_LABEL,
  type AppointmentRow,
  type AppointmentStatus,
  type PatientLite,
} from '../booking/api'
import { receptionDeskApi } from './api'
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
    mutationFn: (v: PatientFieldsModel) =>
      receptionDeskApi.createPatient(buildPatientRequest(v, v.phone?.trim() ?? '')),
    onSuccess: (created) => {
      message.success(`Đã tạo hồ sơ ${created.fullName} (${created.patientCode})`)
      setCreateOpen(false)
      createForm.resetFields()
      setPage(0)
      qc.invalidateQueries({ queryKey: ['reception'] })
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const columns: ColumnsType<PatientLite> = [
    {
      title: 'Mã BN',
      dataIndex: 'patientCode',
      width: 120,
      render: (code: string) => <Tag>{code}</Tag>,
    },
    {
      title: 'Bệnh nhân',
      key: 'patient',
      width: 240,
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
      title: 'Số điện thoại',
      dataIndex: 'phone',
      width: 135,
    },
    {
      title: 'CCCD',
      dataIndex: 'nationalId',
      width: 145,
      render: (v: string | null) => v || '—',
    },
    {
      title: 'BHYT',
      key: 'bhyt',
      width: 200,
      render: (_, p) =>
        p.bhytNumber ? (
          <div>
            <div>{p.bhytNumber}{p.bhytRate != null ? ` (${p.bhytRate}%)` : ''}</div>
            {p.bhytValidTo && <div className="appt-sub">Hạn {dayjs(p.bhytValidTo).format('DD/MM/YYYY')}</div>}
          </div>
        ) : (
          '—'
        ),
    },
    {
      title: 'Dị ứng',
      dataIndex: 'allergyNote',
      width: 180,
      render: (note: string | null) => (note ? <Tag color="error">{note}</Tag> : '—'),
    },
    {
      title: 'Thao tác',
      key: 'actions',
      width: 260,
      render: (_, p) => (
        <div className="rcp-actions rcp-actions-wide">
          <Button
            size="small"
            onClick={() => setEditingPatientId(p.id)}
            aria-label={`Sửa hồ sơ ${p.patientCode}`}
          >
            Cập nhật
          </Button>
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
          scroll={{ x: 'max-content' }}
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
        okText="Tạo hồ sơ"
        cancelText="Đóng"
        confirmLoading={createMut.isPending}
        onCancel={() => setCreateOpen(false)}
        onOk={() => createForm.submit()}
        destroyOnClose
      >
        <Form form={createForm} layout="vertical" requiredMark={false} onFinish={(v) => createMut.mutate(v)}>
          <PatientFormFields form={createForm} prefix="rcp-new-patient" />
        </Form>
      </Modal>

      <PatientQuickModal patientId={editingPatientId} onClose={() => setEditingPatientId(null)} />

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
          scroll={{ x: 'max-content' }}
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
