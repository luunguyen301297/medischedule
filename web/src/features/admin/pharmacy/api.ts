import { http } from '@/shared/api/http'

export interface DrugRow {
  id: number
  name: string
  activeIngredient: string
  unit: string
  salePrice: number
  minStock: number
  active: boolean
  availableQuantity: number
  lowStock: boolean
}

export interface BatchRow {
  id: number
  batchNo: string
  expiryDate: string
  quantity: number
  importPrice: number
  supplier: string | null
  receivedAt: string | null
  expired: boolean
}

export interface PrescriptionItemRow {
  id: number
  drugId: number
  drugName: string
  quantity: number
  dosage: string
  days: number
  substituteDrugId: number | null
  substituteDrugName: string | null
  substituteStatus: 'PENDING' | 'APPROVED' | 'REJECTED' | null
  intakeText: string | null
}

export interface SafetyWarning {
  type: string
  message: string
}

export interface PrescriptionRow {
  id: number
  appointmentId: number
  nationalRxCode: string | null
  status: 'DRAFT' | 'SIGNED' | 'DISPENSED'
  signedAt: string | null
  dispensedAt: string | null
  itemCount: number
}

export interface PrescriptionDetail {
  id: number
  appointmentId: number
  nationalRxCode: string | null
  status: 'DRAFT' | 'SIGNED' | 'DISPENSED'
  signedAt: string | null
  dispensedAt: string | null
  items: PrescriptionItemRow[]
  /** Cảnh báo tại lúc bác sĩ ký */
  warnings: SafetyWarning[]
  overrideReason: string | null
  aiReview: { status: string; signedWithoutAi: boolean; lateFindings: SafetyWarning[] }
}

export interface StockAlerts {
  lowStock: { id: number; name: string; availableQuantity: number; minStock: number }[]
  expiringSoon: BatchRow[]
  expired: BatchRow[]
}

export interface PurchaseRequestRow {
  id: number
  drugId: number
  drugName: string
  quantity: number
  note: string | null
  status: 'PENDING' | 'APPROVED' | 'REJECTED' | 'ORDERED' | 'CANCELLED'
  createdAt: string
}

export const pharmacyApi = {
  drugs: (q = '', active: boolean | undefined = true) =>
    http.get<DrugRow[]>('/pharmacy/drugs', { params: { q, active } }).then(r => r.data),
  batches: (drugId: number) =>
    http.get<BatchRow[]>(`/pharmacy/drugs/${drugId}/batches`).then(r => r.data),
  addBatch: (drugId: number, body: { batchNo: string; expiryDate: string; quantity: number; importPrice: number; supplier?: string }) =>
    http.post<BatchRow>(`/pharmacy/drugs/${drugId}/batches`, body).then(r => r.data),
  alerts: () => http.get<StockAlerts>('/pharmacy/stock/alerts').then(r => r.data),
  adjust: (body: { drugId: number; batchId?: number; changeQuantity: number; reason: string }) =>
    http.post('/pharmacy/stock-adjustments', body).then(r => r.data),
  purchases: () => http.get<PurchaseRequestRow[]>('/pharmacy/purchase-requests').then(r => r.data),
  purchase: (body: { drugId: number; quantity: number; note?: string }) =>
    http.post<PurchaseRequestRow>('/pharmacy/purchase-requests', body).then(r => r.data),
  prescriptions: (q = '', status = 'SIGNED') =>
    http.get<PrescriptionRow[]>('/pharmacy/prescriptions', { params: { q, status } }).then(r => r.data),
  dispensingHistory: () =>
    http.get<PrescriptionRow[]>('/pharmacy/prescriptions', { params: { status: 'DISPENSED' } }).then(r => r.data),
  prescription: (id: number) =>
    http.get<PrescriptionDetail>(`/pharmacy/prescriptions/${id}`).then(r => r.data),
  dispense: (id: number) =>
    http.post(`/pharmacy/prescriptions/${id}/dispense`).then(r => r.data),
  substitute: (prescriptionId: number, itemId: number, substituteDrugId: number) =>
    http.post(`/pharmacy/prescriptions/${prescriptionId}/items/${itemId}/substitutions`, { substituteDrugId }).then(r => r.data),
  overTheCounterSale: (body: { patientId?: number; items: { drugId: number; quantity: number }[] }) =>
    http.post('/pharmacy/over-the-counter/sales', body).then(r => r.data),
}
