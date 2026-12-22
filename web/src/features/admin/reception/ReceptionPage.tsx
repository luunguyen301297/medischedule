import { DesktopOutlined } from '@ant-design/icons'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Button, Tabs } from 'antd'
import { useEffect, useState } from 'react'
import { useSearchParams } from 'react-router'
import { receptionDeskApi } from './api'
import CheckoutBillingTab from './CheckoutBillingTab'
import ClinicQueueTab from './ClinicQueueTab'
import DoctorRequestsTab from './DoctorRequestsTab'
import DoctorUnavailableTab from './DoctorUnavailableTab'
import QueueDispatchTab from './QueueDispatchTab'
import TodayCheckInTab from './TodayCheckInTab'
import './reception.css'

/** Màn Lễ tân (/admin/reception): Tiếp đón check-in hôm nay, Hàng đợi phòng khám, Điều phối STT, Yêu cầu đặt bác sĩ và Điều phối bác sĩ báo bận (R3). */
export default function ReceptionPage() {
  const qc = useQueryClient()
  const [searchParams, setSearchParams] = useSearchParams()
  const tabParam = searchParams.get('tab')
  const [activeTab, setActiveTab] = useState(
    tabParam === 'doctor-requests' ? 'requests' : (tabParam ?? 'checkin'),
  )

  useEffect(() => {
    if (!tabParam) return
    const resolved = tabParam === 'doctor-requests' ? 'requests' : tabParam
    if (['checkin', 'queue', 'dispatch', 'checkout', 'requests', 'unavailable'].includes(resolved)) {
      setActiveTab(resolved)
    }
  }, [tabParam])

  const pendingCount = useQuery({
    queryKey: ['reception', 'doctor-requests-pending-count'],
    queryFn: receptionDeskApi.pendingDoctorRequestsCount,
    refetchInterval: 30_000,
  })

  // Lắng nghe SSE khi tab trình duyệt đang hiển thị; tạm đóng khi tab ẩn để tiết kiệm giới hạn 10 stream/IP
  useEffect(() => {
    let es: EventSource | null = null
    const refresh = () => {
      qc.invalidateQueries({ queryKey: ['reception', 'queue'] })
      qc.invalidateQueries({ queryKey: ['reception', 'today-appointments'] })
      qc.invalidateQueries({ queryKey: ['reception', 'billing'] })
    }
    const connect = () => {
      if (es || document.visibilityState === 'hidden') return
      es = new EventSource('/api/public/queue-display/stream')
      es.addEventListener('queue-updated', refresh)
    }
    const disconnect = () => {
      if (!es) return
      es.removeEventListener('queue-updated', refresh)
      es.close()
      es = null
    }
    const onVisibility = () => {
      if (document.visibilityState === 'hidden') {
        disconnect()
      } else {
        refresh()
        connect()
      }
    }
    connect()
    document.addEventListener('visibilitychange', onVisibility)
    return () => {
      document.removeEventListener('visibilitychange', onVisibility)
      disconnect()
    }
  }, [qc])

  const alertCountQuery = useQuery({
    queryKey: ['reception', 'shift-alerts-pending-count'],
    queryFn: receptionDeskApi.pendingShiftAlertsCount,
    refetchInterval: 30_000,
  })

  const count = pendingCount.data ?? 0
  const alertCount = alertCountQuery.data ?? 0

  return (
    <div className="admin-page">
      <div className="admin-head">
        <div>
          <h1>Lễ tân</h1>
          <p>Tiếp đón check-in, tiếp nhận khách vãng lai, theo dõi hàng đợi, điều phối STT, check-out thanh toán và yêu cầu đặt bác sĩ</p>
        </div>
        <Button
          icon={<DesktopOutlined />}
          onClick={() => window.open('/queue-display', '_blank', 'noopener,noreferrer')}
        >
          Màn hình gọi số
        </Button>
      </div>

      <div className="admin-fill">
        <Tabs
          activeKey={activeTab}
          onChange={(k) => {
            setActiveTab(k)
            if (searchParams.has('tab')) {
              const next = new URLSearchParams(searchParams)
              next.delete('tab')
              setSearchParams(next, { replace: true })
            }
            pendingCount.refetch()
            alertCountQuery.refetch()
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
              key: 'dispatch',
              label: 'Điều phối STT',
              children: <QueueDispatchTab />,
            },
            {
              key: 'checkout',
              label: 'Check-out & Thanh toán',
              children: <CheckoutBillingTab />,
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
            {
              key: 'unavailable',
              label: (
                <span className="rcp-tab-label">
                  Bác sĩ báo bận (R3)
                  {alertCount > 0 && (
                    <span className="rcp-count-pill" aria-label={`${alertCount} ca bác sĩ báo bận chờ điều phối`}>
                      {alertCount}
                    </span>
                  )}
                </span>
              ),
              children: <DoctorUnavailableTab />,
            },
          ]}
        />
      </div>
    </div>
  )
}
