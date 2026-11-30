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

export interface PriceFilter { type?: ServiceType; specialtyId?: number; q?: string }

export const priceApi = {
  list: (f: PriceFilter) => http.get<PriceItem[]>('/admin/services', { params: f }).then((r) => r.data),
  create: (body: PriceRequest) => http.post<PriceItem>('/admin/services', body).then((r) => r.data),
  update: (id: number, body: PriceRequest) => http.put<PriceItem>(`/admin/services/${id}`, body).then((r) => r.data),
  setActive: (id: number, value: boolean) =>
    http.patch<PriceItem>(`/admin/services/${id}/active`, null, { params: { value } }).then((r) => r.data),
}
