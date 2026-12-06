import { useQuery, useQueryClient } from '@tanstack/react-query'
import { App, Form, Input, Select, Spin, Switch } from 'antd'
import { useEffect, useState } from 'react'
import type { UserResponse } from '@/features/auth'
import { errorCode, errorMessage } from '@/shared/api/http'
import { specialtyApi } from '../specialty/api'
import { profilesApi, type StaffProfile, type StaffProfileRequest } from './api'
import { applyError, blank, cell, dash, InfoTable, ProfileModal, type Row } from './profileShared'
import StaffDocumentsSection from './StaffDocumentsSection'
import StaffProfileHeader from './StaffProfileHeader'

interface Values {
  profile: StaffProfileRequest
}

const profileValues = (p: StaffProfile | undefined): StaffProfileRequest => ({
  specialtyId: p?.specialtyId ?? null,
  degree: p?.degree ?? '',
  licenseNo: p?.licenseNo ?? '',
  acceptsDesignation: p?.acceptsDesignation ?? false,
  active: p?.active ?? true,
  avatarUrl: p?.avatarUrl ?? null,
})

const toRequest = (v: StaffProfileRequest): StaffProfileRequest => ({
  specialtyId: v.specialtyId ?? null,
  degree: blank(v.degree),
  licenseNo: blank(v.licenseNo),
  acceptsDesignation: !!v.acceptsDesignation,
  active: !!v.active,
  avatarUrl: blank(v.avatarUrl),
})

/**
 * Hồ sơ nhân viên: phần đầu (ảnh, vai trò, tình trạng), nhóm Chuyên môn (bác sĩ) và nhóm Chứng chỉ & bằng cấp.
 * Một nút Sửa, sửa tại chỗ phần đầu và nhóm Chuyên môn; giấy tờ thêm/xoá độc lập.
 */
export default function StaffProfileDialog({ user, onClose }: { user: UserResponse | null; onClose: () => void }) {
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

  const isDoctor = current?.role === 'DOCTOR'
  const key = ['admin-staff-profile', current?.id]
  const { data, isLoading, error } = useQuery({
    queryKey: key,
    queryFn: () => profilesApi.staff(current!.id),
    enabled: !!current,
    retry: false,
  })
  const noProfile = errorCode(error) === 'STAFF_PROFILE_NOT_FOUND'
  const { data: specialties } = useQuery({ queryKey: ['admin-specialties'], queryFn: specialtyApi.list, enabled: editing && isDoctor })

  const startEdit = () => {
    form.setFieldsValue({ profile: profileValues(data) })
    setEditing(true)
  }

  const save = async () => {
    const v = form.getFieldsValue(true) as Values
    setSaving(true)
    const req = toRequest(v.profile)
    // Chưa có hồ sơ và không đổi gì thì không tạo hồ sơ rỗng
    if (data || JSON.stringify(req) !== JSON.stringify(toRequest(profileValues(undefined)))) {
      try {
        qc.setQueryData(key, await profilesApi.saveStaff(current!.id, req))
      } catch (e) {
        setSaving(false)
        return applyError(form, e, { LICENSE_EXISTS: 'licenseNo', SPECIALTY_NOT_FOUND: 'specialtyId' }, ['profile'], message.error)
      }
    }
    setSaving(false)
    setEditing(false)
    message.success('Đã lưu hồ sơ')
  }

  // Nhóm Chuyên môn: chỉ bác sĩ
  const professionalRows: Row[] = [
    {
      key: 'specialty',
      label: 'Chuyên khoa',
      view: dash(data?.specialtyName),
      edit: cell(
        ['profile', 'specialtyId'],
        <Select
          allowClear
          placeholder="Chưa có khoa"
          loading={!specialties}
          options={specialties?.filter((s) => s.active || s.id === data?.specialtyId).map((s) => ({ value: s.id, label: s.name }))}
        />,
      ),
    },
    { key: 'degree', label: 'Học hàm / học vị', view: dash(data?.degree), edit: cell(['profile', 'degree'], <Input placeholder="ThS, BSCKI..." aria-label="Học hàm / học vị" />, [{ max: 50 }]) },
    { key: 'license', label: 'Số chứng chỉ hành nghề', view: dash(data?.licenseNo), edit: cell(['profile', 'licenseNo'], <Input aria-label="Số chứng chỉ hành nghề" />, [{ max: 30 }]) },
    {
      key: 'designation',
      label: 'Nhận chỉ định đích danh',
      view: data?.acceptsDesignation ? 'Có' : 'Không',
      edit: cell(['profile', 'acceptsDesignation'], <Switch />, undefined, { valuePropName: 'checked' }),
    },
  ]

  return (
    <ProfileModal
      title={current ? `Hồ sơ nhân viên · ${current.fullName}` : 'Hồ sơ nhân viên'}
      open={!!user}
      width={720}
      editing={editing}
      saving={saving}
      onClose={onClose}
      onEdit={startEdit}
      onCancelEdit={() => setEditing(false)}
      onSave={() => form.submit()}
    >
      {current &&
        (isLoading ? (
          <Spin />
        ) : error && !noProfile ? (
          <div>{errorMessage(error)}</div>
        ) : (
          <div className="staff-profile">
            <Form form={form} name={`staff-profile-${current.id}`} onFinish={save} requiredMark={false} className="staff-profile-form">
              <StaffProfileHeader user={current} profile={data} editing={editing} />
              {isDoctor && (
                <section className="staff-profile-group" aria-labelledby={`staff-pro-${current.id}`}>
                  <div className="staff-profile-group-head">
                    <h3 id={`staff-pro-${current.id}`}>Chuyên môn</h3>
                  </div>
                  <InfoTable rows={professionalRows} editing={editing} column={{ xs: 1, sm: 2, md: 2, lg: 2, xl: 2, xxl: 2 }} />
                </section>
              )}
            </Form>
            {/* Ngoài form hồ sơ: thêm/xoá giấy tờ có hiệu lực ngay, không theo Sửa/Lưu */}
            <StaffDocumentsSection userId={current.id} hasProfile={!!data} />
          </div>
        ))}
    </ProfileModal>
  )
}
