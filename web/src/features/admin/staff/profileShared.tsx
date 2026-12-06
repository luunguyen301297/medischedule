import { EditOutlined } from '@ant-design/icons'
import { Button, Descriptions, Form, Modal, type DescriptionsProps, type FormInstance } from 'antd'
import type { NamePath } from 'antd/es/form/interface'
import type { Rule } from 'antd/es/form'
import type { ReactNode } from 'react'
import { errorCode, errorMessage, fieldErrors } from '@/shared/api/http'

export const dash = (v: string | number | null | undefined) => (v == null || v === '' ? '—' : v)
export const fmtDate = (d: string | null) => (d ? new Date(d).toLocaleDateString('vi-VN') : '—')
export const blank = (v: string | null | undefined) => (v && v.trim() ? v.trim() : null)

/** Một dòng của bảng hồ sơ: view khi xem, edit (nếu có) khi đang sửa. */
export interface Row {
  key: string
  label: ReactNode
  view: ReactNode
  edit?: ReactNode
}

/** Bảng hồ sơ sửa tại chỗ: đang sửa thì ô giá trị thành control, giữ nguyên bố cục. Mặc định một cột. */
export const InfoTable = ({
  title,
  extra,
  rows,
  editing,
  column = 1,
}: {
  title?: ReactNode
  extra?: ReactNode
  rows: Row[]
  editing: boolean
  column?: DescriptionsProps['column']
}) => (
  <Descriptions
    title={title}
    extra={extra}
    column={column}
    bordered
    size="small"
    labelStyle={column === 1 ? { width: 200 } : undefined}
    items={rows.map((r) => ({ key: r.key, label: r.label, children: editing && r.edit ? r.edit : r.view }))}
  />
)

/** Form.Item gọn để đặt trong ô bảng. */
export const cell = (name: NamePath, control: ReactNode, rules?: Rule[], extra?: { valuePropName?: string }) => (
  <Form.Item name={name} rules={rules} style={{ margin: 0 }} {...extra}>
    {control}
  </Form.Item>
)

/** Gắn lỗi backend vào ô: lỗi theo trường (body.fields) hoặc mã lỗi → trường; còn lại báo toast. */
export function applyError(form: FormInstance, e: unknown, codes: Record<string, string>, prefix: (string | number)[], toast: (m: string) => void) {
  const fields = fieldErrors(e)
  const field = codes[errorCode(e) ?? '']
  if (fields) form.setFields(Object.entries(fields).map(([n, err]) => ({ name: [...prefix, n], errors: [err] })))
  else if (field) form.setFields([{ name: [...prefix, field], errors: [errorMessage(e)] }])
  else toast(errorMessage(e))
}

/** Khung dialog hồ sơ: một nút Sửa duy nhất ở chân; đang sửa thì thành Hủy / Lưu. */
export function ProfileModal(props: {
  title: string
  open: boolean
  width: number
  editing: boolean
  saving: boolean
  onClose: () => void
  onEdit: () => void
  onCancelEdit: () => void
  onSave: () => void
  children: ReactNode
}) {
  const { editing, saving } = props
  return (
    <Modal
      title={props.title}
      open={props.open}
      width={props.width}
      centered
      destroyOnClose
      // Chiều cao cố định, chỉ thân dialog cuộn; tiêu đề và nút ở chân đứng yên
      styles={{ body: { height: 'min(640px, calc(100vh - 200px))', overflowY: 'auto', marginInline: -24, paddingInline: 24 } }}
      onCancel={props.onClose}
      footer={
        editing ? (
          <>
            <Button onClick={props.onCancelEdit} disabled={saving}>Hủy</Button>
            <Button type="primary" loading={saving} onClick={props.onSave}>Lưu</Button>
          </>
        ) : (
          <Button type="primary" icon={<EditOutlined />} onClick={props.onEdit}>Sửa</Button>
        )
      }
    >
      {props.children}
    </Modal>
  )
}
