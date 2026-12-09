import { Navigate, Route, Routes } from 'react-router'
import DoctorLayout from './layout/DoctorLayout'
import EmrLookupPage from './pages/EmrLookupPage'
import QueuePage from './pages/QueuePage'
import SubstitutionsPage from './pages/SubstitutionsPage'
import VisitPage from './pages/VisitPage'

/** Toàn bộ route khu Bác sĩ (/doctor/*), tải lười trong app/router.tsx. */
export default function DoctorRoutes() {
  return (
    <Routes>
      <Route element={<DoctorLayout />}>
        <Route index element={<Navigate to="queue" replace />} />
        <Route path="queue" element={<QueuePage />} />
        <Route path="visits/:appointmentId" element={<VisitPage />} />
        <Route path="substitutions" element={<SubstitutionsPage />} />
        <Route path="emr" element={<EmrLookupPage />} />
        <Route path="emr/:patientId" element={<EmrLookupPage />} />
        <Route path="*" element={<Navigate to="queue" replace />} />
      </Route>
    </Routes>
  )
}
