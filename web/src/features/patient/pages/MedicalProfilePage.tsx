import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Alert, App, Button, DatePicker, Empty, Form, Input, Select, Spin } from 'antd'
import dayjs, { type Dayjs } from 'dayjs'
import { useState } from 'react'
import { useNavigate } from 'react-router'
import { errorCode, errorMessage, fieldErrors } from '@/shared/api/http'
import { MY_PROFILE_KEY, patientApi, SUMMARY_KEY, type MedicationReminderItem, type MyProfile } from '../api'
import RecordSummaryTabs from '../components/RecordSummaryTabs'
import { BOOKING_PATH, dmy } from '../labels'

const GENDERS = ['Nam', 'Nữ', 'Khác'].map((g) => ({ value: g, label: g }))
const missing = <span className="pt-muted">Chưa cập nhật</span>

interface FormValues {
  fullName: string
  dateOfBirth: Dayjs | null
  gender: string | null
  phone: string
  nationalId: string
  address: string
  bhytNumber: string
  bhytValidTo: Dayjs | null
  allergyNote: string
}

const today = () => dayjs().format('YYYY-MM-DD')

const REMINDER_OPTIONS = Array.from({ length: 48 }, (_, i) => {
  const h = String(Math.floor(i / 2)).padStart(2, '0')
  const m = i % 2 === 0 ? '00' : '30'
  const value = `${h}:${m}`
  return { value, label: value }
})

/**
 * Tab "Hồ sơ bệnh án" (patient-medical-profile): thông tin cá nhân bệnh nhân tự xem / sửa + tổng hợp bệnh án đã ký kèm biểu đồ.
 */
export default function MedicalProfilePage() {
  const navigate = useNavigate()
  const profile = useQuery({ queryKey: MY_PROFILE_KEY, queryFn: patientApi.myProfile })
  const summary = useQuery({ queryKey: SUMMARY_KEY, queryFn: patientApi.summary, enabled: !!profile.data })

  if (profile.isLoading) return <Spin className="pt-center" />
  if (profile.isError) return <Alert type="error" showIcon message={errorMessage(profile.error)} />

  return (
    <div className="pt-page">
      <div className="pt-head"><div><h1>Hồ sơ bệnh án</h1><p className="pt-muted">Thông tin cá nhân của bạn và tổng hợp các lần khám đã có bệnh án bác sĩ đã ký.</p></div></div>
      {!profile.data ? (
        <section className="pt-card pt-section">
          <Empty description="Hồ sơ được tạo khi bạn đặt lịch khám lần đầu"><Button type="primary" size="large" onClick={() => navigate(BOOKING_PATH)}>Đặt lịch khám</Button></Empty>
        </section>
      ) : (
        <>
          <ProfileCard p={profile.data} />
          <MedicationReminders />
          <section className="pt-card pt-section" aria-labelledby="sum-title">
            <h2 id="sum-title" className="pt-h2">Tổng hợp bệnh án</h2>
            {summary.isLoading ? <Spin className="pt-center" /> : summary.isError ? <Alert type="error" showIcon message={errorMessage(summary.error)} /> : summary.data && summary.data.diagnoses.length > 0 ? <RecordSummaryTabs data={summary.data} /> : <Empty description="Chưa có lần khám nào" />}
          </section>
        </>
      )}
    </div>
  )
}

function ProfileCard({ p }: { p: MyProfile }) {
  const [editing, setEditing] = useState(false)
  return (
    <section className="pt-card pt-section" aria-labelledby="pf-title">
      <div className="pt-section-head"><h2 id="pf-title" className="pt-h2">Thông tin cá nhân</h2>{!editing && <Button onClick={() => setEditing(true)}>Cập nhật thông tin</Button>}</div>
      {editing ? <ProfileForm p={p} onDone={() => setEditing(false)} /> : <ProfileView p={p} />}
    </section>
  )
}

function ProfileView({ p }: { p: MyProfile }) {
  const expired = !!p.bhytValidTo && p.bhytValidTo < today()
  const v = (x: string | null | undefined) => x || missing
  return (
    <dl className="pt-kv">
      <div><dt>Mã bệnh nhân</dt><dd>{p.patientCode}</dd></div>
      <div><dt>Họ và tên</dt><dd>{p.fullName}</dd></div>
      <div><dt>Ngày sinh</dt><dd>{p.dateOfBirth ? dmy(p.dateOfBirth) : missing}</dd></div>
      <div><dt>Giới tính</dt><dd>{v(p.gender)}</dd></div>
      <div><dt>Số điện thoại</dt><dd>{v(p.phone)}</dd></div>
      <div><dt>CCCD</dt><dd>{v(p.nationalId)}</dd></div>
      <div className="pt-kv-wide"><dt>Địa chỉ</dt><dd>{v(p.address)}</dd></div>
      <div><dt>Số thẻ BHYT</dt><dd>{v(p.bhytNumber)}</dd></div>
      <div><dt>Hạn thẻ BHYT</dt><dd>{p.bhytValidTo ? dmy(p.bhytValidTo) : missing}{expired && <span className="pt-expired"> · Hết hạn</span>}</dd></div>
      <div><dt>Mức hưởng BHYT</dt><dd>{p.bhytRate != null ? `${p.bhytRate}%` : p.bhytNumber ? <span className="pt-muted">Chờ quầy xác nhận</span> : missing}</dd></div>
      <div className="pt-kv-wide"><dt>Dị ứng</dt><dd>{p.allergyNote ? <span className="pt-allergy">{p.allergyNote}</span> : missing}</dd></div>
    </dl>
  )
}

const blank = (s: string | null | undefined) => (s && s.trim() ? s.trim() : null)
const FIELD_OF_CODE: Record<string, keyof FormValues> = { PHONE_EXISTS: 'phone', NATIONAL_ID_EXISTS: 'nationalId' }

function ProfileForm({ p, onDone }: { p: MyProfile; onDone: () => void }) {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [form] = Form.useForm<FormValues>()
  const save = useMutation({
    mutationFn: (v: FormValues) => patientApi.updateMyProfile({
      fullName: v.fullName.trim(), dateOfBirth: v.dateOfBirth ? v.dateOfBirth.format('YYYY-MM-DD') : null,
      gender: v.gender ?? null, phone: v.phone.trim(), nationalId: blank(v.nationalId), address: blank(v.address),
      bhytNumber: blank(v.bhytNumber)?.toUpperCase() ?? null, bhytValidTo: v.bhytValidTo ? v.bhytValidTo.format('YYYY-MM-DD') : null,
      allergyNote: blank(v.allergyNote),
    }),
    onSuccess: (saved) => { qc.setQueryData(MY_PROFILE_KEY, saved); qc.invalidateQueries({ queryKey: ['patient', 'records'] }); qc.invalidateQueries({ queryKey: ['patient', 'record'] }); qc.invalidateQueries({ queryKey: ['me'] }); message.success('Đã cập nhật hồ sơ'); onDone() },
    onError: (e) => { const fields = fieldErrors(e); const byCode = FIELD_OF_CODE[errorCode(e) ?? '']; if (fields) form.setFields(Object.entries(fields).map(([name, err]) => ({ name: name as keyof FormValues, errors: [err] }))); else if (byCode) form.setFields([{ name: byCode, errors: [errorMessage(e)] }]); else message.error(errorMessage(e)) },
  })

  return (
    <Form<FormValues> form={form} layout="vertical" requiredMark={false} disabled={save.isPending} onFinish={(v) => save.mutate(v)} initialValues={{ fullName: p.fullName, dateOfBirth: p.dateOfBirth ? dayjs(p.dateOfBirth) : null, gender: p.gender, phone: p.phone ?? '', nationalId: p.nationalId ?? '', address: p.address ?? '', bhytNumber: p.bhytNumber ?? '', bhytValidTo: p.bhytValidTo ? dayjs(p.bhytValidTo) : null, allergyNote: p.allergyNote ?? '' }}>
      <div className="pt-form-grid">
        <Form.Item name="fullName" label="Họ và tên" rules={[{ required: true, whitespace: true, message: 'Vui lòng nhập họ và tên' }, { max: 120, message: 'Họ tên tối đa 120 ký tự' }]}><Input autoComplete="name" /></Form.Item>
        <Form.Item name="dateOfBirth" label="Ngày sinh"><DatePicker format="DD/MM/YYYY" className="pt-full" disabledDate={(d) => d.isAfter(dayjs(), 'day')} placeholder="dd/mm/yyyy" /></Form.Item>
        <Form.Item name="gender" label="Giới tính"><Select options={GENDERS} allowClear placeholder="Chọn giới tính" /></Form.Item>
        <Form.Item name="phone" label="Số điện thoại" extra="Cũng là số dùng để đăng nhập; đổi số thì đăng nhập lại bằng số mới." rules={[{ required: true, message: 'Nhập số điện thoại' }, { pattern: /^0\d{9}$/, message: 'Số điện thoại gồm 10 số, bắt đầu bằng 0' }]}><Input inputMode="tel" autoComplete="tel" maxLength={10} /></Form.Item>
        <Form.Item name="nationalId" label="CCCD" rules={[{ pattern: /^(\d{12})?$/, message: 'CCCD gồm 12 chữ số' }]}><Input inputMode="numeric" maxLength={12} /></Form.Item>
        <Form.Item name="address" label="Địa chỉ" rules={[{ max: 255, message: 'Địa chỉ tối đa 255 ký tự' }]}><Input autoComplete="street-address" /></Form.Item>
        <Form.Item name="bhytNumber" label="Số thẻ BHYT" extra="Đổi số thẻ thì mức hưởng sẽ được quầy xác nhận lại khi đến khám." rules={[{ pattern: /^([A-Za-z0-9]{10}|[A-Za-z0-9]{15})?$/, message: 'Số thẻ BHYT gồm 10 hoặc 15 ký tự chữ-số' }]}><Input maxLength={15} /></Form.Item>
        <Form.Item name="bhytValidTo" label="Hạn thẻ BHYT"><DatePicker format="DD/MM/YYYY" className="pt-full" placeholder="dd/mm/yyyy" /></Form.Item>
        <Form.Item label="Mức hưởng BHYT"><span className="pt-muted">{p.bhytRate != null ? `${p.bhytRate}% (quầy xác nhận)` : 'Quầy xác nhận khi bạn đến khám'}</span></Form.Item>
      </div>
      <Form.Item name="allergyNote" label="Dị ứng" rules={[{ max: 1000, message: 'Ghi chú dị ứng tối đa 1000 ký tự' }]}><Input.TextArea rows={3} placeholder="Ví dụ: dị ứng Penicillin, hải sản" showCount maxLength={1000} /></Form.Item>
      <div className="pt-actions"><Button onClick={onDone} disabled={save.isPending}>Hủy</Button><Button type="primary" htmlType="submit" loading={save.isPending}>Lưu</Button></div>
    </Form>
  )
}

function MedicationReminders() {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const reminders = useQuery({
    queryKey: ['patient', 'medication-reminders'],
    queryFn: patientApi.medicationReminders,
  })
  const save = useMutation({
    mutationFn: ({ item, times }: { item: MedicationReminderItem; times: string[] }) =>
      patientApi.putMedicationReminders(item.prescriptionItemId, times),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['patient', 'medication-reminders'] })
      message.success('Đã cập nhật giờ nhắc thuốc')
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  return (
    <section className="pt-card pt-section" aria-labelledby="med-reminder-title">
      <h2 id="med-reminder-title" className="pt-h2">Nhắc uống thuốc</h2>
      {reminders.isLoading ? <Spin /> : reminders.isError ? (
        <Alert type="error" showIcon message={errorMessage(reminders.error)} />
      ) : !reminders.data?.length ? (
        <Empty description="Hiện không có đơn thuốc đang trong thời gian nhắc" />
      ) : (
        <div className="pt-stack">
          {reminders.data.map((item) => (
            <div className="pt-card" key={item.prescriptionItemId}>
              <div className="pt-strong">{item.drugName}</div>
              {item.activeIngredient && <div className="pt-muted pt-small">{item.activeIngredient}</div>}
              <div className="pt-muted pt-small">Liều bác sĩ ghi: {item.dosage} · đến {dmy(item.courseEndsOn)}</div>
              <Select
                mode="multiple"
                aria-label={`Giờ nhắc ${item.drugName}`}
                placeholder="Chọn giờ nhắc"
                style={{ width: '100%', marginTop: 12 }}
                maxCount={8}
                options={REMINDER_OPTIONS}
                value={item.reminderTimes}
                disabled={save.isPending}
                onChange={(times) => save.mutate({ item, times })}
              />
            </div>
          ))}
        </div>
      )}
    </section>
  )
}
