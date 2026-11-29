import { useQuery } from '@tanstack/react-query'
import { Tabs } from 'antd'
import { useState } from 'react'
import { receptionDeskApi } from './api'
import ClinicQueueTab from './ClinicQueueTab'
import DoctorRequestsTab from './DoctorRequestsTab'
import TodayCheckInTab from './TodayCheckInTab'
import './reception.css'

/** Màn Lễ tân (/admin/reception): Tiếp đón check-in hôm nay, Hàng đợi phòng khám và Yêu cầu đặt bác sĩ (AC-01). */
export default function ReceptionPage() {
  const [activeTab, setActiveTab] = useState('checkin')

  const pendingCount = useQuery({
    queryKey: ['reception', 'doctor-requests-pending-count'],
    queryFn: receptionDeskApi.pendingDoctorRequestsCount,
    refetchInterval: 30_000,
  })

  const count = pendingCount.data ?? 0

  return (
    <div className="admin-page">
      <div className="admin-head">
        <div>
          <h1>Lễ tân</h1>
          <p>Tiếp đón check-in, tiếp nhận khách vãng lai, theo dõi hàng đợi phòng khám và xử lý yêu cầu đặt bác sĩ</p>
        </div>
      </div>

      <div className="admin-fill">
        <Tabs
          activeKey={activeTab}
          onChange={(k) => {
            setActiveTab(k)
            pendingCount.refetch()
          }}
          items={[
            {
              key: 'checkin',
              label: 'Tiếp đón hôm nay',
              children: <TodayCheckInTab />,
            },
            {
              key: 'queue',
              label: 'Hàng đợi phòng khám',
              children: <ClinicQueueTab />,
            },
            {
              key: 'requests',
              label: (
                <span className="rcp-tab-label">
                  Yêu cầu đặt bác sĩ
                  {count > 0 && <span className="rcp-count-pill" aria-label={`${count} yêu cầu chờ xếp ca`}>{count}</span>}
                </span>
              ),
              children: <DoctorRequestsTab />,
            },
          ]}
        />
      </div>
    </div>
  )
}
