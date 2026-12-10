import { useState } from 'react'
import { aiFeatureLabels } from '../api/labels'
import { useAiUsage } from '../api/queries'
import type { AiUsage } from '../api/types'
import { SubPage } from '../components/Layout'
import { MonthNav } from '../components/MonthNav'
import { thisMonth } from '../components/months'
import { ErrorText } from '../components/ui'

/** 달러. AI 비용은 작아서 1달러 아래는 소수 넷째 자리까지 */
const usd = (value: number) => (value === 0 ? '$0' : `$${value < 1 ? value.toFixed(4) : value.toFixed(2)}`)

const seconds = (ms: number | null) => (ms === null ? '-' : `${(ms / 1000).toFixed(1)}초`)

/** AI 사용량 (설계 6): 우리 가구가 그달 AI를 몇 번 불렀는지, 실패·비용·응답 시간, 내가 오늘 남은 횟수 */
export default function AiUsagePage() {
  const [month, setMonth] = useState(thisMonth)
  const usage = useAiUsage(month)

  return (
    <SubPage title="AI 사용량">
      <MonthNav month={month} onChange={setMonth} />
      {usage.isPending && <p className="py-6 text-sm text-[#8a8a85]">불러오는 중…</p>}
      <ErrorText error={usage.error} />
      {usage.data && <UsageBody data={usage.data} current={month === thisMonth()} />}
    </SubPage>
  )
}

function UsageBody({ data, current }: { data: AiUsage; current: boolean }) {
  const used = data.features.filter((f) => f.calls > 0)
  return (
    <div>
      {current && data.budgetReached && (
        <p role="status" className="mt-2 rounded-xl bg-[#fff4e5] px-4 py-3 text-sm leading-relaxed text-[#7a4a00]">
          이번 달 AI 사용 한도에 닿았어요. 다음 달까지는 AI 없이 동작해요. 영수증은 직접 입력하고, 추천은 재료 이름으로 찾아요.
        </p>
      )}

      <section aria-label="합계" className="mt-2 rounded-2xl bg-[#f4f4f2] p-5">
        <p className="text-sm text-[#6b6b66]">우리 집 AI 호출</p>
        <p className="mt-1 text-[32px] font-extrabold leading-tight tabular-nums">{data.calls.toLocaleString('ko-KR')}번</p>
        <p className="mt-1 text-sm text-[#4a4a46]">
          실패 {data.failures}번 · 비용 {usd(data.costUsd)}
        </p>
      </section>

      {current && (
        <section aria-label="오늘 남은 횟수" className="mt-6">
          <h3 className="mb-2 text-[15px] font-bold text-[#6b6b66]">오늘 남은 횟수 (나)</h3>
          <ul>
            {data.features
              .filter((f) => f.feature !== 'EMBED')
              .map((f) => (
                <li key={f.feature} className="py-2">
                  <div className="flex items-baseline justify-between text-sm">
                    <span className="font-semibold">{aiFeatureLabels[f.feature]}</span>
                    <span className="tabular-nums">
                      {Math.max(f.dailyLimit - f.usedToday, 0)}번 남음
                      <span className="ml-1.5 text-xs text-[#8a8a85]">
                        {f.usedToday}/{f.dailyLimit}
                      </span>
                    </span>
                  </div>
                  <div className="mt-1.5 h-2 rounded-full bg-[#eeeeeb]" aria-hidden="true">
                    <div className="h-2 rounded-full bg-[#111111]" style={{ width: `${Math.min(f.usedToday / f.dailyLimit, 1) * 100}%` }} />
                  </div>
                </li>
              ))}
          </ul>
        </section>
      )}

      <section aria-label="기능별" className="mt-6">
        <h3 className="mb-1 text-[15px] font-bold text-[#6b6b66]">기능별</h3>
        {used.length === 0 ? (
          <p className="py-4 text-sm text-[#6b6b66]">이 달에는 AI를 쓰지 않았어요.</p>
        ) : (
          <ul>
            {used.map((f) => (
              <li key={f.feature} className="flex min-h-14 items-center gap-3 border-b border-[#eeeeeb] py-2">
                <span className="min-w-0 flex-1">
                  <span className="block font-semibold">{aiFeatureLabels[f.feature]}</span>
                  <span className="block text-xs text-[#8a8a85]">
                    평균 {seconds(f.avgLatencyMs)}
                    {f.failures > 0 && ` · 실패 ${f.failures}번`}
                  </span>
                </span>
                <span className="shrink-0 text-right text-sm tabular-nums">
                  <span className="block">{f.calls}번</span>
                  <span className="block text-xs text-[#8a8a85]">{usd(f.costUsd)}</span>
                </span>
              </li>
            ))}
          </ul>
        )}
      </section>

      {data.models.length > 0 && (
        <section aria-label="모델별" className="mt-6">
          <h3 className="mb-1 text-[15px] font-bold text-[#6b6b66]">모델별</h3>
          <ul>
            {data.models.map((m) => (
              <li key={m.model} className="flex min-h-12 items-center gap-3 border-b border-[#eeeeeb] py-2 text-sm">
                <span className="min-w-0 flex-1 truncate font-mono text-[13px]">{m.model}</span>
                <span className="shrink-0 text-right tabular-nums">
                  {m.calls}번 · {usd(m.costUsd)}
                  <span className="block text-xs text-[#8a8a85]">
                    평균 {seconds(m.avgLatencyMs)}
                    {m.failures > 0 && ` · 실패 ${m.failures}번`}
                  </span>
                </span>
              </li>
            ))}
          </ul>
        </section>
      )}
    </div>
  )
}
