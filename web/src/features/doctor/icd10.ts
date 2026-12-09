export interface Icd10Entry {
  code: string
  name: string
  chronic?: boolean
}

/** Danh mục mã ICD-10 ngoại trú thường gặp tại phòng khám đa khoa (GĐ-02). */
export const ICD10_CATALOG: Icd10Entry[] = [
  { code: 'J00', name: 'Viêm mũi họng cấp (cảm lạnh thông thường)' },
  { code: 'J02.9', name: 'Viêm họng cấp, không đặc hiệu' },
  { code: 'J03.9', name: 'Viêm amidan cấp' },
  { code: 'J06.9', name: 'Nhiễm trùng đường hô hấp trên cấp' },
  { code: 'J20.9', name: 'Viêm phế quản cấp' },
  { code: 'J30.4', name: 'Viêm mũi dị ứng' },
  { code: 'J45.9', name: 'Hen phế quản', chronic: true },
  { code: 'I10', name: 'Tăng huyết áp vô căn (nguyên phát)', chronic: true },
  { code: 'I20.9', name: 'Cơn đau thắt ngực', chronic: true },
  { code: 'I25.1', name: 'Bệnh tim thiếu máu cục bộ mạn', chronic: true },
  { code: 'E11.9', name: 'Đái tháo đường típ 2 chưa có biến chứng', chronic: true },
  { code: 'E78.5', name: 'Rối loạn chuyển hóa lipoprotein (mỡ máu cao)', chronic: true },
  { code: 'E03.9', name: 'Suy giáp không đặc hiệu', chronic: true },
  { code: 'E66.9', name: 'Béo phì', chronic: true },
  { code: 'K21.0', name: 'Trào ngược dạ dày - thực quản có viêm thực quản' },
  { code: 'K29.7', name: 'Viêm dạ dày - tá tràng' },
  { code: 'K30', name: 'Khó tiêu chức năng' },
  { code: 'K58.9', name: 'Hội chứng ruột kích thích' },
  { code: 'A09', name: 'Tiêu chảy và viêm dạ dày - ruột nhiễm trùng' },
  { code: 'L20.9', name: 'Viêm da cơ địa' },
  { code: 'L23.9', name: 'Viêm da tiếp xúc dị ứng' },
  { code: 'L50.9', name: 'Mày đay' },
  { code: 'L70.0', name: 'Mụn trứng cá thông thường' },
  { code: 'B35.9', name: 'Nhiễm nấm da' },
  { code: 'M54.5', name: 'Đau thắt lưng' },
  { code: 'M54.2', name: 'Đau cột sống cổ' },
  { code: 'M17.9', name: 'Thoái hóa khớp gối', chronic: true },
  { code: 'M10.9', name: 'Bệnh Gút (Gout)', chronic: true },
  { code: 'G43.9', name: 'Đau nửa đầu (Migraine)' },
  { code: 'G47.0', name: 'Rối loạn giấc ngủ (mất ngủ)' },
  { code: 'H10.9', name: 'Viêm kết mạc' },
  { code: 'H66.9', name: 'Viêm tai giữa' },
  { code: 'N39.0', name: 'Nhiễm khuẩn đường tiết niệu' },
  { code: 'R50.9', name: 'Sốt chưa rõ nguyên nhân' },
  { code: 'R51', name: 'Đau đầu' },
  { code: 'Z00.0', name: 'Khám sức khỏe tổng quát' },
]

export const CARE_METRIC_LABEL: Record<'BP_SYS' | 'BP_DIA' | 'GLUCOSE' | 'WEIGHT', { label: string; unit: string }> = {
  BP_SYS: { label: 'Huyết áp tâm thu', unit: 'mmHg' },
  BP_DIA: { label: 'Huyết áp tâm trương', unit: 'mmHg' },
  GLUCOSE: { label: 'Đường huyết', unit: 'mmol/L' },
  WEIGHT: { label: 'Cân nặng', unit: 'kg' },
}
