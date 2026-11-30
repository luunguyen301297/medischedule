import { DeleteOutlined, FilePdfOutlined, InboxOutlined, PlusOutlined, WarningOutlined } from '@ant-design/icons'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { App, Button, Empty, Form, Image, Input, Modal, Popconfirm, Select, Spin, Tag, Upload, type UploadFile } from 'antd'
import { useEffect, useState } from 'react'
import { errorMessage } from '@/shared/api/http'
import { DOCUMENT_TYPE_LABEL, documentsApi, type StaffDocument, type StaffDocumentType } from './api'
import { applyError, fmtDate } from './profileShared'

const MAX_MB = 10
const ACCEPT = ['image/jpeg', 'image/png', 'image/webp', 'application/pdf']
const isImage = (d: StaffDocument) => d.contentType.startsWith('image/')
const docsKey = (userId: number) => ['admin-staff-documents', userId]
const fileKey = (id: number) => ['admin-staff-document-file', id]

/** Blob của file giấy tờ (cần JWT nên không dùng thẳng URL làm src). Cache Blob, không cache object URL. */
function useDocumentBlob(id: number, enabled: boolean) {
  const { data, isError } = useQuery({
    queryKey: fileKey(id),
    queryFn: () => documentsApi.fileBlob(id),
    enabled,
    staleTime: Infinity,
    retry: false,
  })
  const [url, setUrl] = useState<string>()
  useEffect(() => {
    if (!data) return
    const u = URL.createObjectURL(data)
    setUrl(u)
    return () => URL.revokeObjectURL(u)
  }, [data])
  return { url, isError }
}

function ImageThumb({ doc }: { doc: StaffDocument }) {
  const { url, isError } = useDocumentBlob(doc.id, true)
  if (isError)
    return (
      <div className="staff-doc-error" role="img" aria-label={`Không tải được ảnh ${doc.name}`}>
        <WarningOutlined />
        <span>Không tải được ảnh</span>
      </div>
    )
  return url ? (
    <Image src={url} alt={doc.name} className="staff-doc-img" rootClassName="staff-doc-img-root" />
  ) : (
    <Spin size="small" />
  )
}

/** PDF chỉ tải khi bấm mở; mở tab trước (tránh bị chặn popup) rồi gán URL khi tải xong. */
function PdfThumb({ doc }: { doc: StaffDocument }) {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [opening, setOpening] = useState(false)
  const open = async () => {
    const tab = window.open('', '_blank')
    // Không cho tab mới truy cập ngược trang quản trị (không dùng 'noopener' vì khi đó window.open trả null)
    if (tab) tab.opener = null
    setOpening(true)
    try {
      const blob = await qc.fetchQuery({ queryKey: fileKey(doc.id), queryFn: () => documentsApi.fileBlob(doc.id), staleTime: Infinity })
      const u = URL.createObjectURL(blob)
      if (tab) tab.location.href = u
      else window.open(u, '_blank', 'noopener')
      // Tab đã nạp xong file thì thu hồi URL
      setTimeout(() => URL.revokeObjectURL(u), 60_000)
    } catch (e) {
      tab?.close()
      message.error(errorMessage(e))
    } finally {
      setOpening(false)
    }
  }
  return (
    <button type="button" className="staff-doc-pdf" onClick={open} aria-label={`Mở PDF ${doc.name}`}>
      {opening ? <Spin size="small" /> : <FilePdfOutlined />}
      <span>PDF</span>
    </button>
  )
}

function DocumentCard({ doc, onRemove, removing }: { doc: StaffDocument; onRemove: () => void; removing: boolean }) {
  return (
    <div className="staff-doc-card">
      <div className="staff-doc-preview">{isImage(doc) ? <ImageThumb doc={doc} /> : <PdfThumb doc={doc} />}</div>
      <div className="staff-doc-meta">
        <Tag className="staff-doc-type">{DOCUMENT_TYPE_LABEL[doc.type]}</Tag>
        <div className="staff-doc-name" title={doc.name}>{doc.name}</div>
        <div className="staff-doc-date">Tải lên {fmtDate(doc.uploadedAt)}</div>
      </div>
      <Popconfirm title="Xoá giấy tờ này?" okText="Xoá" cancelText="Hủy" okButtonProps={{ danger: true }} onConfirm={onRemove}>
        <Button
          className="staff-doc-remove"
          size="small"
          danger
          icon={<DeleteOutlined />}
          loading={removing}
          aria-label={`Xoá giấy tờ ${doc.name}`}
        />
      </Popconfirm>
    </div>
  )
}

interface AddValues {
  type?: StaffDocumentType
  name?: string
  file?: UploadFile[]
}

function AddDocumentModal({ userId, open, onClose }: { userId: number; open: boolean; onClose: () => void }) {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [form] = Form.useForm<AddValues>()
  const [saving, setSaving] = useState(false)

  const submit = async (v: AddValues) => {
    setSaving(true)
    try {
      await documentsApi.add(userId, { type: v.type!, name: v.name!.trim(), file: v.file![0].originFileObj as File })
      await qc.invalidateQueries({ queryKey: docsKey(userId) })
      message.success('Đã thêm giấy tờ')
      onClose()
    } catch (e) {
      applyError(
        form,
        e,
        { INVALID_DOCUMENT_FILE: 'file', DOCUMENT_TOO_LARGE: 'file', INVALID_DOCUMENT_NAME: 'name', INVALID_DOCUMENT_TYPE: 'type' },
        [],
        message.error,
      )
    } finally {
      setSaving(false)
    }
  }

  return (
    <Modal
      title="Thêm giấy tờ"
      open={open}
      width={480}
      destroyOnClose
      onCancel={onClose}
      okText="Lưu"
      cancelText="Hủy"
      confirmLoading={saving}
      onOk={() => form.submit()}
    >
      <Form form={form} layout="vertical" name={`staff-doc-add-${userId}`} onFinish={submit} requiredMark={false} preserve={false}>
        <Form.Item name="type" label="Loại giấy tờ" rules={[{ required: true, message: 'Chọn loại giấy tờ' }]}>
          <Select
            placeholder="Chọn loại"
            options={(Object.keys(DOCUMENT_TYPE_LABEL) as StaffDocumentType[]).map((t) => ({ value: t, label: DOCUMENT_TYPE_LABEL[t] }))}
          />
        </Form.Item>
        <Form.Item
          name="name"
          label="Tên giấy tờ"
          rules={[
            { required: true, whitespace: true, message: 'Nhập tên giấy tờ' },
            { max: 150, message: 'Tên giấy tờ tối đa 150 ký tự' },
          ]}
        >
          <Input placeholder="VD: Chứng chỉ hành nghề khám bệnh" maxLength={150} showCount />
        </Form.Item>
        <Form.Item
          name="file"
          label="File (ảnh JPG, PNG, WEBP hoặc PDF, tối đa 10 MB)"
          valuePropName="fileList"
          getValueFromEvent={(e: { fileList: UploadFile[] }) => e.fileList.slice(-1)}
          rules={[
            {
              validator: async (_, list?: UploadFile[]) => {
                const f = list?.[0]
                if (!f) throw new Error('Chọn file giấy tờ')
                if (!ACCEPT.includes(f.type ?? '')) throw new Error('Chỉ nhận ảnh JPG, PNG, WEBP hoặc PDF')
                if ((f.size ?? 0) > MAX_MB * 1024 * 1024) throw new Error(`File tối đa ${MAX_MB} MB`)
              },
            },
          ]}
        >
          <Upload.Dragger accept={ACCEPT.join(',')} maxCount={1} beforeUpload={() => false}>
            <p className="ant-upload-drag-icon">
              <InboxOutlined />
            </p>
            <p className="ant-upload-text">Bấm hoặc kéo file vào đây</p>
          </Upload.Dragger>
        </Form.Item>
      </Form>
    </Modal>
  )
}

/**
 * Nhóm "Chứng chỉ & bằng cấp": lưới thẻ giấy tờ, thêm/xoá có hiệu lực ngay (không theo nút Sửa của dialog).
 * hasProfile=false: nhân viên chưa có hồ sơ, chỉ báo cần lưu hồ sơ trước.
 */
export default function StaffDocumentsSection({ userId, hasProfile }: { userId: number; hasProfile: boolean }) {
  const { message } = App.useApp()
  const qc = useQueryClient()
  const [adding, setAdding] = useState(false)
  const { data, isLoading, error } = useQuery({ queryKey: docsKey(userId), queryFn: () => documentsApi.list(userId), enabled: hasProfile })
  const remove = useMutation({
    mutationFn: (id: number) => documentsApi.remove(id),
    onSuccess: (_, id) => {
      qc.removeQueries({ queryKey: fileKey(id) })
      message.success('Đã xoá giấy tờ')
      return qc.invalidateQueries({ queryKey: docsKey(userId) })
    },
    onError: (e) => message.error(errorMessage(e)),
  })

  const addButton = (
    <Button icon={<PlusOutlined />} onClick={() => setAdding(true)}>
      Thêm giấy tờ
    </Button>
  )

  let body
  if (!hasProfile) body = <div className="staff-profile-note">Lưu hồ sơ nhân viên trước để thêm giấy tờ.</div>
  else if (isLoading) body = <Spin />
  else if (error) body = <div className="staff-profile-note">{errorMessage(error)}</div>
  else if (!data?.length) body = <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Chưa có giấy tờ nào">{addButton}</Empty>
  else
    body = (
      <Image.PreviewGroup>
        <div className="staff-doc-grid">
          {data.map((d) => (
            <DocumentCard
              key={d.id}
              doc={d}
              removing={remove.isPending && remove.variables === d.id}
              onRemove={() => remove.mutate(d.id)}
            />
          ))}
        </div>
      </Image.PreviewGroup>
    )

  return (
    <section className="staff-profile-group" aria-labelledby={`staff-docs-${userId}`}>
      <div className="staff-profile-group-head">
        <h3 id={`staff-docs-${userId}`}>Chứng chỉ & bằng cấp</h3>
        {hasProfile && !!data?.length && addButton}
      </div>
      {body}
      {hasProfile && <AddDocumentModal userId={userId} open={adding} onClose={() => setAdding(false)} />}
    </section>
  )
}
