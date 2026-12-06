import { useEffect, useState } from 'react'
import { ErrorText } from '../components/ui'
import { currentSubscription, disablePush, enablePush, pushSupport, sendTestPush, syncSubscription } from '../push/push'

type State = 'loading' | 'on' | 'off'

/** 설정 시트의 유통기한 알림 켜기·끄기와 시험 알림 */
export default function PushSetting() {
  const support = pushSupport()
  const [state, setState] = useState<State>('loading')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<unknown>(null)
  const [testResult, setTestResult] = useState<string | null>(null)

  useEffect(() => {
    if (support !== 'supported') return
    let cancelled = false
    currentSubscription()
      .then(async (subscription) => {
        // 이 브라우저가 구독 중이면 서버에도 알린다 (같은 기기에서 다른 계정으로 로그인했으면 이 계정으로 옮김)
        if (subscription) await syncSubscription(subscription)
        if (!cancelled) setState(subscription ? 'on' : 'off')
      })
      .catch(() => !cancelled && setState('off'))
    return () => {
      cancelled = true
    }
  }, [support])

  async function toggle() {
    setBusy(true)
    setError(null)
    setTestResult(null)
    try {
      if (state === 'on') {
        await disablePush()
        setState('off')
      } else {
        await enablePush()
        setState('on')
      }
    } catch (e) {
      setError(e)
    } finally {
      setBusy(false)
    }
  }

  async function test() {
    setError(null)
    setTestResult(null)
    try {
      const sent = await sendTestPush()
      setTestResult(sent > 0 ? '시험 알림을 보냈어요' : '알림을 보내지 못했어요. 끄고 다시 켜 주세요')
    } catch (e) {
      setError(e)
    }
  }

  return (
    <section className="rounded-2xl bg-white p-4">
      <div className="flex items-center gap-3">
        <span className="flex-1">
          <span id="push-label" className="block font-semibold">
            유통기한 알림
          </span>
          <span className="block text-xs text-[#8a8a85]">3일 전·하루 전·당일 아침 9시에 알려 드려요</span>
        </span>
        {support === 'supported' && (
          <button
            type="button"
            role="switch"
            aria-checked={state === 'on'}
            aria-labelledby="push-label"
            disabled={state === 'loading' || busy}
            onClick={toggle}
            className={`relative h-7 w-12 shrink-0 rounded-full transition-colors disabled:opacity-50 ${state === 'on' ? 'bg-[#111111]' : 'bg-[#dcdcd8]'}`}
          >
            <span className={`absolute top-1 size-5 rounded-full bg-white transition-all ${state === 'on' ? 'left-6' : 'left-1'}`} />
          </button>
        )}
      </div>
      {support === 'needs-install' && (
        <p className="mt-2 text-[13px] text-[#6b6b66]">공유 버튼 → 홈 화면에 추가로 설치한 앱에서 켤 수 있어요.</p>
      )}
      {support === 'unsupported' && <p className="mt-2 text-[13px] text-[#6b6b66]">이 브라우저는 알림을 지원하지 않아요.</p>}
      {state === 'on' && (
        <button type="button" onClick={test} className="mt-2.5 text-[13px] font-semibold text-[#4a4a46] underline underline-offset-2">
          시험 알림 보내기
        </button>
      )}
      {testResult && (
        <p className="mt-1.5 text-[13px] text-[#6b6b66]" role="status">
          {testResult}
        </p>
      )}
      <ErrorText error={error} />
    </section>
  )
}
