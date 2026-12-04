import { useState } from 'react'
import { Link } from 'react-router'
import { categoryLabels } from '../api/labels'
import { useSpending } from '../api/queries'
import type { MonthlySpending } from '../api/types'
import { SubPage } from '../components/Layout'
import { ErrorText } from '../components/ui'

const won = (value: number) => `${Math.round(value).toLocaleString('ko-KR')}원`

/** 'YYYY-MM' 달을 앞뒤로 옮긴다 */
function shiftMonth(month: string, delta: number): string {
  const [y, m] = month.split('-').map(Number)
  const d = new Date(y, m - 1 + delta, 1)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`
}

/** 이번 달 (한국 시간). 서버도 같은 기준으로 달을 나눈다 */
function thisMonth(): string {
  return new Date().toLocaleDateString('sv-SE', { timeZone: 'Asia/Seoul' }).slice(0, 7)
}

const monthLabel = (month: string) => {
  const [y, m] = month.split('-').map(Number)
  return `${y}년 ${m}월`
}

/** 식비 통계: 확정한 영수증을 구매일 기준 달로 모아 합계·전월 대비·분류별 금액을 보여 준다 */
export default function SpendingPage() {
  const current = thisMonth()
  const [month, setMonth] = useState(current)
  const spending = useSpending(month)

  return (
    <SubPage title="식비 통계">
      <div className="flex items-center justify-between">
        <button type="button" onClick={() => setMonth(shiftMonth(month, -1))} aria-label="이전 달" className="flex size-10 items-center justify-center rounded-xl">
          ‹
        </button>
        <h2 className="text-[17px] font-bold" aria-live="polite">
          {monthLabel(month)}
        </h2>
        <button
          type="button"
          onClick={() => setMonth(shiftMonth(month, 1))}
          disabled={month >= current}
          aria-label="다음 달"
          className="flex size-10 items-center justify-center rounded-xl disabled:opacity-30"
        >
          ›
        </button>
      </div>
      {spending.isPending && <p className="py-6 text-sm text-[#8a8a85]">불러오는 중…</p>}
      <ErrorText error={spending.error} />
      {spending.data && <SpendingBody data={spending.data} />}
    </SubPage>
  )
}

function SpendingBody({ data }: { data: MonthlySpending }) {
  if (data.receipts.length === 0) {
    return (
      <div className="py-10 text-center">
        <p className="font-bold">이 달에 기록한 식비가 없어요</p>
        <p className="mt-1 text-sm text-[#6b6b66]">영수증을 찍어 냉장고에 넣으면 여기에 모여요.</p>
        {data.previousTotal > 0 && <p className="mt-3 text-sm text-[#6b6b66]">지난달에는 {won(data.previousTotal)} 썼어요.</p>}
      </div>
    )
  }
  const max = data.categories[0]?.amount ?? 0
  const categorySum = data.categories.reduce((sum, c) => sum + c.amount, 0)
  return (
    <div>
      <section aria-label="합계" className="mt-2 rounded-2xl bg-[#f4f4f2] p-5">
        <p className="text-sm text-[#6b6b66]">영수증 {data.receipts.length}장</p>
        <p className="mt-1 text-[32px] font-extrabold leading-tight tabular-nums">{won(data.total)}</p>
        <p className="mt-1 text-sm text-[#4a4a46]">{compareText(data)}</p>
      </section>

      <section aria-label="분류별 금액" className="mt-6">
        <h3 className="mb-2 text-[15px] font-bold text-[#6b6b66]">분류별</h3>
        <ul>
          {data.categories.map((c) => (
            <li key={c.category} className="py-2">
              <div className="flex items-baseline justify-between text-sm">
                <span className="font-semibold">{categoryLabels[c.category]}</span>
                <span className="tabular-nums">
                  {won(c.amount)}
                  <span className="ml-1.5 text-xs text-[#8a8a85]">{Math.round((c.amount / categorySum) * 100)}%</span>
                </span>
              </div>
              {/* 한 계열이라 한 색. 가장 큰 분류를 꽉 채운 길이로 */}
              <div className="mt-1.5 h-2 rounded-full bg-[#eeeeeb]" aria-hidden="true">
                <div className="h-2 rounded-full bg-[#111111]" style={{ width: `${max > 0 ? (c.amount / max) * 100 : 0}%` }} />
              </div>
            </li>
          ))}
        </ul>
        {Math.round(categorySum) !== Math.round(data.total) && (
          <p className="mt-2 text-xs text-[#8a8a85]">분류별 금액은 품목 금액을 더한 값이라 할인 때문에 합계와 다를 수 있어요.</p>
        )}
      </section>

      <section aria-label="영수증" className="mt-6">
        <h3 className="mb-1 text-[15px] font-bold text-[#6b6b66]">영수증</h3>
        <ul>
          {data.receipts.map((r) => (
            <li key={r.id}>
              <Link to={`/receipts/${r.id}`} className="flex min-h-14 items-center gap-3 border-b border-[#eeeeeb]">
                <span className="min-w-0 flex-1">
                  <span className="block truncate font-semibold">{r.storeName ?? '가게 이름 없음'}</span>
                  <span className="block text-xs text-[#8a8a85]">{r.purchasedOn}</span>
                </span>
                <span className="shrink-0 text-sm tabular-nums">{won(r.amount)}</span>
              </Link>
            </li>
          ))}
        </ul>
      </section>
    </div>
  )
}

/** 전월 대비 문장. 지난달 기록이 없으면 비교하지 않는다 */
function compareText(data: MonthlySpending): string {
  if (data.changePercent === null) return '지난달 기록이 없어 비교할 수 없어요'
  const diff = data.total - data.previousTotal
  if (diff === 0) return '지난달과 똑같이 썼어요'
  return `지난달보다 ${won(Math.abs(diff))}(${Math.abs(data.changePercent)}%) ${diff > 0 ? '더' : '덜'} 썼어요`
}
