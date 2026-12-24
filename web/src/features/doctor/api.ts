import { http } from '@/shared/api/http'

// ---------- Hàng đợi & Màn hình gọi số (D3) ----------

export interface ShiftOption {
  workShiftId: number
  name: string
  startTime: string
  endTime: string
}

export interface DoctorQueueItem {
  appointmentId: number
  bookingCode: string
  visitDate: string | null
  queueNumber: number | null
  patientId: number
  patientCode: string
  patientName: string
  phone: string
  allergyNote: string | null
  channel: string
  designated: boolean
  startAt: string | null
  checkedInAt: string | null
  startedAt: string | null
  finishedAt: string | null
  callCount: number
  lastCalledAt: string | null
  status: 'CHECKED_IN' | 'IN_PROGRESS' | 'DONE' | 'NO_SHOW'
  symptoms: string | null
  workShiftId: number | null
  workShiftName: string | null
  roomName: string | null
  specialtyId: number | null
  specialtyName: string | null
  hasSignedRecord: boolean
}

export interface DoctorQueueBoard {
  date: string
  doctorUserId: number
  doctorStaffId: number
  doctorName: string
  specialtyName: string | null
  shifts: ShiftOption[]
  waitingCount: number
  inProgressCount: number
  doneCount: number
  noShowCount: number
  items: DoctorQueueItem[]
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

export interface Slot {
  time: string
  available: boolean
}

export interface TransferDoctorOption {
  doctor: ShiftDoctorLoad
  availableSlots: Slot[]
}

export interface TransferOptionsResponse {
  appointmentId: number
  channel: string
  workShiftId: number
  workShiftName: string
  doctors: TransferDoctorOption[]
}

export interface DoctorTransferRequest {
  doctorUserId: number
  startTime?: string | null
  reason: string
}

export interface QueueDisplayEntry {
  appointmentId: number
  queueNumber: number | null
  patientName: string
  patientCode: string
  status: string
  callCount: number
  lastCalledAt: string | null
  roomId: number
  roomName: string
  specialtyId: number | null
  specialtyName: string | null
  doctorName: string
}

export interface QueueDisplaySnapshot {
  updatedAt: string
  latestCalled: QueueDisplayEntry | null
  calling: QueueDisplayEntry[]
  waiting: QueueDisplayEntry[]
}

// ---------- Khám bệnh, Cận lâm sàng, Mạn tính (D1) & EMR (D5) ----------

export interface PatientProfile {
  id: number
  patientCode: string
  fullName: string
  dateOfBirth: string | null
  gender: string | null
  nationalId: string | null
  phone: string
  address: string | null
  bhytNumber: string | null
  bhytValidTo: string | null
  bhytRate: number | null
  allergyNote: string | null
  source: string | null
  createdAt: string | null
  avatarUrl: string | null
}

export interface DoctorVisitContext {
  appointmentId: number
  bookingCode: string
  patientId: number
  doctorStaffId: number | null
  doctorUserId: number | null
  doctorName: string | null
  visitDate: string
  workShiftId: number | null
  workShiftName: string | null
  specialtyId: number | null
  specialtyName: string | null
  roomName: string | null
  queueNumber: number | null
  status: string
  symptoms: string | null
  startedAt: string | null
  finishedAt: string | null
}

export interface VitalSigns {
  bp: string | null
  pulse: string | null
  temp: string | null
  spo2: string | null
  weight: string | null
}

export interface MedicalRecordView {
  appointmentId: number
  symptoms: string | null
  medicalHistory: string | null
  vitals: VitalSigns
  icd10Code: string | null
  diagnosis: string | null
  advice: string | null
  followUpDate: string | null
  signedBy: number | null
  signedAt: string | null
}

export interface SaveRecordRequest {
  symptoms: string | null
  medicalHistory: string | null
  vitals: VitalSigns
  icd10Code: string | null
  diagnosis: string | null
  advice: string | null
  followUpDate: string | null
}

export interface LabServiceOption {
  id: number
  name: string
  type: 'CONSULT' | 'LAB' | 'DESIGNATION_FEE'
  specialtyId: number | null
  specialtyName: string | null
  price: number
  active: boolean
}

export interface LabValue {
  code: string
  value: string
  unit: string | null
  refLow: string | null
  refHigh: string | null
  flag?: 'HIGH' | 'LOW' | 'NORMAL' | null
}

export interface LabResult {
  id: number
  serviceName: string
  status: 'ORDERED' | 'DONE' | 'CANCELLED'
  resultAt: string | null
  resultText: string | null
  values: LabValue[]
  hasFile: boolean
}

export interface LabResultRequest {
  resultText: string | null
  values: {
    code: string
    value: string
    unit?: string | null
    refLow?: string | null
    refHigh?: string | null
  }[]
}

export type CareMetric = 'BP_SYS' | 'BP_DIA' | 'GLUCOSE' | 'WEIGHT'

export interface ThresholdRule {
  metric: CareMetric
  warn: number
  critical: number
}

export interface CreateCarePlanRequest {
  icd10Code: string
  thresholds: ThresholdRule[]
  reminderTimes: string[]
}

export interface CarePlanRow {
  id: number
  patientId: number
  doctorId: number
  icd10Code: string
  thresholds: ThresholdRule[]
  reminderTimes: string[]
  status: 'ACTIVE' | 'ENDED'
  createdAt: string | null
}

export interface HistoryVisit {
  appointmentId: number
  visitDate: string
  workShiftName: string | null
  doctorName: string | null
  specialtyId: number | null
  specialtyName: string | null
  icd10Code: string | null
  diagnosis: string | null
  labCount: number
  rxItemCount: number
  rxStatus: string | null
  followUpDate: string | null
}

// ---------- Đơn thuốc điện tử & Thay thế thuốc (D2) ----------

export interface DrugOption {
  id: number
  name: string
  activeIngredient: string
  unit: string
  salePrice: number
  minStock: number
  active: boolean
  availableQuantity: number
  lowStock: boolean
  /** Gợi ý từ bảng quy tắc; slots rỗng = bác sĩ tự chọn buổi */
  suggestedIntake: Intake | null
}

export type IntakeSlot = 'MORNING' | 'NOON' | 'EVENING' | 'BEDTIME'
export type MealRelation = 'BEFORE_MEAL' | 'WITH_MEAL' | 'AFTER_MEAL' | 'ANY'

export interface Intake {
  slots: IntakeSlot[]
  relation: MealRelation
  minutes: number
}

export interface SafetyWarning {
  type: 'ALLERGY' | 'DUPLICATE_INGREDIENT' | 'INTERACTION' | 'OVERDOSE' | 'AI'
  drugId: number | null
  drugName: string | null
  activeIngredient: string | null
  message: string
}

export interface DoctorPrescriptionItemView {
  id: number
  drugId: number
  drugName: string
  activeIngredient: string
  unit: string
  quantity: number
  dosage: string
  days: number
  substituteDrugId: number | null
  substituteDrugName: string | null
  substituteStatus: 'PENDING' | 'APPROVED' | 'REJECTED' | null
  substituteNote: string | null
  substituteDecidedAt: string | null
  intake: Intake | null
  intakeText: string | null
}

export interface AiReview {
  /** STALE: đã soát nhưng ghi chú dị ứng đổi sau đó */
  status: 'NONE' | 'PENDING' | 'DONE' | 'FAILED' | 'STALE'
  signedWithoutAi: boolean
  /** AI phát hiện sau khi đơn đã ký */
  lateFindings: SafetyWarning[]
}

export interface DoctorPrescriptionView {
  id: number | null
  appointmentId: number
  nationalRxCode: string | null
  status: 'DRAFT' | 'SIGNED' | 'DISPENSED'
  signedAt: string | null
  dispensedAt: string | null
  allergyOverrideReason: string | null
  items: DoctorPrescriptionItemView[]
  warnings: SafetyWarning[]
  aiReview: AiReview
}

export interface PrescriptionItemInput {
  drugId: number
  quantity: number
  dosage: string
  days: number
  intake: Intake | null
}

export interface HistoricalPrescription {
  id: number
  appointmentId: number
  visitDate: string
  doctorName: string | null
  nationalRxCode: string | null
  status: string
  signedAt: string | null
  items: DoctorPrescriptionItemView[]
}

export interface SubstituteApprovalItem {
  itemId: number
  prescriptionId: number
  appointmentId: number
  nationalRxCode: string | null
  prescriptionStatus: string
  patientId: number
  patientCode: string
  patientName: string
  allergyNote: string | null
  doctorUserId: number
  doctorName: string
  drugId: number
  drugName: string
  activeIngredient: string
  unit: string
  quantity: number
  dosage: string
  days: number
  substituteDrugId: number | null
  substituteDrugName: string | null
  substituteActiveIngredient: string | null
  substituteUnit: string | null
  substituteStatus: 'PENDING' | 'APPROVED' | 'REJECTED'
  substituteNote: string | null
  substituteDecidedAt: string | null
}

export interface VisitWorkspace {
  visit: DoctorVisitContext
  patient: PatientProfile
  record: MedicalRecordView
  labOrders: LabResult[]
  prescription: DoctorPrescriptionView | null
  carePlans: CarePlanRow[]
  previousVisits: HistoryVisit[]
}

export interface PrescriptionLine {
  drugName: string
  activeIngredient: string
  unit: string
  dosage: string
  days: number
  quantity: number
  substituted: boolean
  intakeText: string | null
}

export interface SignedPrescriptionView {
  nationalRxCode: string | null
  status: string
  signedAt: string | null
  dispensedAt: string | null
  items: PrescriptionLine[]
}

export interface DoctorSignedRecord {
  signedAt: string
  visit: DoctorVisitContext
  patient: PatientProfile
  vitals: VitalSigns
  symptoms: string | null
  medicalHistory: string | null
  icd10Code: string | null
  diagnosis: string | null
  labOrders: LabResult[]
  prescription: SignedPrescriptionView | null
  advice: string | null
  followUpDate: string | null
}

export interface PatientEmrOverview {
  patient: PatientProfile
  visits: HistoryVisit[]
  carePlans: CarePlanRow[]
}

// ---------- Lịch trực cá nhân, Đổi ca SWAP, Báo bận UNAVAILABLE (D4) & Bảo mật 2FA (D0-A) ----------

export interface DoctorWorkShift {
  id: number
  name: string
  startTime: string
  endTime: string
  color: string
  active: boolean
}

export interface DoctorShiftRequestItem {
  id: number
  type: 'SWAP' | 'UNAVAILABLE'
  status: 'PENDING' | 'APPROVED' | 'REJECTED' | 'HANDLED' | 'CANCELLED'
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
  targetWorkDate: string | null
  targetWorkShiftId: number | null
  targetWorkShiftName: string | null
  targetWorkShiftStart: string | null
  targetWorkShiftEnd: string | null
  targetDoctorStaffId: number | null
  targetDoctorUserId: number | null
  targetDoctorName: string | null
  reason: string
  decisionNote: string | null
  handledByName: string | null
  handledAt: string | null
  createdAt: string
  affectedAppointments: number
}

export interface DoctorShiftAssignmentItem {
  assignmentId: number
  date: string
  workShiftId: number
  workShiftName: string
  startTime: string
  endTime: string
  color: string
  roomName: string | null
  specialtyName: string | null
  activeAppointmentCount: number
  modifiable: boolean
  latestRequest: DoctorShiftRequestItem | null
}

export interface DoctorScheduleOverview {
  doctorStaffId: number | null
  doctorUserId: number
  doctorName: string
  specialtyName: string | null
  roomName: string | null
  activeWorkShifts: DoctorWorkShift[]
  assignments: DoctorShiftAssignmentItem[]
  requests: DoctorShiftRequestItem[]
}

export interface SwapCandidateDoctor {
  userId: number
  staffId: number
  fullName: string
  specialtyName: string | null
}

export interface DoctorSecurityStatus {
  userId: number
  fullName: string
  email: string
  username: string | null
  doctorCode: string | null
  totpEnabled: boolean
  confidentialityAcceptedAt: string | null
  trustedDeviceCount: number
}

export interface DoctorTwoFactorSetup {
  totpSecret: string
  otpauthUri: string
}

// ---------- Giám sát bệnh nhân mạn tính (D6) & Thu nhập, hoa hồng (D7) ----------

export interface ChronicPlanSummary {
  id: number
  patientId: number
  patientCode: string
  patientName: string
  phone: string
  icd10Code: string
  thresholds: ThresholdRule[]
  reminderTimes: string[]
  status: 'ACTIVE' | 'ENDED'
  unhandledAlertCount: number
  createdAt: string | null
}

export interface HealthMeasurementItem {
  id: number
  metric: CareMetric
  value: number
  measuredAt: string
  alertLevel: 'WARNING' | 'CRITICAL' | null
  alertHandledAt: string | null
  alertAction: 'CONTACTED' | 'FOLLOW_UP_BOOKED' | null
  alertNote: string | null
}

export interface ChronicPlanDetail {
  plan: ChronicPlanSummary
  measurements: HealthMeasurementItem[]
}

export interface IncomePolicySummary {
  id: number
  effectiveFrom: string
  perVisitAmount: number
  consultPercent: number
  designationBonus: number
}

export interface IncomeVisitItem {
  appointmentId: number
  bookingCode: string
  visitDate: string
  patientName: string
  specialtyName: string | null
  designated: boolean
  consultFee: number
  perVisitEarned: number
  consultEarned: number
  designationEarned: number
  totalEarned: number
}

export interface DoctorIncomeResponse {
  month: string
  status: 'DRAFT' | 'LOCKED'
  policy: IncomePolicySummary
  visitCount: number
  designatedCount: number
  totalAmount: number
  disputeStatus: 'OPEN' | 'RESOLVED' | null
  disputeNote: string | null
  items: IncomeVisitItem[]
}

export const INLINE_LAB_FILE_TYPES = new Set(['image/png', 'image/jpeg', 'image/webp', 'application/pdf'])

export const doctorApi = {
  // D3: Queue
  queue: (params?: { date?: string; workShiftId?: number }) =>
    http.get<DoctorQueueBoard>('/doctor/queue', { params }).then((r) => r.data),
  callNext: (workShiftId?: number) =>
    http.post<DoctorQueueItem>('/doctor/queue/call-next', null, { params: workShiftId ? { workShiftId } : undefined }).then((r) => r.data),
  callAppointment: (id: number) =>
    http.post<DoctorQueueItem>(`/doctor/appointments/${id}/call`).then((r) => r.data),
  recallAppointment: (id: number) =>
    http.post<DoctorQueueItem>(`/doctor/appointments/${id}/recall`).then((r) => r.data),
  markNoShow: (id: number) =>
    http.post<DoctorQueueItem>(`/doctor/appointments/${id}/no-show`).then((r) => r.data),
  transferOptions: (id: number) =>
    http.get<TransferOptionsResponse>(`/doctor/appointments/${id}/transfer-options`).then((r) => r.data),
  transfer: (id: number, body: DoctorTransferRequest) =>
    http.post<DoctorQueueItem>(`/doctor/appointments/${id}/transfer`, body).then((r) => r.data),
  publicQueueDisplay: (params?: { specialtyId?: number; roomId?: number }) =>
    http.get<QueueDisplaySnapshot>('/public/queue-display', { params }).then((r) => r.data),
  publicSpecialties: () =>
    http.get<{ id: number; name: string }[]>('/public/specialties').then((r) => r.data),

  // D1: Visit, Lab orders, Care plan
  visit: (appointmentId: number) =>
    http.get<VisitWorkspace>(`/doctor/visits/${appointmentId}`).then((r) => r.data),
  saveRecord: (appointmentId: number, body: SaveRecordRequest) =>
    http.put<MedicalRecordView>(`/doctor/visits/${appointmentId}/record`, body).then((r) => r.data),
  completeVisit: (appointmentId: number) =>
    http.post<MedicalRecordView>(`/doctor/visits/${appointmentId}/complete`).then((r) => r.data),
  labServices: () =>
    http.get<LabServiceOption[]>('/doctor/lab-services').then((r) => r.data),
  createLabOrder: (appointmentId: number, serviceId: number) =>
    http.post<LabResult[]>(`/doctor/visits/${appointmentId}/lab-orders`, { serviceId }).then((r) => r.data),
  cancelLabOrder: (labOrderId: number) =>
    http.delete<LabResult[]>(`/doctor/lab-orders/${labOrderId}`).then((r) => r.data),
  recordLabResult: (labOrderId: number, body: LabResultRequest) =>
    http.put<LabResult[]>(`/doctor/lab-orders/${labOrderId}/result`, body).then((r) => r.data),
  uploadLabFile: (labOrderId: number, file: File) => {
    const fd = new FormData()
    fd.append('file', file)
    return http.post<LabResult[]>(`/doctor/lab-orders/${labOrderId}/file`, fd).then((r) => r.data)
  },
  fetchLabFile: (labOrderId: number) =>
    http.get<Blob>(`/doctor/lab-orders/${labOrderId}/file`, { responseType: 'blob' }).then((r) => r.data),
  createCarePlan: (patientId: number, body: CreateCarePlanRequest) =>
    http.post<CarePlanRow>(`/doctor/patients/${patientId}/care-plans`, body).then((r) => r.data),

  // D2: Prescription & Substitutions
  drugs: (q?: string) =>
    http.get<DrugOption[]>('/doctor/drugs', { params: q ? { q } : undefined }).then((r) => r.data),
  savePrescription: (appointmentId: number, items: PrescriptionItemInput[]) =>
    http.put<DoctorPrescriptionView>(`/doctor/visits/${appointmentId}/prescription`, { items }).then((r) => r.data),
  clearPrescriptionDraft: (appointmentId: number) =>
    http.delete(`/doctor/visits/${appointmentId}/prescription`).then(() => undefined),
  prescriptionHistory: (appointmentId: number) =>
    http.get<HistoricalPrescription[]>(`/doctor/visits/${appointmentId}/prescriptions/history`).then((r) => r.data),
  copyPrescription: (appointmentId: number, sourcePrescriptionId: number) =>
    http.post<DoctorPrescriptionView>(`/doctor/visits/${appointmentId}/prescription/copy/${sourcePrescriptionId}`).then((r) => r.data),
  signPrescription: (
    appointmentId: number,
    body: { overrideReason: string | null; confirmWithoutAi: boolean; seenWarnings: string[] },
  ) =>
    http.post<DoctorPrescriptionView>(`/doctor/visits/${appointmentId}/prescription/sign`, body).then((r) => r.data),
  prescriptionReview: (appointmentId: number) =>
    http.get<AiReview>(`/doctor/visits/${appointmentId}/prescription/review`).then((r) => r.data),
  rerunPrescriptionReview: (appointmentId: number) =>
    http.post<DoctorPrescriptionView>(`/doctor/visits/${appointmentId}/prescription/review`).then((r) => r.data),
  substitutions: (status?: string) =>
    http.get<SubstituteApprovalItem[]>('/doctor/substitutions', { params: status ? { status } : undefined }).then((r) => r.data),
  decideSubstitution: (prescriptionId: number, itemId: number, approve: boolean, note?: string | null) =>
    http.post<SubstituteApprovalItem>(`/doctor/prescriptions/${prescriptionId}/items/${itemId}/substitute-decision`, {
      approve,
      note: note || null,
    }).then((r) => r.data),

  // D5: EMR Lookup & Export
  searchPatients: (q: string) =>
    http.get<PatientProfile[]>('/doctor/emr/patients', { params: { q } }).then((r) => r.data),
  patientEmr: (patientId: number) =>
    http.get<PatientEmrOverview>(`/doctor/emr/patients/${patientId}`).then((r) => r.data),
  signedRecord: (appointmentId: number) =>
    http.get<DoctorSignedRecord>(`/doctor/emr/records/${appointmentId}`).then((r) => r.data),
  exportRecord: (appointmentId: number) =>
    http.post<DoctorSignedRecord>(`/doctor/emr/records/${appointmentId}/export`).then((r) => r.data),

  // D4: Lịch trực, Đăng ký đổi ca & Báo bận đột xuất
  schedule: (from: string, to: string) =>
    http.get<DoctorScheduleOverview>('/doctor/schedule', { params: { from, to } }).then((r) => r.data),
  swapCandidates: (date: string, workShiftId: number) =>
    http.get<SwapCandidateDoctor[]>('/doctor/schedule/swap-candidates', { params: { date, workShiftId } }).then((r) => r.data),
  createSwapRequest: (body: {
    sourceDate: string
    sourceWorkShiftId: number
    targetDate: string
    targetWorkShiftId: number
    targetDoctorUserId?: number | null
    reason: string
  }) => http.post<DoctorShiftRequestItem>('/doctor/schedule/swap-requests', body).then((r) => r.data),
  createUnavailableRequest: (body: { workDate: string; workShiftId: number; reason: string }) =>
    http.post<DoctorShiftRequestItem>('/doctor/schedule/unavailable-requests', body).then((r) => r.data),
  cancelScheduleRequest: (id: number) =>
    http.post<DoctorShiftRequestItem>(`/doctor/schedule/requests/${id}/cancel`).then((r) => r.data),

  // D0-A: Bảo mật 2FA TOTP & thiết bị tin cậy 30 ngày
  securityStatus: () =>
    http.get<DoctorSecurityStatus>('/doctor/security/2fa').then((r) => r.data),
  setupTwoFactor: () =>
    http.post<DoctorTwoFactorSetup>('/doctor/security/2fa/setup').then((r) => r.data),
  enableTwoFactor: (body: { currentPassword: string; totpCode: string; acceptedConfidentiality: boolean }) =>
    http.post<DoctorSecurityStatus>('/doctor/security/2fa/enable', body).then((r) => r.data),
  revokeTrustedDevices: () =>
    http.delete<void>('/doctor/security/trusted-devices').then((r) => r.data),

  // D6: Giám sát bệnh nhân mạn tính
  chronicPlans: (status?: string) =>
    http.get<ChronicPlanSummary[]>('/doctor/chronic/plans', { params: status ? { status } : undefined }).then((r) => r.data),
  chronicPlanDetail: (planId: number, metric?: CareMetric) =>
    http.get<ChronicPlanDetail>(`/doctor/chronic/plans/${planId}`, { params: metric ? { metric } : undefined }).then((r) => r.data),
  recordMeasurement: (planId: number, body: { metric: CareMetric; value: number }) =>
    http.post<HealthMeasurementItem>(`/doctor/chronic/plans/${planId}/measurements`, body).then((r) => r.data),
  handleChronicAlert: (measurementId: number, body: { alertAction: 'CONTACTED' | 'FOLLOW_UP_BOOKED'; alertNote: string }) =>
    http.post<HealthMeasurementItem>(`/doctor/chronic/measurements/${measurementId}/handle`, body).then((r) => r.data),
  updateChronicPlan: (planId: number, body: { thresholds: ThresholdRule[]; reminderTimes: string[]; status: 'ACTIVE' | 'ENDED' }) =>
    http.put<ChronicPlanSummary>(`/doctor/chronic/plans/${planId}`, body).then((r) => r.data),

  // D7: Thu nhập, hoa hồng & thưởng
  myIncome: (month?: string) =>
    http.get<DoctorIncomeResponse>('/doctor/income', { params: month ? { month } : undefined }).then((r) => r.data),
  submitIncomeDispute: (month: string, note: string) =>
    http.post<DoctorIncomeResponse>('/doctor/income/dispute', { month, note }).then((r) => r.data),
}

export async function openDoctorLabFile(labOrderId: number) {
  const blob = await doctorApi.fetchLabFile(labOrderId)
  const url = URL.createObjectURL(blob)
  if (INLINE_LAB_FILE_TYPES.has(blob.type)) {
    window.open(url, '_blank', 'noopener,noreferrer')
  } else {
    const a = document.createElement('a')
    a.href = url
    a.download = `ket-qua-cls-${labOrderId}`
    a.click()
  }
  setTimeout(() => URL.revokeObjectURL(url), 60_000)
}
