import { useState } from 'react'
import { parseIso, todayIso, toIso, WEEKDAYS } from './dates'

/**
 * 한 달씩 보는 달력. 날짜를 누르면 onSelect로 'YYYY-MM-DD'를 넘긴다.
 * 지난 날짜도 고를 수 있다 (이미 지난 재료를 넣는 경우)
 */
export default function Calendar({ value, onSelect, marked }: { value: string; onSelect: (iso: string) => void; marked?: string }) {
  const [y0, m0] = parseIso(value || todayIso())
  const [view, setView] = useState({ y: y0, m: m0 })
  const today = todayIso()

  const firstWeekday = new Date(view.y, view.m - 1, 1).getDay()
  const days = new Date(view.y, view.m, 0).getDate()
  const cells: (number | null)[] = [...Array<null>(firstWeekday).fill(null), ...Array.from({ length: days }, (_, i) => i + 1)]
  const move = (delta: number) =>
    setView(({ y, m }) => {
      const next = m + delta
      return next < 1 ? { y: y - 1, m: 12 } : next > 12 ? { y: y + 1, m: 1 } : { y, m: next }
    })

  return (
    <div className="rounded-2xl bg-[#f4f4f2] p-3">
      <div className="mb-1 flex items-center justify-between">
        <button type="button" onClick={() => move(-1)} aria-label="이전 달" className="flex size-10 items-center justify-center rounded-xl">
          <Chevron dir="left" />
        </button>
        <p className="text-[15px] font-bold" aria-live="polite">
          {view.y}년 {view.m}월
        </p>
        <button type="button" onClick={() => move(1)} aria-label="다음 달" className="flex size-10 items-center justify-center rounded-xl">
          <Chevron dir="right" />
        </button>
      </div>
      <div className="grid grid-cols-7 text-center text-xs text-[#8a8a85]">
        {WEEKDAYS.map((w) => (
          <span key={w} className="py-1.5">
            {w}
          </span>
        ))}
      </div>
      <div className="grid grid-cols-7 gap-y-1 text-center">
        {cells.map((d, i) => {
          if (d === null) return <span key={`blank-${i}`} />
          const iso = toIso(view.y, view.m, d)
          const selected = iso === value
          const past = iso < today
          return (
            <button
              key={iso}
              type="button"
              onClick={() => onSelect(iso)}
              aria-label={`${view.m}월 ${d}일`}
              aria-pressed={selected}
              className={`relative mx-auto flex size-10 items-center justify-center rounded-full text-[15px] ${
                selected ? 'bg-[#111111] font-bold text-white' : past ? 'text-[#b8b8b3]' : 'text-[#111111]'
              } ${iso === today && !selected ? 'font-bold ring-1 ring-[#111111]/25' : ''}`}
            >
              {d}
              {iso === marked && !selected && <span className="absolute bottom-1 size-1 rounded-full bg-[#2f7d4f]" aria-hidden="true" />}
            </button>
          )
        })}
      </div>
    </div>
  )
}

function Chevron({ dir }: { dir: 'left' | 'right' }) {
  return (
    <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d={dir === 'left' ? 'M15 18l-6-6 6-6' : 'M9 6l6 6-6 6'} />
    </svg>
  )
}
