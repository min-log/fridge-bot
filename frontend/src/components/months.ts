/** 'YYYY-MM' 달을 앞뒤로 옮긴다 */
export function shiftMonth(month: string, delta: number): string {
  const [y, m] = month.split('-').map(Number)
  const d = new Date(y, m - 1 + delta, 1)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`
}

/** 이번 달 (한국 시간). 서버도 같은 기준으로 달을 나눈다 */
export function thisMonth(): string {
  return new Date().toLocaleDateString('sv-SE', { timeZone: 'Asia/Seoul' }).slice(0, 7)
}

export const monthLabel = (month: string) => {
  const [y, m] = month.split('-').map(Number)
  return `${y}년 ${m}월`
}
