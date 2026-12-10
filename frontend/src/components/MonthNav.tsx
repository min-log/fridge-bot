import { monthLabel, shiftMonth, thisMonth } from './months'

/** 이전 달 ‹ 2026년 12월 › 다음 달. 이번 달보다 뒤로는 가지 않는다 */
export function MonthNav({ month, onChange }: { month: string; onChange: (month: string) => void }) {
  const current = thisMonth()
  return (
    <div className="flex items-center justify-between">
      <button type="button" onClick={() => onChange(shiftMonth(month, -1))} aria-label="이전 달" className="flex size-10 items-center justify-center rounded-xl">
        ‹
      </button>
      <h2 className="text-[17px] font-bold" aria-live="polite">
        {monthLabel(month)}
      </h2>
      <button
        type="button"
        onClick={() => onChange(shiftMonth(month, 1))}
        disabled={month >= current}
        aria-label="다음 달"
        className="flex size-10 items-center justify-center rounded-xl disabled:opacity-30"
      >
        ›
      </button>
    </div>
  )
}
