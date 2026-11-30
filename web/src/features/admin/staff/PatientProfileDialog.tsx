import { DeleteOutlined, PlusOutlined } from '@ant-design/icons'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { App, Button, Empty, Form, Input, Select, Spin } from 'antd'
import { useEffect, useState } from 'react'
import type { UserResponse } from '@/features/auth'
import { errorMessage } from '@/shared/api/http'
import AvatarField, { AvatarView } from '@/shared/ui/AvatarField'
import { profilesApi, type PatientProfile, type PatientRequest } from './api'
import { applyError, blank, cell, dash, fmtDate, InfoTable, ProfileModal, type Row } from './profileShared'

const SOURCE_LABEL: Record<NonNullable<PatientProfile['source']>, string> = { GUEST: 'Khách đặt qua SĐT', APP: 'Ứng dụng', RECEPTION: 'Lễ tân' }
const GENDERS = ['Nam', 'Nữ', 'Khác']

/** Hồ sơ trong form; id/patientCode trống = hồ sơ mới thêm. */
type ProfileValues = PatientRequest & { id?: number; patientCode?: string; source?: PatientProfile['source'] }

interface Values {
  /** Hồ sơ đi khám duy nhất của tài khoản; undefined = chưa có và chưa bấm tạo */
  profile?: ProfileValues
}

const toRequest = (p: ProfileValues): PatientRequest => ({
  fullName: (p.fullName ?? '').trim(),
  dateOfBirth: blank(p.dateOfBirth),
  gender: blank(p.gender),
  nationalId: blank(p.nationalId),
  phone: (p.phone ?? '').trim(),
  address: blank(p.address),
  bhytNumber: blank(p.bhytNumber),
  bhytValidTo: blank(p.bhytValidTo),
  bhytRate: p.bhytRate ?? null,
  allergyNote: blank(p.allergyNote),
  avatarUrl: blank(p.avatarUrl),
})

const PROFILE_ERRORS = { NATIONAL_ID_EXISTS: 'nationalId', BHYT_RATE_INVALID: 'bhytRate' }

/** Các dòng của hồ sơ đi khám. */
function profileRows(p: ProfileValues): Row[] {
  const f = (name: string) => ['profile', name]
  return [
    { key: 'avatar', label: 'Ảnh', view: <AvatarView src={p.avatarUrl} />, edit: cell(f('avatarUrl'), <AvatarField />) },
    { key: 'fullName', label: 'Họ tên', view: p.fullName, edit: cell(f('fullName'), <Input />, [{ required: true, whitespace: true, message: 'Nhập họ tên' }, { max: 120 }]) },
    { key: 'dob', label: 'Ngày sinh', view: fmtDate(p.dateOfBirth), edit: cell(f('dateOfBirth'), <Input type="date" />) },
    { key: 'gender', label: 'Giới tính', view: dash(p.gender), edit: cell(f('gender'), <Select allowClear options={GENDERS.map((g) => ({ value: g, label: g }))} />) },
    {
      key: 'phone',
      label: 'Số điện thoại',
      view: dash(p.phone),
      edit: cell(f('phone'), <Input maxLength={10} />, [{ required: true, message: 'Nhập số điện thoại' }, { pattern: /^0\d{9}$/, message: '10 số, bắt đầu bằng 0' }]),
    },
    { key: 'nationalId', label: 'CCCD', view: dash(p.nationalId), edit: cell(f('nationalId'), <Input maxLength={12} />, [{ pattern: /^\d{12}$/, message: 'CCCD gồm 12 số' }]) },
    { key: 'address', label: 'Địa chỉ', view: dash(p.address), edit: cell(f('address'), <Input />, [{ max: 255 }]) },
    { key: 'bhytNumber', label: 'Số thẻ BHYT', view: dash(p.bhytNumber), edit: cell(f('bhytNumber'), <Input maxLength={15} />) },
    {
      key: 'bhytRate',
      label: 'Mức hưởng BHYT',
      view: p.bhytRate ? `${p.bhytRate}%` : '—',
      edit: cell(f('bhytRate'), <Select allowClear options={[80, 95, 100].map((r) => ({ value: r, label: `${r}%` }))} />),
    },
    { key: 'bhytValidTo', label: 'Hạn thẻ BHYT', view: fmtDate(p.bhytValidTo), edit: cell(f('bhytValidTo'), <Input type="date" />) },
    { key: 'allergy', label: 'Dị ứng', view: dash(p.allergyNote), edit: cell(f('allergyNote'), <Input.TextArea autoSize={{ minRows: 1, maxRows: 4 }} />) },
    ...(p.id ? [{ key: 'source', label: 'Nguồn tạo', view: p.source ? SOURCE_LABEL[p.source] : '—' }] : []),
  ]
}

const profileTitle = (p: ProfileValues) => (p.id ? `Hồ sơ đi khám · ${p.patientCode}` : 'Hồ sơ đi khám (mới)')

/** Hồ sơ bệnh nhân: một hồ sơ đi khám của tài khoản (mỗi tài khoản một hồ sơ); một nút Sửa, sửa tại chỗ. */
export default function PatientProfileDialog({ user, onClose }: { user: UserResponse | null; onClose: () => void }) {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [form] = Form.useForm<Values>()
  const [current, setCurrent] = useState(user)
  const [editing, setEditing] = useState(false)
  const [saving, setSaving] = useState(false)
  useEffect(() => {
    setCurrent(user)
    setEditing(false)
  }, [user])

  const key = ['admin-patient-profiles', current?.id]
  const { data, isLoading, error } = useQuery({
    queryKey: key,
    queryFn: () => profilesApi.patients(current!.id),
    enabled: !!current,
  })
  const own = data?.[0]
  const watched = Form.useWatch('profile', form) as ProfileValues | undefined

  const startEdit = () => {
    form.setFieldsValue({ profile: own ? { ...own } : undefined })
    setEditing(true)
  }

  const save = async () => {
    const p = (form.getFieldsValue(true) as Values).profile
    setSaving(true)
    // Chỉ lưu hồ sơ mới hoặc có thay đổi; tạo xong giữ id để bấm lưu lại không tạo trùng
    if (p && !(own && p.id === own.id && JSON.stringify(toRequest(p)) === JSON.stringify(toRequest(own)))) {
      try {
        const req = toRequest(p)
        const saved = p.id ? await profilesApi.updatePatient(p.id, req) : await profilesApi.createPatient({ ...req, ownerUserId: current!.id })
        form.setFieldValue('profile', { ...saved })
      } catch (e) {
        await qc.invalidateQueries({ queryKey: key })
        setSaving(false)
        return applyError(form, e, PROFILE_ERRORS, ['profile'], message.error)
      }
    }
    await qc.invalidateQueries({ queryKey: key })
    setSaving(false)
    setEditing(false)
    message.success('Đã lưu hồ sơ')
  }

  const editProfile = watched ?? (form.getFieldValue('profile') as ProfileValues | undefined)

  return (
    <ProfileModal
      title="Hồ sơ bệnh nhân"
      open={!!user}
      width={640}
      editing={editing}
      saving={saving}
      onClose={onClose}
      onEdit={startEdit}
      onCancelEdit={() => setEditing(false)}
      onSave={() => form.submit()}
    >
      {current && (
        <Form form={form} name={`patient-profile-${current.id}`} onFinish={save} requiredMark={false}>
          <div style={{ display: 'grid', gap: 16, marginTop: 12 }}>
            {isLoading ? (
              <Spin />
            ) : error ? (
              <div>{errorMessage(error)}</div>
            ) : editing ? (
              editProfile ? (
                <InfoTable
                  title={profileTitle(editProfile)}
                  extra={
                    !editProfile.id && (
                      <Button type="link" size="small" danger icon={<DeleteOutlined />} onClick={() => form.setFieldValue('profile', undefined)}>
                        Bỏ
                      </Button>
                    )
                  }
                  rows={profileRows(editProfile)}
                  editing
                />
              ) : (
                <div>
                  <Button icon={<PlusOutlined />} onClick={() => form.setFieldValue('profile', { fullName: current.fullName, phone: current.phone ?? '' })}>
                    Tạo hồ sơ đi khám
                  </Button>
                </div>
              )
            ) : own ? (
              <InfoTable title={profileTitle(own)} rows={profileRows(own)} editing={false} />
            ) : (
              <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Chưa có hồ sơ đi khám" />
            )}
          </div>
        </Form>
      )}
    </ProfileModal>
  )
}
