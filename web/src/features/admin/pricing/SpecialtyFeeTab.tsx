import { EditOutlined, SearchOutlined } from '@ant-design/icons'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Alert, App, Button, Empty, Form, Input, InputNumber, Modal, Table, Tag } from 'antd'
import type { ColumnsType } from 'antd/es/table'
import { useMemo, useState } from 'react'
import { vnd } from '@/features/landing'
import { errorCode, errorMessage, fieldErrors } from '@/shared/api/http'
import { priceApi, type SpecialtyFeeRequest, type SpecialtyFeeRow } from './api'

/** Tiền tố query bảng giá admin: invalidate cả tab này lẫn tab Dịch vụ khác (TL Action Item 6). */
export const PRICES_KEY = ['admin', 'services'] as const
const KEY = [...PRICES_KEY, 'by-specialty'] as const
/** Query phí chỉ định công khai của form đặt lịch (`useDesignationFee`). */
const DESIGNATION_FEES_KEY = ['public', 'designation-fees'] as const
const MAX_PRICE = 999_999_999_999

type FeeForm = { consultFee?: number | null; designationFee?: number | null }

const formatPrice = (v: number | string | undefined) => (v == null || v === '' ? '' : `${v}`.replace(/\B(?=(\d{3})+(?!\d))/g, '.'))
// Xóa hết chữ số → null (ô trống = không thu), khác 0 (AC-11)
const parsePrice = (v: string | undefined) => {
  const digits = (v ?? '').replace(/\D/g, '')
  return (digits === '' ? null : Number(digits)) as number
}

const fee = (v: number | null) => (v == null ? 'Chưa khai báo' : vnd(v))

/** Tab Theo chuyên khoa: mỗi khoa một dòng phí khám + phí chỉ định, sửa cùng một form (spec modify-price-list-specialty-fee). */
export default function SpecialtyFeeTab() {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [q, setQ] = useState('')
  // undefined = đóng form
  const [editing, setEditing] = useState<SpecialtyFeeRow>()
  const [form] = Form.useForm<FeeForm>()

  const list = useQuery({ queryKey: KEY, queryFn: priceApi.bySpecialty })
  // AC-05: lọc tại chỗ theo tên khoa, không phân biệt hoa thường
  const rows = useMemo(() => {
    const term = q.trim().toLowerCase()
    return (list.data ?? []).filter((r) => !term || r.specialtyName.toLowerCase().includes(term))
  }, [list.data, q])

  const refresh = () => Promise.all([
    qc.invalidateQueries({ queryKey: PRICES_KEY }),
    qc.invalidateQueries({ queryKey: DESIGNATION_FEES_KEY }),
  ])

  const save = useMutation({
    mutationFn: ({ target, values }: { target: SpecialtyFeeRow; values: FeeForm }) => {
      const body: SpecialtyFeeRequest = {
        consultFee: values.consultFee ?? null,
        designationFee: values.designationFee ?? null,
      }
      return priceApi.saveSpecialty(target.specialtyId, body)
    },
    onSuccess: (r) => {
      message.success(`Đã lưu giá khoa ${r.specialtyName}`)
      setEditing(undefined)
    },
    onError: (e) => {
      const fields = fieldErrors(e)
      if (fields) {
        form.setFields(Object.entries(fields).map(([name, err]) => ({ name: name as keyof FeeForm, errors: [err] })))
        return
      }
      message.error(errorMessage(e))
      // Hai Admin cùng sửa: đóng form để Admin xem lại giá mới nhất (AC-15)
      if (errorCode(e) === 'PRICE_CONFLICT') setEditing(undefined)
    },
    onSettled: refresh,
  })

  const open = (row: SpecialtyFeeRow) => {
    form.resetFields()
    form.setFieldsValue({ consultFee: row.consultFee, designationFee: row.designationFee })
    setEditing(row)
  }

  const columns: ColumnsType<SpecialtyFeeRow> = [
    {
      title: 'Chuyên khoa',
      dataIndex: 'specialtyName',
      render: (v: string, r) => <>{v} {!r.specialtyActive && <Tag>Khoa đã ngừng</Tag>}</>,
    },
    { title: 'Phí khám', dataIndex: 'consultFee', width: 160, align: 'right', render: fee },
    { title: 'Phí chỉ định bác sĩ', dataIndex: 'designationFee', width: 180, align: 'right', render: fee },
    {
      title: 'Sửa',
      width: 70,
      align: 'center',
      render: (_, r) => (
        <Button type="text" icon={<EditOutlined />} aria-label={`Sửa giá khoa ${r.specialtyName}`} onClick={() => open(r)} />
      ),
    },
  ]

  // GĐ-06: khoa đã ngừng sửa / để trống được giá đang có, không thêm giá mới vào ô đang trống
  const locked = (current: number | null | undefined) => !!editing && !editing.specialtyActive && current == null
  const priceInput = (disabled: boolean) => (
    <InputNumber<number>
      disabled={disabled}
      min={0}
      max={MAX_PRICE}
      precision={0}
      step={10_000}
      style={{ width: '100%' }}
      formatter={formatPrice}
      parser={parsePrice}
      placeholder="Để trống = không thu"
    />
  )

  return (
    <>
      <div className="admin-toolbar">
        <Input
          allowClear
          prefix={<SearchOutlined aria-hidden="true" />}
          placeholder="Tìm theo tên khoa"
          aria-label="Tìm theo tên khoa"
          style={{ width: 260 }}
          onChange={(e) => setQ(e.target.value)}
        />
      </div>

      {list.isError && <Alert type="error" showIcon message={errorMessage(list.error)} />}
      <Table
        rowKey="specialtyId"
        columns={columns}
        dataSource={rows}
        loading={list.isLoading}
        pagination={false}
        locale={{ emptyText: <Empty description={q.trim() ? 'Không có khoa phù hợp' : 'Chưa có chuyên khoa nào'} /> }}
        scroll={rows.length ? { x: 'max-content' } : undefined}
      />

      <Modal
        title="Sửa giá theo chuyên khoa"
        open={editing !== undefined}
        okText="Lưu"
        cancelText="Hủy"
        confirmLoading={save.isPending}
        onOk={() => form.submit()}
        onCancel={() => setEditing(undefined)}
        forceRender
      >
        <Form
          form={form}
          name="specialty-fee"
          layout="vertical"
          requiredMark={false}
          onFinish={(values) => editing && !save.isPending && save.mutate({ target: editing, values })}
        >
          <Form.Item label="Chuyên khoa">
            <span>
              {editing?.specialtyName} {editing && !editing.specialtyActive && <Tag>Khoa đã ngừng</Tag>}
            </span>
          </Form.Item>
          <Form.Item name="consultFee" label="Phí khám (đ)" extra="Để trống = khoa không thu phí khám.">
            {priceInput(locked(editing?.consultFee))}
          </Form.Item>
          <Form.Item
            name="designationFee"
            label="Phí chỉ định bác sĩ (đ)"
            extra="Thu thêm khi khách chọn bác sĩ của khoa. Để trống = không thu."
          >
            {priceInput(locked(editing?.designationFee))}
          </Form.Item>
        </Form>
      </Modal>
    </>
  )
}
