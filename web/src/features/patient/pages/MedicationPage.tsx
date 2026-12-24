import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Alert, App, Button, Empty, Form, Input, Select, Spin } from 'antd'
import { errorMessage } from '@/shared/api/http'
import { patientApi, type MealTimes, type MedicationReminderItem } from '../api'
import { dmy } from '../labels'

const REMINDERS_KEY = ['patient', 'medication-reminders'] as const
const MEALS_KEY = ['patient', 'meal-times'] as const

const HALF_HOURS = Array.from({ length: 48 }, (_, i) => `${String(Math.floor(i / 2)).padStart(2, '0')}:${i % 2 ? '30' : '00'}`)

const MEALS: { name: keyof MealTimes; label: string }[] = [
  { name: 'breakfast', label: 'Ăn sáng' },
  { name: 'lunch', label: 'Ăn trưa' },
  { name: 'dinner', label: 'Ăn tối' },
  { name: 'bedtime', label: 'Đi ngủ' },
]

/** Trang "Nhắc uống thuốc": giờ ăn của bệnh nhân và giờ nhắc từng thuốc còn trong đợt dùng. */
export default function MedicationPage() {
  const reminders = useQuery({ queryKey: REMINDERS_KEY, queryFn: patientApi.medicationReminders })
  return (
    <div className="pt-page">
      <div className="pt-head">
        <div>
          <h1>Nhắc uống thuốc</h1>
          <p className="pt-muted">Đặt giờ ăn để có giờ uống thuốc gợi ý. Lời nhắc hiện ở chuông thông báo khi tới giờ.</p>
        </div>
      </div>
      <MealTimesCard />
      <section className="pt-card pt-section" aria-labelledby="med-title">
        <h2 id="med-title" className="pt-h2">Thuốc đang dùng</h2>
        {reminders.isLoading ? <Spin className="pt-center" /> : reminders.isError ? (
          <Alert type="error" showIcon message={errorMessage(reminders.error)} />
        ) : !reminders.data?.length ? (
          <Empty description="Hiện không có đơn thuốc đang trong thời gian nhắc" />
        ) : (
          <div className="pt-stack">
            {reminders.data.map((item) => <MedicationCard key={item.prescriptionItemId} item={item} />)}
          </div>
        )}
      </section>
    </div>
  )
}

function MealTimesCard() {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const meals = useQuery({ queryKey: MEALS_KEY, queryFn: patientApi.mealTimes })
  const save = useMutation({
    mutationFn: patientApi.putMealTimes,
    onSuccess: (m) => {
      qc.setQueryData(MEALS_KEY, m)
      void qc.invalidateQueries({ queryKey: REMINDERS_KEY })
      message.success('Đã lưu giờ ăn. Giờ nhắc đã bật giữ nguyên, bấm "Dùng giờ gợi ý" nếu muốn đổi theo.')
    },
    onError: (e) => message.error(errorMessage(e)),
  })
  return (
    <section className="pt-card pt-section" aria-labelledby="meal-title">
      <h2 id="meal-title" className="pt-h2">Giờ ăn của bạn</h2>
      {meals.isLoading ? <Spin /> : meals.isError ? (
        <Alert type="error" showIcon message={errorMessage(meals.error)} />
      ) : (
        <Form layout="vertical" initialValues={meals.data} onFinish={(v: MealTimes) => save.mutate(v)} requiredMark={false}>
          <div className="pt-meals">
            {MEALS.map((m) => (
              <Form.Item key={m.name} name={m.name} label={m.label} rules={[{ required: true, message: 'Nhập giờ' }]}>
                <Input type="time" size="large" />
              </Form.Item>
            ))}
          </div>
          <div className="pt-actions"><Button type="primary" size="large" htmlType="submit" loading={save.isPending}>Lưu giờ ăn</Button></div>
        </Form>
      )}
    </section>
  )
}

function MedicationCard({ item }: { item: MedicationReminderItem }) {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const save = useMutation({
    mutationFn: (times: string[]) => patientApi.putMedicationReminders(item.prescriptionItemId, times),
    onSuccess: (_, times) => {
      void qc.invalidateQueries({ queryKey: REMINDERS_KEY })
      message.success(times.length ? 'Đã cập nhật giờ nhắc thuốc' : 'Đã tắt nhắc thuốc này')
    },
    onError: (e) => message.error(errorMessage(e)),
  })
  const suggested = [...new Set(item.suggestedTimes.map((s) => s.time))]
  const using = suggested.length === item.reminderTimes.length && suggested.every((t) => item.reminderTimes.includes(t))
  // Giờ gợi ý có thể lẻ (06:45): thêm vào danh sách chọn
  const options = [...new Set([...HALF_HOURS, ...suggested, ...item.reminderTimes])].sort().map((t) => ({ value: t, label: t }))

  return (
    <div className="pt-card pt-med">
      <div>
        <div className="pt-strong">{item.drugName}</div>
        {item.activeIngredient && <div className="pt-muted pt-small">{item.activeIngredient}</div>}
      </div>
      <div>{item.dosage}{item.intakeText && <> · <span className="pt-strong">{item.intakeText}</span></>}</div>
      <div className="pt-muted pt-small">Uống đến {dmy(item.courseEndsOn)}</div>
      {item.suggestedTimes.length > 0 && !using && (
        <div className="pt-line">
          <span>Giờ gợi ý: {item.suggestedTimes.map((s) => `${s.time} (${s.label})`).join(', ')}</span>
          <Button type="primary" loading={save.isPending} onClick={() => save.mutate(suggested)}>
            {item.enabled ? 'Dùng giờ gợi ý' : 'Bật nhắc theo giờ này'}
          </Button>
        </div>
      )}
      <label className="pt-small" htmlFor={`med-${item.prescriptionItemId}`}>
        {item.enabled ? 'Đang nhắc lúc' : 'Chưa bật nhắc. Chọn giờ để bật'}
      </label>
      <Select
        id={`med-${item.prescriptionItemId}`}
        mode="multiple"
        size="large"
        placeholder="Chọn giờ nhắc"
        maxCount={8}
        options={options}
        value={item.reminderTimes}
        disabled={save.isPending}
        onChange={(times) => save.mutate(times)}
      />
    </div>
  )
}
