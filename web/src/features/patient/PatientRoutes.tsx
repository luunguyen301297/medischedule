import { Navigate, Route, Routes } from 'react-router'
import PatientLayout from './layout/PatientLayout'
import AssistantPage from './pages/AssistantPage'
import HistoryPage from './pages/HistoryPage'
import MedicalProfilePage from './pages/MedicalProfilePage'
import MedicationPage from './pages/MedicationPage'
import MyAppointmentsPage from './pages/MyAppointmentsPage'
import RecordPage from './pages/RecordPage'

/** Route khu bệnh nhân, gắn ở /me/* (tải lười, xem app/router.tsx). Trang chủ của bệnh nhân (/) chuyển về Trợ lý y tế. */
export default function PatientRoutes() {
  return (
    <Routes>
      <Route element={<PatientLayout />}>
        <Route index element={<Navigate to="assistant" replace />} />
        <Route path="assistant" element={<AssistantPage />} />
        <Route path="medications" element={<MedicationPage />} />
        <Route path="appointments" element={<MyAppointmentsPage />} />
        <Route path="history" element={<HistoryPage />} />
        <Route path="records/:appointmentId" element={<RecordPage />} />
        <Route path="profile" element={<MedicalProfilePage />} />
        <Route path="*" element={<Navigate to="appointments" replace />} />
      </Route>
    </Routes>
  )
}
