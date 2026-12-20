import { http } from '@/shared/api/http'
import type { Page } from '../staff/api'
import type { AppointmentChannel, AppointmentRow, AppointmentStatus, PatientLite } from '../booking/api'

export type DoctorRequestStatus = 'PENDING' | 'SCHEDULED' | 'REJECTED' | 'CANCELLED'

export const DOCTOR_REQUEST_STATUS_LABEL: Record<DoctorRequestStatus, string> = {
  PENDING: 'Chờ xếp ca',
  SCHEDULED: 'Đã xếp ca',
  REJECTED: 'Đã từ chối',
  CANCELLED: 'Đã hủy',
}

export interface ReceptionPatientRequest {
  fullName: string
  dateOfBirth?: string | null
  gender?: string | null
  nationalId?: string | null
  phone: string
  address?: string | null
  bhytNumber?: string | null
  bhytValidTo?: string | null
  bhytRate?: number | null
  allergyNote?: string | null
}

export interface PatientAccountCreated {
  patientId: number
  patientCode: string
  userId: number
  fullName: string
  phone: string
  temporaryPassword: string
}

export interface CheckInRequest {
  doctorUserId?: number
  startTime?: string
  patient?: ReceptionPatientRequest
}

export interface WalkInRequest {
  workShiftId: number
  doctorUserId: number
  phone: string
  patientId?: number
  newPatient?: ReceptionPatientRequest
  patientPatch?: ReceptionPatientRequest
  symptoms?: string | null
}

export interface ReassignRequest {
  doctorUserId: number
  startTime?: string
}

export type ReorderQueueAction = 'UP' | 'DOWN' | 'TOP' | 'SET'

export interface ReorderQueueRequest {
  action: ReorderQueueAction
  targetQueueNumber?: number
}

export interface ShiftDoctorLoad {
  userId: number
  fullName: string
  specialtyId: number | null
  specialtyName: string | null
  roomName: string | null
  waitingCount: number
  inProgressCount: number
  doneCount: number
  activeTotal: number
  maxPatients: number
  minutesRemaining: number
  endingSoon: boolean
  overloaded: boolean
}

export interface QueueItem {
  appointmentId: number
  bookingCode: string
  queueNumber: number | null
  patientId: number
  patientCode: string
  patientName: string
  phone: string
  allergyNote: string | null
  channel: AppointmentChannel
  designated: boolean
  startAt: string | null
  checkedInAt: string | null
  waitedMinutes: number
  waitWarning: boolean
  status: AppointmentStatus
  symptoms: string | null
  callCount: number
  lastCalledAt: string | null
}

export interface DoctorQueueCard {
  doctorUserId: number
  doctorName: string
  specialtyId: number | null
  specialtyName: string | null
  roomName: string | null
  workShiftId: number
  workShiftName: string | null
  workShiftStart: string | null
  workShiftEnd: string | null
  waitingCount: number
  inProgressCount: number
  doneCount: number
  noShowCount: number
  items: QueueItem[]
}

export interface StaffDoctorRequestRow {
  id: number
  doctorUserId: number
  doctorName: string
  specialtyId: number | null
  specialtyName: string | null
  requestedDate: string
  workShiftId: number
  workShiftName: string
  workShiftStart: string
  workShiftEnd: string
  fullName: string
  phone: string
  symptoms: string | null
  status: DoctorRequestStatus
  rejectReason: string | null
  appointmentId: number | null
  bookingCode: string | null
  handledAt: string | null
  createdAt: string
}

export interface ScheduleDoctorRequestBody {
  date: string
  workShiftId: number
  doctorUserId: number
  startTime: string
  phone: string
  patientId?: number
  newPatient?: { fullName: string; dateOfBirth?: string | null; gender?: string | null }
}

export interface ShiftUnavailableAlert {
  id: number
  type: 'UNAVAILABLE'
  status: 'PENDING' | 'HANDLED' | 'CANCELLED'
  doctorStaffId: number
  doctorUserId: number | null
  doctorName: string
  specialtyName: string | null
  roomName: string | null
  workDate: string
  workShiftId: number | null
  workShiftName: string | null
  workShiftStart: string | null
  workShiftEnd: string | null
  reason: string
  decisionNote: string | null
  handledByName: string | null
  handledAt: string | null
  createdAt: string
  affectedAppointments: number
}

export const receptionDeskApi = {
  checkIn: (id: number, body?: CheckInRequest) =>
    http.post<AppointmentRow>(`/reception/appointments/${id}/check-in`, body ?? {}).then((r) => r.data),
  walkIn: (body: WalkInRequest) =>
    http.post<AppointmentRow>('/reception/walk-in', body).then((r) => r.data),
  markNoShow: (id: number) =>
    http.post<AppointmentRow>(`/reception/appointments/${id}/no-show`).then((r) => r.data),
  reassign: (id: number, body: ReassignRequest) =>
    http.post<AppointmentRow>(`/reception/appointments/${id}/reassign`, body).then((r) => r.data),
  reorderQueue: (id: number, body: ReorderQueueRequest) =>
    http.post<AppointmentRow>(`/reception/appointments/${id}/reorder-queue`, body).then((r) => r.data),
  shiftDoctors: (workShiftId: number, specialtyId?: number, date?: string) =>
    http.get<ShiftDoctorLoad[]>('/reception/shift-doctors', { params: { workShiftId, specialtyId, date } }).then((r) => r.data),
  queue: (workShiftId?: number, specialtyId?: number) =>
    http.get<DoctorQueueCard[]>('/reception/queue', { params: { workShiftId, specialtyId } }).then((r) => r.data),
  getPatient: (id: number) =>
    http.get<PatientLite>(`/reception/patients/${id}`).then((r) => r.data),
  updatePatient: (id: number, body: ReceptionPatientRequest) =>
    http.put<PatientLite>(`/reception/patients/${id}`, body).then((r) => r.data),
  doctorRequests: (params: { status?: DoctorRequestStatus; q?: string; page: number; size: number }) =>
    http.get<Page<StaffDoctorRequestRow>>('/reception/doctor-requests', {
      params: { ...params, q: params.q || undefined },
    }).then((r) => r.data),
  pendingDoctorRequestsCount: () =>
    http.get<{ count: number }>('/reception/doctor-requests/pending-count').then((r) => r.data.count),
  patientsSearch: (q: string, page = 0, size = 20) =>
    http
      .get<Page<PatientLite>>('/reception/patients/search', {
        params: { q: q || undefined, page, size },
      })
      .then((r) => r.data),
  createPatient: (body: ReceptionPatientRequest) =>
    http.post<PatientLite>('/reception/patients', body).then((r) => r.data),
  createPatientAccount: (patientId: number) =>
    http.post<PatientAccountCreated>(`/reception/patients/${patientId}/account`).then((r) => r.data),
  resetPatientPassword: (patientId: number) =>
    http.post<PatientAccountCreated>(`/reception/patients/${patientId}/account/reset-password`).then((r) => r.data),
  patientAppointments: (id: number, page = 0, size = 10) =>
    http
      .get<Page<AppointmentRow>>(`/reception/patients/${id}/appointments`, {
        params: { page, size },
      })
      .then((r) => r.data),
  scheduleDoctorRequest: (id: number, body: ScheduleDoctorRequestBody) =>
    http.post<StaffDoctorRequestRow>(`/reception/doctor-requests/${id}/schedule`, body).then((r) => r.data),
  rejectDoctorRequest: (id: number, reason: string) =>
    http.post<StaffDoctorRequestRow>(`/reception/doctor-requests/${id}/reject`, { reason }).then((r) => r.data),

  // R3: Điều phối khi bác sĩ báo bận đột xuất (D4)
  pendingShiftAlertsCount: () =>
    http.get<{ count: number }>('/reception/shift-alerts/pending-count').then((r) => r.data.count),
  shiftAlerts: (status?: string) =>
    http.get<ShiftUnavailableAlert[]>('/reception/shift-alerts', { params: status ? { status } : undefined }).then((r) => r.data),
  shiftAlertAppointments: (id: number) =>
    http.get<AppointmentRow[]>(`/reception/shift-alerts/${id}/appointments`).then((r) => r.data),
  reassignBookedOrCheckedIn: (appointmentId: number, body: ReassignRequest) =>
    http.post<AppointmentRow>(`/reception/appointments/${appointmentId}/reassign-booked`, body).then((r) => r.data),
  handleShiftAlert: (id: number, body?: { force?: boolean; note?: string }) =>
    http.post<ShiftUnavailableAlert>(`/reception/shift-alerts/${id}/handle`, body ?? {}).then((r) => r.data),
}

export type PaymentMethod = 'CASH' | 'QR' | 'CARD'
export type InvoiceStatus = 'UNPAID' | 'PAID' | 'REFUNDED'
export type AppointmentBillingStatus = 'NONE' | 'PARTIAL' | 'PAID' | 'REFUNDED'
export type MedicalServiceType = 'CONSULT' | 'LAB' | 'DESIGNATION_FEE'

export interface BillingSummary {
  totalAppointments: number
  unpaidCount: number
  paidCount: number
  totalRevenue: number
  cashRevenue: number
  qrRevenue: number
  cardRevenue: number
}

export interface CheckoutQueueRow {
  appointmentId: number
  bookingCode: string
  visitDate: string
  workShiftName: string | null
  queueNumber: number | null
  appointmentStatus: AppointmentStatus
  patientId: number | null
  patientCode: string | null
  patientName: string
  phone: string
  doctorName: string | null
  specialtyId: number | null
  specialtyName: string | null
  roomName: string | null
  designated: boolean
  remainingEstimate: number
  paidTotal: number
  invoiceCount: number
  latestInvoiceId: number | null
  latestInvoiceNo: string | null
  billingStatus: AppointmentBillingStatus
}

export interface CheckoutQueueResponse {
  date: string
  summary: BillingSummary
  items: CheckoutQueueRow[]
}

export interface BillingLinePreview {
  serviceId: number
  serviceName: string
  serviceType: MedicalServiceType
  quantity: number
  unitPrice: number
  amount: number
  source: string
}

export interface ServiceOption {
  id: number
  name: string
  type: MedicalServiceType
  specialtyId: number | null
  price: number
}

export interface PaidInvoiceLite {
  id: number
  invoiceNo: string
  einvoiceCode: string | null
  total: number
  insuranceAmount: number
  discountAmount: number
  payableAmount: number
  paymentMethod: PaymentMethod | null
  status: InvoiceStatus
  paidAt: string | null
}

export interface CheckoutPreview {
  appointmentId: number
  bookingCode: string
  visitDate: string
  workShiftName: string | null
  queueNumber: number | null
  appointmentStatus: AppointmentStatus
  patientId: number | null
  patientCode: string | null
  patientName: string
  phone: string
  address: string | null
  bhytNumber: string | null
  bhytValidTo: string | null
  bhytRate: number | null
  bhytActive: boolean
  doctorName: string | null
  specialtyId: number | null
  specialtyName: string | null
  roomName: string | null
  designated: boolean
  unpaidItems: BillingLinePreview[]
  invoices: PaidInvoiceLite[]
  suggestedTotal: number
  suggestedInsuranceAmount: number
  activeServices: ServiceOption[]
}

export interface CheckoutRequest {
  items: { serviceId: number; quantity: number }[]
  paymentMethod: PaymentMethod
  insuranceAmount: number
  discountAmount: number
  gatewayTxnId?: string
  note?: string
}

export interface InvoiceItemDto {
  id: number
  serviceId: number | null
  serviceName: string
  serviceType: MedicalServiceType | null
  quantity: number
  unitPrice: number
  amount: number
}

export interface InvoiceDetail {
  id: number
  invoiceNo: string
  einvoiceCode: string | null
  appointmentId: number | null
  bookingCode: string | null
  visitDate: string | null
  patientId: number | null
  patientCode: string | null
  patientName: string | null
  phone: string | null
  address: string | null
  bhytNumber: string | null
  doctorName: string | null
  specialtyName: string | null
  roomName: string | null
  total: number
  insuranceAmount: number
  discountAmount: number
  payableAmount: number
  paymentMethod: PaymentMethod | null
  gatewayTxnId: string | null
  status: InvoiceStatus
  cashierName: string | null
  paidAt: string | null
  createdAt: string | null
  note: string | null
  refundReason: string | null
  items: InvoiceItemDto[]
}

export const receptionBillingApi = {
  queue: (params?: { date?: string; status?: AppointmentBillingStatus; q?: string }) =>
    http
      .get<CheckoutQueueResponse>('/reception/billing/queue', {
        params: {
          date: params?.date || undefined,
          status: params?.status || undefined,
          q: params?.q || undefined,
        },
      })
      .then((r) => r.data),
  preview: (appointmentId: number) =>
    http.get<CheckoutPreview>(`/reception/billing/appointments/${appointmentId}/preview`).then((r) => r.data),
  checkout: (appointmentId: number, body: CheckoutRequest) =>
    http.post<InvoiceDetail>(`/reception/billing/appointments/${appointmentId}/checkout`, body).then((r) => r.data),
  invoiceDetail: (invoiceId: number) =>
    http.get<InvoiceDetail>(`/reception/billing/invoices/${invoiceId}`).then((r) => r.data),
  refund: (invoiceId: number, reason: string) =>
    http.post<InvoiceDetail>(`/reception/billing/invoices/${invoiceId}/refund`, { reason }).then((r) => r.data),
}
