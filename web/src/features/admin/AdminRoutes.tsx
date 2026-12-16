import { Navigate, Route, Routes } from 'react-router'
import { SupportPage } from '@/features/support'
import BookingPage from './booking/BookingPage'
import FollowUpPage from './followup/FollowUpPage'
import HomepageSettingsPage from './homepage/HomepageSettingsPage'
import AdminLayout from './layout/AdminLayout'
import PriceListPage from './pricing/PriceListPage'
import ReceptionPage from './reception/ReceptionPage'
import ReceptionPatientsPage from './reception/ReceptionPatientsPage'
import SpecialtyPage from './specialty/SpecialtyPage'
import StaffPage from './staff/StaffPage'
import WorkSchedulePage from './workshift/WorkSchedulePage'
import WorkShiftPage from './workshift/WorkShiftPage'
import PharmacyPage from './pharmacy/PharmacyPage'
import LabTechPage from './lab/LabTechPage'

/** Toàn bộ route của khu quản trị, gắn ở /admin/* (tải lười, xem app/router.tsx). */
export default function AdminRoutes() {
  return (
    <Routes>
      <Route element={<AdminLayout />}>
        <Route index element={<Navigate to="bookings" replace />} />
        <Route path="bookings" element={<BookingPage />} />
        <Route path="reception" element={<ReceptionPage />} />
        <Route path="reception-patients" element={<ReceptionPatientsPage />} />
        <Route path="doctor" element={<Navigate to="/doctor" replace />} />
        <Route path="pharmacy" element={<PharmacyPage />} />
        <Route path="lab" element={<LabTechPage />} />
        <Route path="staff" element={<StaffPage key="staff" group="staff" />} />
        <Route path="patients" element={<StaffPage key="patient" group="patient" />} />
        <Route path="homepage" element={<HomepageSettingsPage />} />
        <Route path="specialties" element={<SpecialtyPage />} />
        <Route path="work-shifts" element={<WorkShiftPage />} />
        <Route path="prices" element={<PriceListPage />} />
        <Route path="work-schedule" element={<WorkSchedulePage />} />
        <Route path="follow-ups" element={<FollowUpPage />} />
        <Route path="support" element={<SupportPage />} />
      </Route>
    </Routes>
  )
}
