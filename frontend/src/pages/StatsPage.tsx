import { useState } from 'react'
import { useMonthlyStats } from '../api/queries'
import type { MonthlyStats } from '../api/types'
import { SubPage } from '../components/Layout'
import { ErrorText } from '../components/ui'

type Month = MonthlyStats['months'][number]

const won = (value: number) => `${Math.round(value).toLocaleString('ko-KR')}원`

const shortMonth = (month: string) => `${Number(month.slice(5))}월`

const PERIODS = [6, 12] as const

/**
 * 월별 추이 (기획 5. 성공 기준): 달마다 식비, 그리고 먹었어요·버렸어요 중 버린 비율.
 * 두 숫자는 단위가 달라 차트를 나눈다. 표로 보기에 모든 숫자가 있다
 */
export default function StatsPage() {
  const [months, setMonths] = useState<(typeof PERIODS)[number]>(6)
  const stats = useMonthlyStats(months)

  return (
    <SubPage title="월별 추이">
      <div role="group" aria-label="기간" className="flex gap-2">
        {PERIODS.map((p) => (
          <button
            key={p}
            type="button"
            aria-pressed={months === p}
            onClick={() => setMonths(p)}
            className="rounded-full px-3.5 py-1.5 text-sm font-semibold ring-1 ring-[#dcdcd8] aria-pressed:bg-[#111111] aria-pressed:text-white aria-pressed:ring-[#111111]"
          >
            {p}개월
          </button>
        ))}
      </div>
      {stats.isPending && <p className="py-6 text-sm text-[#8a8a85]">불러오는 중…</p>}
      <ErrorText error={stats.error} />
      {stats.data && <StatsBody months={stats.data.months} />}
    </SubPage>
  )
}

function StatsBody({ months }: { months: Month[] }) {
  const latest = months[months.length - 1]
  return (
    <div>
      <ColumnChart
        key={`spending-${months.length}`}
        title="식비"
        hasData={months.some((m) => m.spending > 0)}
        summary={`이번 달 ${won(latest.spending)}`}
        months={months}
        value={(m) => m.spending}
        max={Math.max(...months.map((m) => m.spending))}
        label={(m) => won(m.spending)}
        detail={(m) => `영수증 ${m.receipts}장`}
        empty="확정한 영수증이 없어요"
      />
      <ColumnChart
        key={`discard-${months.length}`}
        title="버린 비율"
        hasData={months.some((m) => m.discardPercent !== null)}
        summary={latest.discardPercent === null ? '이번 달 먹었어요·버렸어요 기록이 없어요' : `이번 달 ${latest.discardPercent}%`}
        months={months}
        value={(m) => m.discardPercent}
        max={100}
        label={(m) => (m.discardPercent === null ? '기록 없음' : `${m.discardPercent}%`)}
        detail={(m) => `먹음 ${m.consumed} · 버림 ${m.discarded} (기한 지남 ${m.expiredDiscarded})`}
        empty="먹었어요·버렸어요 기록이 없어요"
        note="버린 건수 ÷ (먹은 건수 + 버린 건수). 낮을수록 좋아요."
      />
      <details className="mt-6 rounded-2xl bg-[#f4f4f2] p-4 text-sm">
        <summary className="cursor-pointer font-semibold">표로 보기</summary>
        <table className="mt-3 w-full tabular-nums">
          <thead className="text-left text-xs text-[#6b6b66]">
            <tr>
              <th className="py-1 font-semibold">달</th>
              <th className="py-1 text-right font-semibold">식비</th>
              <th className="py-1 text-right font-semibold">먹음</th>
              <th className="py-1 text-right font-semibold">버림</th>
              <th className="py-1 text-right font-semibold">버린 비율</th>
            </tr>
          </thead>
          <tbody>
            {months.map((m) => (
              <tr key={m.month} className="border-t border-[#e6e6e3]">
                <td className="py-1.5">{m.month}</td>
                <td className="py-1.5 text-right">{won(m.spending)}</td>
                <td className="py-1.5 text-right">{m.consumed}</td>
                <td className="py-1.5 text-right">{m.discarded}</td>
                <td className="py-1.5 text-right">{m.discardPercent === null ? '-' : `${m.discardPercent}%`}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </details>
    </div>
  )
}

/**
 * 한 계열 세로 막대. 막대마다 누르거나 올리면 위에 그달 숫자가 보인다.
 * 값 글씨는 고른 달(처음엔 이번 달) 하나만 막대 위에 붙인다: 모든 막대에 숫자를 달지 않는다
 */
function ColumnChart({
  title,
  hasData,
  summary,
  months,
  value,
  max,
  label,
  detail,
  empty,
  note,
}: {
  title: string
  hasData: boolean
  summary: string
  months: Month[]
  value: (m: Month) => number | null
  max: number
  label: (m: Month) => string
  detail: (m: Month) => string
  empty: string
  note?: string
}) {
  const [picked, setPicked] = useState(months.length - 1)
  const current = months[picked]
  return (
    <section aria-label={title} className="mt-6">
      <div className="flex items-baseline justify-between">
        <h3 className="text-[15px] font-bold text-[#6b6b66]">{title}</h3>
        <p className="text-sm font-semibold">{summary}</p>
      </div>
      {!hasData ? (
        <p className="py-6 text-sm text-[#6b6b66]">{empty}</p>
      ) : (
        <>
          <p aria-live="polite" className="mt-2 text-sm text-[#4a4a46]">
            <span className="font-semibold text-[#111111]">{shortMonth(current.month)}</span> {label(current)}
            <span className="ml-1.5 text-xs text-[#8a8a85]">{detail(current)}</span>
          </p>
          <div className="mt-2 flex h-36 items-end gap-0.5 border-b border-[#e6e6e3]">
            {months.map((m, i) => {
              const v = value(m)
              const height = v === null || max <= 0 ? 0 : (v / max) * 100
              return (
                <button
                  key={m.month}
                  type="button"
                  aria-label={`${shortMonth(m.month)} ${label(m)}`}
                  aria-pressed={i === picked}
                  onClick={() => setPicked(i)}
                  onMouseEnter={() => setPicked(i)}
                  onFocus={() => setPicked(i)}
                  className="flex h-full flex-1 items-end justify-center"
                >
                  <span
                    className={`block w-full max-w-6 rounded-t ${i === picked ? 'bg-[#111111]' : 'bg-[#bdbdb8]'}`}
                    style={{ height: `${height}%`, minHeight: v ? 2 : 0 }}
                  />
                </button>
              )
            })}
          </div>
          <div className="mt-1 flex gap-0.5 text-center text-[11px] text-[#8a8a85]" aria-hidden="true">
            {months.map((m) => (
              <span key={m.month} className="flex-1">
                {shortMonth(m.month)}
              </span>
            ))}
          </div>
          {note && <p className="mt-2 text-xs text-[#8a8a85]">{note}</p>}
        </>
      )}
    </section>
  )
}
