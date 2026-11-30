import { useQuery } from '@tanstack/react-query'
import { http } from '@/shared/api/http'

/** Phí chỉ định bác sĩ đang áp dụng của một khoa (price-list AC-17). */
export interface DesignationFee { specialtyId: number; fee: number }

export const vnd = (n: number) => `${n.toLocaleString('vi-VN')} đ`

/**
 * Phụ phí sẽ chốt khi chọn bác sĩ thuộc khoa specialtyId; 0 = khoa chưa có phí hoặc chưa chọn bác sĩ.
 * Bảng phí nhỏ nên tải một lần cho mọi form đặt lịch.
 */
export function useDesignationFee(specialtyId: number | null | undefined): number {
  const fees = useQuery({
    queryKey: ['public', 'designation-fees'],
    queryFn: () => http.get<DesignationFee[]>('/public/designation-fees').then((r) => r.data),
    staleTime: 5 * 60_000,
  })
  if (specialtyId == null) return 0
  return fees.data?.find((f) => f.specialtyId === specialtyId)?.fee ?? 0
}
