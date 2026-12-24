import { http } from '@/shared/api/http'

// Khu bệnh nhân (/me/*): Lịch hẹn của tôi, Lịch sử khám, Hồ sơ khám. Backend: /api/patient/**
// Ngày dạng 'YYYY-MM-DD', thời điểm ISO có múi giờ phòng khám (+07:00).

export type AppointmentStatus = 'BOOKED' | 'CHECKED_IN' | 'IN_PROGRESS' | 'DONE' | 'CANCELLED' | 'NO_SHOW'

export interface MyAppointment {
  id: number
  bookingCode: string
  visitDate: string
  workShiftName: string | null
  workShiftStart: string | null
  workShiftEnd: string | null
  /** null = chưa xếp bác sĩ / giờ */
  startAt: string | null
  status: AppointmentStatus
  channel: string
  designated: boolean
  designationFee: number | null
  doctorName: string | null
  specialtyName: string | null
  roomName: string | null
  queueNumber: number | null
  checkedInAt: string | null
  symptoms: string | null
  cancelReason: string | null
  cancelledAt: string | null
  createdAt: string | null
  /** null = đặt hộ không SĐT, chưa có hồ sơ (lễ tân tạo lúc check-in) */
  patientId: number | null
  patientName: string
  /** true = lịch của hồ sơ tài khoản; false = đặt hộ */
  forSelf: boolean
  /** Khớp MyPerson.key để lọc theo người khám */
  personKey: string
  /** Có bệnh án đã ký và hồ sơ thuộc tài khoản */
  hasRecord: boolean
  /** Server tính theo booking.cancel_before_hours; web không tự tính giờ */
  cancellable: boolean
  cancelDeadline: string | null
  /** Buổi / chuyên khoa / bác sĩ hiện tại, để hộp đổi lịch điền sẵn */
  workShiftId: number | null
  specialtyId: number | null
  doctorUserId: number | null
  /** Số lần đã đổi (tối đa 2) */
  rescheduleCount: number
  /** Đã đặt, còn hạn (cùng mốc với hủy) và còn lượt đổi */
  reschedulable: boolean
}

export interface RescheduleBody {
  date: string
  workShiftId: number
  specialtyId?: number
  doctorUserId?: number
}

/** Số lần đổi lịch tối đa (khớp backend). */
export const MAX_RESCHEDULES = 2

export interface MyPerson {
  key: string
  fullName: string
  forSelf: boolean
}

export interface MyAppointments {
  cancelBeforeHours: number
  people: MyPerson[]
  items: MyAppointment[]
}

export interface PatientCard {
  id: number
  patientCode: string
  fullName: string
  dateOfBirth: string | null
  gender: string | null
  bhytNumber: string | null
  bhytRate: number | null
  bhytValidTo: string | null
  bhytExpired: boolean
  allergyNote: string | null
}

export interface HistoryVisit {
  appointmentId: number
  visitDate: string
  workShiftName: string | null
  doctorName: string | null
  specialtyId: number | null
  specialtyName: string | null
  icd10Code: string | null
  diagnosis: string
  labCount: number
  rxItemCount: number
  /** null = không kê đơn */
  rxStatus: 'SIGNED' | 'DISPENSED' | null
  followUpDate: string | null
}

export interface PatientHistory {
  /** null = tài khoản chưa có hồ sơ */
  profile: PatientCard | null
  visitCount: number
  lastVisitDate: string | null
  visits: HistoryVisit[]
}

export interface VitalSigns {
  bp: string | null
  pulse: string | null
  temp: string | null
  spo2: string | null
  weight: string | null
}

export interface LabValue {
  code: string | null
  value: string | null
  unit: string | null
  refLow: string | null
  refHigh: string | null
  flag: 'HIGH' | 'LOW' | 'NORMAL' | null
}

export interface LabResult {
  id: number
  serviceName: string
  status: 'ORDERED' | 'DONE'
  resultAt: string | null
  resultText: string | null
  values: LabValue[]
  hasFile: boolean
}

export interface PrescriptionLine {
  drugName: string
  activeIngredient: string | null
  unit: string | null
  dosage: string
  days: number
  quantity: number
  substituted: boolean
  /** "Sáng, tối · trước ăn 30 phút"; null khi bác sĩ không ghi riêng */
  intakeText: string | null
}

export interface Prescription {
  nationalRxCode: string | null
  status: 'SIGNED' | 'DISPENSED'
  signedAt: string | null
  dispensedAt: string | null
  items: PrescriptionLine[]
}

export interface RecordDetail {
  signedAt: string
  visit: {
    appointmentId: number
    bookingCode: string
    visitDate: string
    workShiftName: string | null
    queueNumber: number | null
    doctorName: string | null
    specialtyName: string | null
    roomName: string | null
  }
  patient: PatientCard
  vitals: VitalSigns
  symptoms: string | null
  icd10Code: string | null
  diagnosis: string
  labOrders: LabResult[]
  /** null = không kê đơn */
  prescription: Prescription | null
  advice: string | null
  followUp: { date: string; bookingCode: string | null; canBook: boolean } | null
}

/** Đánh giá lượt khám đã gửi (chỉ đọc — không sửa / xoá). createdAt theo giờ phòng khám. */
export interface VisitReview {
  appointmentId: number
  serviceScore: number
  doctorScore: number
  comment: string | null
  createdAt: string
}

export interface CreateVisitReview {
  appointmentId: number
  serviceScore: number
  doctorScore: number
  comment?: string
}

/** Hồ sơ bệnh nhân đầy đủ của tài khoản (tab Hồ sơ bệnh án). bhytRate null + có số thẻ = chờ quầy xác nhận. */
export interface MyProfile {
  id: number
  patientCode: string
  fullName: string
  dateOfBirth: string | null
  gender: string | null
  nationalId: string | null
  phone: string | null
  address: string | null
  bhytNumber: string | null
  bhytValidTo: string | null
  bhytRate: number | null
  allergyNote: string | null
}

/** Bệnh nhân tự cập nhật: không có mã BN, mức hưởng BHYT (quầy xác nhận). Họ tên + SĐT đồng bộ sang tài khoản. */
export interface MyProfileBody {
  fullName: string
  dateOfBirth: string | null
  gender: string | null
  nationalId: string | null
  phone: string
  address: string | null
  bhytNumber: string | null
  bhytValidTo: string | null
  allergyNote: string | null
}

export interface SummaryDiagnosis {
  appointmentId: number
  visitDate: string
  specialtyName: string | null
  doctorName: string | null
  icd10Code: string | null
  diagnosis: string
  followUpDate: string | null
}

export interface SummaryMedication {
  appointmentId: number
  visitDate: string
  line: PrescriptionLine
}

/** Một giá trị xét nghiệm; backend trả cũ trước. */
export interface SummaryLab {
  appointmentId: number
  visitDate: string
  serviceName: string
  value: LabValue
}

export interface SummaryVitals {
  appointmentId: number
  visitDate: string
  vitals: VitalSigns
}

/** Tổng hợp bệnh án đã ký: diagnoses / medications mới nhất trước, labs / vitals cũ trước. */
export interface RecordSummary {
  diagnoses: SummaryDiagnosis[]
  medications: SummaryMedication[]
  labs: SummaryLab[]
  vitals: SummaryVitals[]
}

export interface MedicationReminderItem {
  prescriptionItemId: number
  appointmentId: number
  visitDate: string
  drugName: string
  activeIngredient: string | null
  dosage: string
  days: number
  courseEndsOn: string
  reminderTimes: string[]
  enabled: boolean
  intakeText: string | null
  /** Tính từ giờ ăn của bệnh nhân; rỗng khi đơn không có cách uống theo bữa */
  suggestedTimes: { time: string; label: string }[]
}

/** Giờ dạng HH:mm */
export interface MealTimes {
  breakfast: string
  lunch: string
  dinner: string
  bedtime: string
}

/** Loại file được mở trong tab mới; loại khác tải xuống (backend cũng chỉ trả inline cho 4 loại này). */
export const INLINE_FILE_TYPES = ['image/png', 'image/jpeg', 'image/webp', 'application/pdf']

export const patientApi = {
  appointments: () => http.get<MyAppointments>('/patient/appointments').then((r) => r.data),
  cancel: (id: number, reason: string) =>
    http.post<MyAppointment>(`/patient/appointments/${id}/cancel`, { reason }).then((r) => r.data),
  reschedule: (id: number, body: RescheduleBody) =>
    http.post<MyAppointment>(`/patient/appointments/${id}/reschedule`, body).then((r) => r.data),
  /** null = tài khoản chưa có hồ sơ (204) */
  myProfile: () => http.get<MyProfile | ''>('/patient/profiles/me').then((r) => r.data || null),
  updateMyProfile: (body: MyProfileBody) => http.put<MyProfile>('/patient/profiles/me', body).then((r) => r.data),
  summary: () => http.get<RecordSummary>('/patient/records/summary').then((r) => r.data),
  history: () => http.get<PatientHistory>('/patient/records').then((r) => r.data),
  visitReviews: () => http.get<VisitReview[]>('/patient/visit-reviews').then((r) => r.data),
  createVisitReview: (body: CreateVisitReview) =>
    http.post<VisitReview>('/patient/visit-reviews', body).then((r) => r.data),
  record: (appointmentId: number) => http.get<RecordDetail>(`/patient/records/${appointmentId}`).then((r) => r.data),
  /** File kết quả qua JWT (không dùng link công khai) */
  labFile: (appointmentId: number, labOrderId: number) =>
    http.get<Blob>(`/patient/records/${appointmentId}/lab-orders/${labOrderId}/file`, { responseType: 'blob' })
      .then((r) => r.data),
  medicationReminders: () => http.get<MedicationReminderItem[]>('/patient/medication-reminders').then((r) => r.data),
  mealTimes: () => http.get<MealTimes>('/patient/medication-reminders/meal-times').then((r) => r.data),
  putMealTimes: (body: MealTimes) =>
    http.put<MealTimes>('/patient/medication-reminders/meal-times', body).then((r) => r.data),
  putMedicationReminders: (prescriptionItemId: number, reminderTimes: string[]) =>
    http.put<MedicationReminderItem>(`/patient/medication-reminders/${prescriptionItemId}`, { reminderTimes }).then((r) => r.data),
}

export const APPOINTMENTS_KEY = ['patient', 'appointments'] as const
export const VISIT_REVIEWS_KEY = ['patient', 'visit-reviews'] as const
export const MY_PROFILE_KEY = ['patient', 'profile'] as const
export const SUMMARY_KEY = ['patient', 'summary'] as const
