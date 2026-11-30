import { Switch, Tag } from 'antd'
import { ROLE_LABEL, type UserResponse } from '@/features/auth'
import AvatarField, { AvatarView } from '@/shared/ui/AvatarField'
import type { StaffProfile } from './api'
import { cell } from './profileShared'

/** Phần đầu hồ sơ: ảnh, họ tên, vai trò, tình trạng, chuyên khoa. Đang sửa thì ảnh và tình trạng thành control. */
export default function StaffProfileHeader({ user, profile, editing }: { user: UserResponse; profile?: StaffProfile; editing: boolean }) {
  const status = !profile ? (
    <Tag>Chưa có hồ sơ</Tag>
  ) : profile.active ? (
    <Tag color="green">Đang làm việc</Tag>
  ) : (
    <Tag>Đã nghỉ việc</Tag>
  )
  return (
    <div className="staff-profile-head">
      <div className="staff-profile-avatar">
        {editing ? cell(['profile', 'avatarUrl'], <AvatarField />) : <AvatarView src={profile?.avatarUrl} size={72} />}
      </div>
      <div className="staff-profile-ident">
        <div className="staff-profile-name">{user.fullName}</div>
        <div className="staff-profile-tags">
          <Tag className="staff-profile-role">{ROLE_LABEL[user.role]}</Tag>
          {editing
            ? cell(['profile', 'active'], <Switch checkedChildren="Đang làm" unCheckedChildren="Nghỉ việc" aria-label="Tình trạng" />, undefined, {
                valuePropName: 'checked',
              })
            : status}
        </div>
        {user.role === 'DOCTOR' && profile?.specialtyName && !editing && (
          <div className="staff-profile-sub">Chuyên khoa {profile.specialtyName}</div>
        )}
      </div>
    </div>
  )
}
