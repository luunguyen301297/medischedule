import { http } from '@/shared/api/http'

export interface LabTechValue {
  code: string
  value: string
  unit?: string | null
  refLow?: string | null
  refHigh?: string | null
}

export interface LabTechOrderRow {
  id: number
  appointmentId: number
  bookingCode: string
  visitDate: string
  patientCode: string | null
  patientName: string
  doctorName: string | null
  serviceName: string
  status: 'ORDERED' | 'IN_PROGRESS' | 'DONE' | 'CANCELLED'
  resultText: string | null
  values: LabTechValue[]
  hasFile: boolean
  receivedAt: string | null
  resultAt: string | null
}

export const labTechApi = {
  orders: (params?: { date?: string; status?: string; q?: string }) =>
    http.get<LabTechOrderRow[]>('/lab/orders', { params }).then((r) => r.data),
  receive: (id: number) => http.post<LabTechOrderRow>(`/lab/orders/${id}/receive`).then((r) => r.data),
  submitResult: (id: number, body: { resultText: string | null; values: LabTechValue[] }) =>
    http.put<LabTechOrderRow>(`/lab/orders/${id}/result`, body).then((r) => r.data),
  uploadFile: (id: number, file: File) => {
    const fd = new FormData()
    fd.append('file', file)
    return http.post<LabTechOrderRow>(`/lab/orders/${id}/file`, fd).then((r) => r.data)
  },
  fileBlob: (id: number) =>
    http.get<Blob>(`/lab/orders/${id}/file`, { responseType: 'blob' }).then((r) => r.data),
}
