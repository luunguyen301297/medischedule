import { http } from '@/shared/api/http'

export type ServiceType = 'CONSULT' | 'LAB' | 'DESIGNATION_FEE'

export const SERVICE_TYPE_LABEL: Record<ServiceType, string> = {
  CONSULT: 'Phí khám',
  LAB: 'Cận lâm sàng',
  DESIGNATION_FEE: 'Phí chỉ định bác sĩ',
}

/** Một dòng bảng giá; specialtyId null = dùng chung. */
export interface PriceItem {
  id: number
  name: string
  type: ServiceType
  specialtyId: number | null
  specialtyName: string | null
  /** VND, số nguyên */
  price: number
  active: boolean
}

export interface PriceRequest {
  name: string
  type: ServiceType
  specialtyId?: number | null
  price: number
}

/** others = true: chỉ tab Dịch vụ khác (cận lâm sàng + phí khám dùng chung). */
export interface PriceFilter { type?: ServiceType; specialtyId?: number; q?: string; others?: boolean }

/** Một dòng tab Theo chuyên khoa; giá null = Chưa khai báo. */
export interface SpecialtyFeeRow {
  specialtyId: number
  specialtyName: string
  specialtyActive: boolean
  consultFee: number | null
  designationFee: number | null
}

/** null = để trống (không thu khoản đó). */
export interface SpecialtyFeeRequest {
  consultFee: number | null
  designationFee: number | null
}

export const priceApi = {
  list: (f: PriceFilter) => http.get<PriceItem[]>('/admin/services', { params: f }).then((r) => r.data),
  create: (body: PriceRequest) => http.post<PriceItem>('/admin/services', body).then((r) => r.data),
  update: (id: number, body: PriceRequest) => http.put<PriceItem>(`/admin/services/${id}`, body).then((r) => r.data),
  setActive: (id: number, value: boolean) =>
    http.patch<PriceItem>(`/admin/services/${id}/active`, null, { params: { value } }).then((r) => r.data),
  bySpecialty: () => http.get<SpecialtyFeeRow[]>('/admin/services/by-specialty').then((r) => r.data),
  saveSpecialty: (specialtyId: number, body: SpecialtyFeeRequest) =>
    http.put<SpecialtyFeeRow>(`/admin/services/by-specialty/${specialtyId}`, body).then((r) => r.data),
}
