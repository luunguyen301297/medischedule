import { Alert, Form, Input, Select, type FormInstance } from 'antd'
import dayjs from 'dayjs'
import type { PatientLite } from '../booking/api'
import type { ReceptionPatientRequest } from './api'

const GENDERS = ['Nam', 'Nữ', 'Khác']
const BHYT_RATES = [80, 95, 100]

export interface PatientFieldsModel {
  fullName?: string
  phone?: string
  dateOfBirth?: string
  gender?: string
  nationalId?: string
  address?: string
  bhytNumber?: string
  bhytValidTo?: string
  bhytRate?: number
  allergyNote?: string
}

export const toPatientFields = (p: PatientLite): PatientFieldsModel => ({
  fullName: p.fullName,
  phone: p.phone,
  dateOfBirth: p.dateOfBirth ?? undefined,
  gender: p.gender ?? undefined,
  nationalId: p.nationalId ?? undefined,
  address: p.address ?? undefined,
  bhytNumber: p.bhytNumber ?? undefined,
  bhytValidTo: p.bhytValidTo ?? undefined,
  bhytRate: p.bhytRate ?? undefined,
  allergyNote: p.allergyNote ?? undefined,
})

export const buildPatientRequest = (v: PatientFieldsModel, fallbackPhone?: string): ReceptionPatientRequest => ({
  fullName: (v.fullName ?? '').trim(),
  phone: (v.phone ?? fallbackPhone ?? '').trim(),
  dateOfBirth: v.dateOfBirth?.trim() || null,
  gender: v.gender || null,
  nationalId: v.nationalId?.trim() || null,
  address: v.address?.trim() || null,
  bhytNumber: v.bhytNumber?.trim().toUpperCase() || null,
  bhytValidTo: v.bhytValidTo?.trim() || null,
  bhytRate: v.bhytRate ?? null,
  allergyNote: v.allergyNote?.trim() || null,
})

interface Props {
  form: FormInstance
  prefix?: string
  hidePhone?: boolean
}

/** Khối ô nhập hành chính, BHYT (kèm cảnh báo hết hạn) và ghi chú dị ứng tại quầy Lễ tân (AC-11, AC-12). */
export default function PatientFormFields({ form, prefix = 'pt', hidePhone = false }: Props) {
  const bhytValidTo = Form.useWatch('bhytValidTo', form) as string | undefined
  const todayStr = dayjs().format('YYYY-MM-DD')
  const bhytExpired = !!bhytValidTo && bhytValidTo < todayStr

  return (
    <>
      <div className={hidePhone ? 'rcp-form-grid-3' : 'rcp-form-grid-2'}>
        <Form.Item
          name="fullName"
          label="Họ và tên"
          rules={[
            { required: true, whitespace: true, message: 'Nhập họ và tên' },
            { max: 120, message: 'Họ tên tối đa 120 ký tự' },
          ]}
        >
          <Input id={`${prefix}-fullName`} maxLength={120} placeholder="Nguyễn Văn A" />
        </Form.Item>

        {!hidePhone && (
          <Form.Item
            name="phone"
            label="Số điện thoại"
            rules={[
              { required: true, message: 'Nhập số điện thoại' },
              { pattern: /^0\d{9}$/, message: 'Số điện thoại gồm 10 số, bắt đầu bằng 0' },
            ]}
          >
            <Input id={`${prefix}-phone`} inputMode="numeric" maxLength={10} placeholder="09xxxxxxxx" />
          </Form.Item>
        )}

        <Form.Item name="dateOfBirth" label="Ngày sinh">
          <Input id={`${prefix}-dob`} type="date" />
        </Form.Item>

        <Form.Item name="gender" label="Giới tính">
          <Select
            id={`${prefix}-gender`}
            allowClear
            placeholder="Chọn"
            options={GENDERS.map((g) => ({ value: g, label: g }))}
          />
        </Form.Item>
      </div>

      <div className="rcp-form-grid-2">
        <Form.Item
          name="nationalId"
          label="Số CCCD"
          rules={[{ pattern: /^(\d{12})?$/, message: 'CCCD gồm đúng 12 chữ số' }]}
        >
          <Input id={`${prefix}-nationalId`} inputMode="numeric" maxLength={12} placeholder="12 chữ số (nếu có)" />
        </Form.Item>

        <Form.Item
          name="address"
          label="Địa chỉ"
          rules={[{ max: 255, message: 'Địa chỉ tối đa 255 ký tự' }]}
        >
          <Input id={`${prefix}-address`} maxLength={255} placeholder="Số nhà, đường, phường/xã..." />
        </Form.Item>
      </div>

      <div className="rcp-form-grid-3">
        <Form.Item
          name="bhytNumber"
          label="Số thẻ BHYT"
          rules={[{ pattern: /^([A-Za-z0-9]{10}|[A-Za-z0-9]{15})?$/, message: 'Nhập 10 hoặc 15 ký tự chữ-số' }]}
        >
          <Input id={`${prefix}-bhytNumber`} maxLength={15} placeholder="Mã 10 hoặc 15 ký tự" />
        </Form.Item>

        <Form.Item name="bhytValidTo" label="Hạn thẻ BHYT">
          <Input id={`${prefix}-bhytValidTo`} type="date" />
        </Form.Item>

        <Form.Item name="bhytRate" label="Mức hưởng BHYT (tùy chọn)">
          <Select
            id={`${prefix}-bhytRate`}
            allowClear
            placeholder="Chưa xác định"
            options={BHYT_RATES.map((r) => ({ value: r, label: `${r}%` }))}
          />
        </Form.Item>
      </div>

      {bhytExpired && (
        <Alert
          type="warning"
          showIcon
          className="rcp-alert-gap"
          message={`Thẻ BHYT đã hết hạn (${dayjs(bhytValidTo).format('DD/MM/YYYY')}) — vui lòng nhắc khách kiểm tra lại thẻ`}
        />
      )}

      <Form.Item
        name="allergyNote"
        label="Ghi chú dị ứng (thuốc / thức ăn / cơ địa)"
        rules={[{ max: 1000, message: 'Tối đa 1000 ký tự' }]}
      >
        <Input.TextArea
          id={`${prefix}-allergyNote`}
          rows={2}
          maxLength={1000}
          placeholder="Ví dụ: Dị ứng Penicillin, hải sản... (sẽ hiện cảnh báo nổi bật ở hàng đợi)"
        />
      </Form.Item>
    </>
  )
}
