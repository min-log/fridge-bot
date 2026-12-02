export const WEEKDAYS = ['일', '월', '화', '수', '목', '금', '토']

/** 'YYYY-MM-DD' ↔ 날짜. 시간대 영향을 받지 않게 연·월·일만 다룬다 */
export const toIso = (y: number, m: number, d: number) => `${y}-${String(m).padStart(2, '0')}-${String(d).padStart(2, '0')}`
export const parseIso = (iso: string) => iso.split('-').map(Number) as [number, number, number]

export function todayIso(): string {
  const now = new Date()
  return toIso(now.getFullYear(), now.getMonth() + 1, now.getDate())
}

/** 12월 8일 (화) */
export function dateWithWeekday(iso: string): string {
  const [y, m, d] = parseIso(iso)
  return `${m}월 ${d}일 (${WEEKDAYS[new Date(y, m - 1, d).getDay()]})`
}

/** 5일, 2주, 3개월, 1년처럼 읽기 쉬운 기간 */
export function daysLabel(days: number): string {
  if (days >= 365 && days % 365 === 0) return `${days / 365}년`
  if (days >= 60 && days % 30 === 0) return `${days / 30}개월`
  if (days >= 14 && days % 7 === 0) return `${days / 7}주`
  return `${days}일`
}
