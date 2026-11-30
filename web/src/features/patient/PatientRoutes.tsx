import { Navigate, Route, Routes } from 'react-router'
import PatientLayout from './layout/PatientLayout'
import HistoryPage from './pages/HistoryPage'
import MedicalProfilePage from './pages/MedicalProfilePage'
import MyAppointmentsPage from './pages/MyAppointmentsPage'
import RecordPage from './pages/RecordPage'

/** Route khu bệnh nhân, gắn ở /me/* (tải lười, xem app/router.tsx). Trang mặc định: Lịch hẹn. */
export default function PatientRoutes() {
  return (
    <Routes>
      <Route element={<PatientLayout />}>
        <Route index element={<Navigate to="appointments" replace />} />
        <Route path="appointments" element={<MyAppointmentsPage />} />
        <Route path="history" element={<HistoryPage />} />
        <Route path="records/:appointmentId" element={<RecordPage />} />
        <Route path="profile" element={<MedicalProfilePage />} />
        <Route path="*" element={<Navigate to="appointments" replace />} />
      </Route>
    </Routes>
  )
}
