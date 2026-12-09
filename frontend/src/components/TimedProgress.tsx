import { useEffect, useState } from 'react'

/**
 * AI처럼 진행률을 알려 주지 않는 작업의 진행 막대. 시작한 뒤 지난 시간으로 어림한다.
 * 보통 시간(typicalSeconds)에 약 80%가 되고, 결과가 오기 전에는 95%를 넘지 않는다 (다 찼는데 안 끝나 보이지 않게)
 */
export function TimedProgress({
  startedAt,
  typicalSeconds,
  label,
  doing,
  typicalHint,
}: {
  /** 시작한 때 (ms) */
  startedAt: number
  typicalSeconds: number
  /** 진행 막대의 접근성 이름 (예: 영수증 읽는 중) */
  label: string
  /** 초 뒤에 붙는 말 (예: 읽는 중) */
  doing: string
  /** 보통 시간 안일 때의 안내 (예: 보통 1분 안에 끝나요) */
  typicalHint: string
}) {
  const [now, setNow] = useState(() => Date.now())
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(timer)
  }, [])
  // 서버와 기기 시계가 어긋나 음수가 되면 0초로 본다
  const seconds = Math.max(0, Math.floor((now - startedAt) / 1000)) || 0
  const percent = Math.min(95, Math.round(100 * (1 - Math.exp((-1.6 * seconds) / typicalSeconds))))
  const hint = seconds < typicalSeconds ? typicalHint : '조금 더 걸리고 있어요'
  return (
    <div className="mt-5 w-full max-w-xs">
      <div
        className="h-2 overflow-hidden rounded-full bg-[#e6e6e1]"
        role="progressbar"
        aria-label={label}
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={percent}
      >
        <div className="h-full rounded-full bg-[#1a1a18] transition-[width] duration-1000 ease-linear" style={{ width: `${Math.max(percent, 3)}%` }} />
      </div>
      <p className="mt-2 text-xs text-[#8a8a85]">
        {seconds}초째 {doing} · {hint}
      </p>
    </div>
  )
}
