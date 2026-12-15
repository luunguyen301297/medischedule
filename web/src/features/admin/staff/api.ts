import type { Role, UserResponse } from '@/features/auth'
import { http } from '@/shared/api/http'

export interface Page<T> {
  content: T[]
  page: { size: number; number: number; totalElements: number; totalPages: number }
}

export interface CreateUserRequest {
  fullName: string
  email: string
  username?: string
  phone?: string
  role: Role
  password: string
}

/** staff = mọi vai trò trừ bệnh nhân; patient = chỉ bệnh nhân. */
export type UserGroup = 'staff' | 'patient'

export const STAFF_ROLES: Role[] = ['DOCTOR', 'RECEPTIONIST', 'PHARMACIST', 'LAB_TECH', 'SUPPORT', 'ADMIN']

export interface StaffProfile {
  userId: number
  fullName: string
  phone: string | null
  specialtyName: string | null
  specialtyId: number | null
  degree: string | null
  licenseNo: string | null
  acceptsDesignation: boolean
  active: boolean
  avatarUrl: string | null
}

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
  source: 'GUEST' | 'APP' | 'RECEPTION' | null
  createdAt: string
  avatarUrl: string | null
}

export interface UpdateUserRequest {
  fullName: string
  email: string
  username?: string | null
  phone?: string | null
}

export interface StaffProfileRequest {
  specialtyId: number | null
  degree: string | null
  licenseNo: string | null
  acceptsDesignation: boolean
  active: boolean
  avatarUrl: string | null
}

export type PatientRequest = Omit<PatientProfile, 'id' | 'patientCode' | 'source' | 'createdAt'> & { ownerUserId?: number }

export const profilesApi = {
  staff: (userId: number) => http.get<StaffProfile>(`/admin/staff-profiles/${userId}`).then((r) => r.data),
  saveStaff: (userId: number, body: StaffProfileRequest) =>
    http.put<StaffProfile>(`/admin/staff-profiles/${userId}`, body).then((r) => r.data),
  patients: (ownerUserId: number) =>
    http.get<PatientProfile[]>('/admin/patients', { params: { ownerUserId } }).then((r) => r.data),
  createPatient: (body: PatientRequest) => http.post<PatientProfile>('/admin/patients', body).then((r) => r.data),
  updatePatient: (id: number, body: PatientRequest) => http.put<PatientProfile>(`/admin/patients/${id}`, body).then((r) => r.data),
}

export type StaffDocumentType = 'LICENSE' | 'DEGREE' | 'OTHER'

export const DOCUMENT_TYPE_LABEL: Record<StaffDocumentType, string> = {
  LICENSE: 'Chứng chỉ hành nghề',
  DEGREE: 'Bằng cấp',
  OTHER: 'Khác',
}

/** Giấy tờ chuyên môn của nhân viên; file đọc qua documentsApi.fileBlob (cần JWT, không dùng thẳng làm src). */
export interface StaffDocument {
  id: number
  type: StaffDocumentType
  name: string
  contentType: string
  sizeBytes: number
  uploadedAt: string
}

export const documentsApi = {
  list: (userId: number) => http.get<StaffDocument[]>(`/admin/staff-profiles/${userId}/documents`).then((r) => r.data),
  add: (userId: number, body: { type: StaffDocumentType; name: string; file: File }) => {
    const fd = new FormData()
    fd.append('type', body.type)
    fd.append('name', body.name)
    fd.append('file', body.file)
    return http.post<StaffDocument>(`/admin/staff-profiles/${userId}/documents`, fd).then((r) => r.data)
  },
  fileBlob: (id: number) =>
    http
      .get<Blob>(`/admin/staff-documents/${id}/file`, { responseType: 'blob' })
      .then((r) => r.data)
      .catch(async (e) => {
        // responseType blob: body lỗi {code, message} cũng là Blob, đọc lại thành JSON để errorMessage/errorCode dùng được
        const data = e?.response?.data
        if (data instanceof Blob) {
          try {
            e.response.data = JSON.parse(await data.text())
          } catch {
            e.response.data = { message: e.response.status === 404 ? 'Không tìm thấy giấy tờ' : 'Không tải được file' }
          }
        }
        throw e
      }),
  remove: (id: number) => http.delete<void>(`/admin/staff-documents/${id}`),
}

export interface AdminUserActivationResponse {
  user: UserResponse
  doctorCode: string | null
  activationCode: string | null
  activationExpiresAt: string | null
}

export interface DoctorRecoveryRow {
  id: number
  userId: number
  fullName: string
  email: string | null
  username: string | null
  doctorCode: string | null
  loginInput: string
  reason: string
  status: 'PENDING' | 'RESOLVED' | 'DISMISSED'
  handledNote: string | null
  handledAt: string | null
  createdAt: string
}

export const usersApi = {
  list: (p: { group?: UserGroup; role?: Role; q?: string; page: number; size: number }) =>
    http.get<Page<UserResponse>>('/admin/users', { params: p }).then((r) => r.data),
  update: (id: number, body: UpdateUserRequest) => http.put<UserResponse>(`/admin/users/${id}`, body).then((r) => r.data),
  create: (body: CreateUserRequest) => http.post<UserResponse>('/admin/users', body).then((r) => r.data),
  changeRole: (id: number, role: Role) => http.patch<UserResponse>(`/admin/users/${id}/role`, { role }).then((r) => r.data),
  setEnabled: (id: number, value: boolean) =>
    http.patch<UserResponse>(`/admin/users/${id}/enabled`, null, { params: { value } }).then((r) => r.data),
  resetDoctorAuth: (id: number) =>
    http.post<AdminUserActivationResponse>(`/admin/users/${id}/reset-doctor-auth`).then((r) => r.data),
  pendingRecoveryCount: () =>
    http.get<{ count: number }>('/admin/doctor-recovery-requests/pending-count').then((r) => r.data.count),
  recoveryRequests: (status?: string) =>
    http
      .get<DoctorRecoveryRow[]>('/admin/doctor-recovery-requests', { params: status ? { status } : undefined })
      .then((r) => r.data),
  resolveRecoveryRequest: (id: number, action: 'RESET' | 'DISMISS', note?: string) =>
    http
      .post<AdminUserActivationResponse>(`/admin/doctor-recovery-requests/${id}/resolve`, { action, note })
      .then((r) => r.data),
}
