import { EditOutlined, PlusOutlined, SearchOutlined } from '@ant-design/icons'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Alert, App, Button, Empty, Form, Input, InputNumber, Modal, Select, Switch, Table, Tag } from 'antd'
import type { ColumnsType } from 'antd/es/table'
import { useMemo, useState } from 'react'
import { vnd } from '@/features/landing'
import { errorCode, errorMessage, fieldErrors } from '@/shared/api/http'
import { specialtyApi } from '../specialty/api'
import { priceApi, SERVICE_TYPE_LABEL, type PriceFilter, type PriceItem, type PriceRequest, type ServiceType } from './api'

const KEY = ['admin', 'services'] as const
const TYPES = Object.entries(SERVICE_TYPE_LABEL).map(([value, label]) => ({ value: value as ServiceType, label }))
const MAX_PRICE = 999_999_999_999

type PriceForm = { name: string; type: ServiceType; specialtyId?: number | null; price: number }

/** Cài đặt › Bảng giá: phí khám, cận lâm sàng, phí chỉ định bác sĩ theo khoa (spec price-list). */
export default function PriceListPage() {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [filter, setFilter] = useState<PriceFilter>({})
  // undefined = đóng, null = thêm mới
  const [editing, setEditing] = useState<PriceItem | null>()
  const [form] = Form.useForm<PriceForm>()
  const type = Form.useWatch('type', form)

  // Bảng giá nhỏ: tải hết một lần, lọc tại chỗ cho mượt khi gõ
  const list = useQuery({ queryKey: KEY, queryFn: () => priceApi.list({}) })
  const rows = useMemo(() => {
    const q = filter.q?.trim().toLowerCase()
    return (list.data ?? []).filter((s) => (!filter.type || s.type === filter.type)
      && (!filter.specialtyId || s.specialtyId === filter.specialtyId)
      && (!q || s.name.toLowerCase().includes(q)))
  }, [list.data, filter])
  const specialties = useQuery({ queryKey: ['admin', 'specialties'], queryFn: specialtyApi.list })
  const refresh = () => qc.invalidateQueries({ queryKey: KEY })

  const toggle = useMutation({
    mutationFn: ({ id, value }: { id: number; value: boolean }) => priceApi.setActive(id, value),
    onSuccess: (r) => { message.success(r.active ? 'Đã mở lại dịch vụ' : 'Đã ngừng dịch vụ') },
    onError: (e) => { message.error(errorMessage(e)) },
    onSettled: refresh,
  })

  const save = useMutation({
    mutationFn: ({ target, values }: { target: PriceItem | null; values: PriceForm }) => {
      const body: PriceRequest = {
        name: values.name.trim(),
        type: values.type,
        specialtyId: values.specialtyId ?? null,
        price: values.price,
      }
      return target ? priceApi.update(target.id, body) : priceApi.create(body)
    },
    onSuccess: () => {
      message.success('Đã lưu')
      setEditing(undefined)
    },
    onError: (e) => {
      const fields = fieldErrors(e)
      const code = errorCode(e)
      if (fields) form.setFields(Object.entries(fields).map(([name, err]) => ({ name: name as keyof PriceForm, errors: [err] })))
      else if (code === 'SERVICE_NAME_EXISTS') form.setFields([{ name: 'name', errors: [errorMessage(e)] }])
      else if (code && ['DESIGNATION_FEE_EXISTS', 'SPECIALTY_REQUIRED', 'SPECIALTY_INVALID'].includes(code)) {
        form.setFields([{ name: 'specialtyId', errors: [errorMessage(e)] }])
      } else message.error(errorMessage(e))
    },
    onSettled: refresh,
  })

  const open = (item: PriceItem | null) => {
    form.resetFields()
    form.setFieldsValue(
      item
        ? { name: item.name, type: item.type, specialtyId: item.specialtyId, price: item.price }
        : { type: filter.type ?? 'CONSULT', specialtyId: filter.specialtyId },
    )
    setEditing(item)
  }

  // Chỉ chọn được khoa đang hoạt động; khi sửa vẫn giữ khoa đã ngừng của chính dịch vụ (AC-10)
  const specialtyOptions = (specialties.data ?? [])
    .filter((s) => s.active || s.id === editing?.specialtyId)
    .map((s) => ({ value: s.id, label: s.active ? s.name : `${s.name} (đã ngừng)` }))

  const columns: ColumnsType<PriceItem> = [
    {
      title: 'Dịch vụ',
      dataIndex: 'name',
      render: (v: string, s) => <>{v} {!s.active && <Tag>Ngừng</Tag>}</>,
    },
    { title: 'Loại', dataIndex: 'type', width: 170, render: (v: ServiceType) => SERVICE_TYPE_LABEL[v] },
    { title: 'Chuyên khoa', dataIndex: 'specialtyName', width: 180, render: (v: string | null) => v ?? 'Dùng chung' },
    { title: 'Giá', dataIndex: 'price', width: 140, align: 'right', render: (v: number) => vnd(v) },
    {
      title: 'Đang áp dụng',
      dataIndex: 'active',
      width: 130,
      align: 'center',
      render: (v: boolean, s) => (
        <Switch
          checked={v}
          disabled={toggle.isPending}
          onChange={(value) => toggle.mutate({ id: s.id, value })}
          aria-label={`${v ? 'Ngừng' : 'Mở lại'} ${s.name}`}
        />
      ),
    },
    {
      title: 'Sửa',
      width: 70,
      align: 'center',
      render: (_, s) => <Button type="text" icon={<EditOutlined />} aria-label={`Sửa ${s.name}`} onClick={() => open(s)} />,
    },
  ]

  return (
    <div className="admin-page">
      <div className="admin-head">
        <div>
          <h1>Bảng giá</h1>
          <p>Giá khám, cận lâm sàng và phụ phí khi khách chỉ định bác sĩ của từng khoa.</p>
        </div>
        <Button type="primary" icon={<PlusOutlined />} onClick={() => open(null)}>
          Thêm dịch vụ
        </Button>
      </div>

      <div className="admin-toolbar">
        <Input
          allowClear
          prefix={<SearchOutlined aria-hidden="true" />}
          placeholder="Tìm theo tên dịch vụ"
          aria-label="Tìm theo tên dịch vụ"
          style={{ width: 260 }}
          onChange={(e) => setFilter((f) => ({ ...f, q: e.target.value || undefined }))}
        />
        <Select
          allowClear
          placeholder="Tất cả loại"
          aria-label="Lọc theo loại"
          style={{ width: 200 }}
          options={TYPES}
          onChange={(v?: ServiceType) => setFilter((f) => ({ ...f, type: v }))}
        />
        <Select
          allowClear
          showSearch
          optionFilterProp="label"
          placeholder="Tất cả chuyên khoa"
          aria-label="Lọc theo chuyên khoa"
          style={{ width: 220 }}
          loading={specialties.isLoading}
          options={(specialties.data ?? []).map((s) => ({ value: s.id, label: s.name }))}
          onChange={(v?: number) => setFilter((f) => ({ ...f, specialtyId: v }))}
        />
      </div>

      <div className="admin-scroll">
        {list.isError && <Alert type="error" showIcon message={errorMessage(list.error)} />}
        <Table
          rowKey="id"
          columns={columns}
          dataSource={rows}
          loading={list.isLoading}
          pagination={false}
          locale={{ emptyText: <Empty description="Chưa có dịch vụ nào" /> }}
          scroll={rows.length ? { x: 'max-content' } : undefined}
        />
      </div>

      <Modal
        title={`${editing ? 'Sửa' : 'Thêm'} dịch vụ`}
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
          name="price-item"
          layout="vertical"
          requiredMark={false}
          onFinish={(values) => editing !== undefined && !save.isPending && save.mutate({ target: editing, values })}
        >
          <Form.Item name="type" label="Loại" rules={[{ required: true, message: 'Chọn loại dịch vụ' }]}>
            <Select options={TYPES} />
          </Form.Item>
          <Form.Item
            name="name"
            label="Tên dịch vụ"
            rules={[
              { required: true, whitespace: true, message: 'Nhập tên dịch vụ' },
              { max: 200, message: 'Tối đa 200 ký tự' },
            ]}
          >
            <Input autoComplete="off" placeholder="VD: Phí khám Nhi" />
          </Form.Item>
          <Form.Item
            name="specialtyId"
            label="Chuyên khoa"
            extra={type === 'DESIGNATION_FEE' ? 'Mỗi chuyên khoa chỉ có một phí chỉ định đang áp dụng.' : 'Bỏ trống = dùng chung.'}
            rules={[{ required: type === 'DESIGNATION_FEE', message: 'Phí chỉ định phải gắn với một chuyên khoa' }]}
          >
            <Select
              allowClear
              showSearch
              optionFilterProp="label"
              placeholder={type === 'DESIGNATION_FEE' ? 'Chọn chuyên khoa' : 'Dùng chung'}
              loading={specialties.isLoading}
              options={specialtyOptions}
            />
          </Form.Item>
          <Form.Item
            name="price"
            label="Giá (đ)"
            rules={[{ required: true, message: 'Nhập giá' }]}
          >
            <InputNumber<number>
              min={0}
              max={MAX_PRICE}
              precision={0}
              step={10_000}
              style={{ width: '100%' }}
              formatter={(v) => (v == null ? '' : `${v}`.replace(/\B(?=(\d{3})+(?!\d))/g, '.'))}
              parser={(v) => Number((v ?? '').replace(/\D/g, ''))}
              placeholder="VD: 150.000"
            />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  )
}
