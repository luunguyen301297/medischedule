import { SoundOutlined } from '@ant-design/icons'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Empty, Select, Space, Spin, Table, Tag } from 'antd'
import dayjs from 'dayjs'
import { useEffect, useState } from 'react'
import { contentApi } from '@/features/landing'
import { doctorApi, type QueueDisplayEntry } from '../api'
import '../doctor.css'

export default function QueueDisplayPage() {
  const qc = useQueryClient()
  const [specialtyId, setSpecialtyId] = useState<number | undefined>()

  const { data: homepage } = useQuery({
    queryKey: ['homepage'],
    queryFn: contentApi.homepage,
    staleTime: 60_000,
  })

  const { data: specialties } = useQuery({
    queryKey: ['public', 'specialties'],
    queryFn: doctorApi.publicSpecialties,
    staleTime: 60_000,
  })

  const { data, isLoading } = useQuery({
    queryKey: ['public', 'queue-display', specialtyId ?? 'all'],
    queryFn: () => doctorApi.publicQueueDisplay(specialtyId ? { specialtyId } : undefined),
    refetchInterval: 15_000,
  })

  useEffect(() => {
    const es = new EventSource('/api/public/queue-display/stream')
    const onUpdate = () => {
      qc.invalidateQueries({ queryKey: ['public', 'queue-display'] })
    }
    es.addEventListener('queue-updated', onUpdate)
    return () => {
      es.removeEventListener('queue-updated', onUpdate)
      es.close()
    }
  }, [qc])

  const latest = data?.latestCalled ?? null

  return (
    <div className="qd-page">
      <header className="qd-header">
        <div className="qd-brand">
          <span className="qd-brand-mark" aria-hidden="true">
            <svg width="22" height="22" viewBox="0 0 24 24" fill="currentColor">
              <path d="M9 2h6v7h7v6h-7v7H9v-7H2V9h7z" />
            </svg>
          </span>
          <div>
            <h1>{homepage?.intro.brandName ?? 'MediSchedule'} — Bảng Gọi Số Phòng Khám</h1>
            <div className="doc-muted">
              Cập nhật trực tiếp · {data ? dayjs(data.updatedAt).format('DD/MM/YYYY HH:mm:ss') : ''}
            </div>
          </div>
        </div>

        <Space>
          <Select
            allowClear
            style={{ minWidth: 240 }}
            placeholder="Tất cả chuyên khoa"
            value={specialtyId}
            onChange={(v) => setSpecialtyId(v)}
            options={(specialties ?? []).map((s) => ({ value: s.id, label: s.name }))}
          />
        </Space>
      </header>

      {isLoading ? (
        <div style={{ padding: 64, textAlign: 'center' }}><Spin size="large" /></div>
      ) : (
        <>
          {latest ? (
            <section className="qd-hero" aria-label="Số đang gọi gần nhất">
              <Space size={24} align="center" wrap>
                <div>
                  <Tag color="cyan" icon={<SoundOutlined />} style={{ marginBottom: 8 }}>
                    MỜI BỆNH NHÂN VÀO PHÒNG KHÁM (Lần gọi {Math.max(1, latest.callCount)})
                  </Tag>
                  <div className="qd-hero-num">STT {latest.queueNumber ?? '—'}</div>
                </div>
                <div>
                  <div className="qd-hero-patient">{latest.patientName}</div>
                  <div className="doc-muted" style={{ fontSize: 17 }}>
                    Mã BN: {latest.patientCode} · {latest.specialtyName ?? ''} · {latest.doctorName}
                  </div>
                </div>
              </Space>
              <div className="qd-hero-room">{latest.roomName}</div>
            </section>
          ) : (
            <div className="doc-card">
              <Empty description="Hiện chưa có số thứ tự nào đang được gọi vào phòng khám" />
            </div>
          )}

          <div className="qd-grid">
            <div className="doc-card">
              <h2>Đang khám tại các phòng ({data?.calling.length ?? 0})</h2>
              {!data || data.calling.length === 0 ? (
                <Empty description="Chưa có ca đang khám" />
              ) : (
                <Table<QueueDisplayEntry>
                  rowKey="appointmentId"
                  pagination={false}
                  dataSource={data.calling}
                  columns={[
                    { title: 'Phòng', dataIndex: 'roomName', width: 130, render: (v) => <b>{v}</b> },
                    { title: 'STT', dataIndex: 'queueNumber', width: 80, render: (v) => <Tag color="processing">STT {v ?? '—'}</Tag> },
                    { title: 'Bệnh nhân', render: (_, r) => `${r.patientName} (${r.patientCode})` },
                    { title: 'Bác sĩ', dataIndex: 'doctorName' },
                  ]}
                />
              )}
            </div>

            <div className="doc-card">
              <h2>Danh sách chờ kế tiếp ({data?.waiting.length ?? 0})</h2>
              {!data || data.waiting.length === 0 ? (
                <Empty description="Không còn bệnh nhân chờ" />
              ) : (
                <Table<QueueDisplayEntry>
                  rowKey="appointmentId"
                  pagination={{ pageSize: 10, hideOnSinglePage: true }}
                  dataSource={data.waiting}
                  columns={[
                    { title: 'STT', dataIndex: 'queueNumber', width: 80, render: (v) => <b>{v ?? '—'}</b> },
                    { title: 'Bệnh nhân', render: (_, r) => `${r.patientName} (${r.patientCode})` },
                    { title: 'Phòng chờ', dataIndex: 'roomName', width: 130 },
                    {
                      title: 'Trạng thái',
                      width: 130,
                      render: (_, r) =>
                        r.callCount > 0 ? <Tag color="warning">Đang gọi ({r.callCount}/3)</Tag> : <Tag>Đang chờ</Tag>,
                    },
                  ]}
                />
              )}
            </div>
          </div>
        </>
      )}
    </div>
  )
}
