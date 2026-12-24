import type { SafetyWarning } from './api'

export interface SafetyDrugInput {
  drugId: number
  drugName: string
  activeIngredient: string
}

function norm(s?: string | null) {
  return (s ?? '')
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/đ/g, 'd')
    .replace(/Đ/g, 'D')
    .toLowerCase()
    .trim()
}

/**
 * Kiểm nhanh khi đang sửa đơn; tương tác, liều, dị ứng chéo và AI chỉ có ở backend sau khi lưu nháp.
 * Công thức kiểm tra dị ứng & trùng hoạt chất trên trình duyệt, đồng bộ 1-1 với
 * DoctorPrescriptionService.checkSafety (kể cả ngưỡng độ dài >= 3 ký tự).
 */
export function computePrescriptionWarnings(rows: SafetyDrugInput[], allergyNote: string | null): SafetyWarning[] {
  const out: SafetyWarning[] = []
  const rawTokens = (allergyNote ?? '').split(/[,;\n/|]+/)

  const byIng = new Map<string, SafetyDrugInput[]>()
  for (const r of rows) {
    const nName = norm(r.drugName)
    const nIng = norm(r.activeIngredient)
    for (const rawTk of rawTokens) {
      const tk = norm(rawTk)
      if (tk.length < 3) continue
      const matchName = nName.includes(tk) || (nName.length >= 3 && tk.includes(nName))
      const matchIng = nIng.includes(tk) || (nIng.length >= 3 && tk.includes(nIng))
      if (matchName || matchIng) {
        out.push({
          type: 'ALLERGY',
          drugId: r.drugId,
          drugName: r.drugName,
          activeIngredient: r.activeIngredient,
          message: `Nguy cơ dị ứng với ghi chú "${rawTk.trim()}" (thuốc ${r.drugName}, hoạt chất ${r.activeIngredient})`,
        })
        break
      }
    }
    if (nIng.length >= 3) {
      const arr = byIng.get(nIng) ?? []
      arr.push(r)
      byIng.set(nIng, arr)
    }
  }
  for (const group of byIng.values()) {
    if (group.length > 1) {
      for (const r of group) {
        out.push({
          type: 'DUPLICATE_INGREDIENT',
          drugId: r.drugId,
          drugName: r.drugName,
          activeIngredient: r.activeIngredient,
          message: `Trùng hoạt chất "${r.activeIngredient}" với thuốc khác trong đơn`,
        })
      }
    }
  }
  return out
}
