import { useState } from 'react'
import { Navigate, useSearchParams } from 'react-router'
import { getPendingInvite } from '../auth/pendingInvite'
import { useAuth } from '../auth/useAuth'
import Wordmark from '../components/Wordmark'
import Tofu from '../home/Tofu'

const LINES = ['쉿, 여기예요!', '유통기한 지나기 전에 제가 먼저 알려 드릴게요', '로그인하면 문 활짝 열어 드릴게요']
const INVITE_LINE = '가족이 냉장고에 초대했어요! 로그인하고 같이 써요'

export default function LoginPage() {
  const { status } = useAuth()
  const [params] = useSearchParams()
  const [lineIndex, setLineIndex] = useState(0)
  const invited = getPendingInvite() !== null
  if (status === 'signedIn') return <Navigate to="/" replace />

  // 초대 링크로 왔으면 처음엔 초대 문구, 두부를 누르면 다른 말
  const line = invited && lineIndex === 0 ? INVITE_LINE : LINES[lineIndex % LINES.length]

  return (
    <div className="mx-auto flex h-dvh max-w-lg flex-col overflow-hidden bg-[#f3f3f1]">
      <header className="px-6 pt-[max(40px,env(safe-area-inset-top))] text-center">
        <h1>
          <Wordmark size={36} />
        </h1>
        <p className="mt-2 text-sm text-[#6b6b66]">유통기한 지나기 전에, 냉큼</p>
      </header>

      <div className="relative min-h-0 flex-1">
        <PeekingFridge line={line} onTalk={() => setLineIndex((i) => i + 1)} />
      </div>

      <div className="space-y-2.5 bg-[#e9e9e6] px-6 pb-[max(28px,env(safe-area-inset-bottom))] pt-6 shadow-[0_-1px_0_#dcdcd8]">
        {params.get('error') && (
          <p role="alert" className="rounded-xl bg-[#fdecec] px-3 py-2 text-center text-sm text-[#b42318]">
            로그인하지 못했어요. 다시 시도해 주세요.
          </p>
        )}
        {invited && (
          <p className="rounded-xl bg-white px-3 py-2 text-center text-sm text-[#4a4a46]">
            초대받은 냉장고에 들어가려면 먼저 로그인해 주세요.
          </p>
        )}
        {/* 서버의 OAuth2 로그인으로 화면 전체를 이동한다 (fetch가 아님) */}
        <a
          href="/oauth2/authorization/kakao"
          className="flex min-h-13 items-center justify-center gap-2 rounded-2xl bg-[#FEE500] text-[15px] font-bold text-black/85"
        >
          <KakaoIcon />
          카카오로 시작하기
        </a>
        <a
          href="/oauth2/authorization/google"
          className="flex min-h-13 items-center justify-center gap-2 rounded-2xl bg-white text-[15px] font-bold text-[#111111] ring-1 ring-[#dcdcd8]"
        >
          <GoogleIcon />
          구글로 시작하기
        </a>
      </div>
    </div>
  )
}

/** 살짝 열린 냉장고 문틈에서 두부가 내다본다. 문은 아주 조금씩 움직인다 (index.css의 door-peek) */
function PeekingFridge({ line, onTalk }: { line: string; onTalk: () => void }) {
  return (
    <div
      className="absolute bottom-0 left-1/2 aspect-[196/452] -translate-x-1/2 [perspective:1200px]"
      style={{ height: 'min(440px, calc(100% - 32px))' }}
    >
      <div aria-hidden="true">
        <div className="absolute -bottom-2.5 left-1.5 -right-8 h-[22px] rounded-[50%] bg-black/15 blur-md" />
        <div className="absolute -right-3 top-1.5 bottom-1.5 w-3.5 rounded-r-[10px] bg-gradient-to-b from-[#d9d9d5] to-[#bfbfba]" />
        <div className="fridge-panel absolute inset-0 rounded-[18px] shadow-[inset_0_0_0_1px_rgba(0,0,0,0.05)]" />
        <div className="fridge-grille absolute inset-x-2.5 bottom-0 h-4 rounded-b-xl" />
        <div className="fridge-panel absolute inset-x-0 top-0 h-[27%] rounded-t-[18px] rounded-b-[4px] shadow-[inset_0_-1px_0_#d6d6d2,0_2px_0_#e2e2df]">
          <span className="fridge-handle absolute left-3.5 top-[25%] h-1/2 w-[5px] rounded" />
          <span className="fridge-gloss absolute left-10 right-5 top-3.5 h-[25%] rounded-[10px]" />
        </div>
        <div
          className="absolute inset-x-0 top-[28.3%] bottom-4 rounded-b-xl rounded-t bg-gradient-to-b from-[#fffbea] to-[#fff6dc]"
          style={{ boxShadow: 'inset 0 0 0 6px #ececea, inset 0 40px 60px rgba(255,236,170,0.7)' }}
        />
        {/* 문 뒤에 반쯤 숨어 냉장고 옆으로 조금 삐져나온 두부 */}
        <div className="tofu-peek absolute aspect-[140/180] w-[71.4%]" style={{ left: '-19.4%', top: '49.6%' }}>
          <Tofu className="h-full w-full" />
        </div>
        <div className="fridge-panel door-peek absolute inset-x-0 top-[28.3%] bottom-4 rounded-b-xl rounded-t shadow-[inset_0_1px_0_#ffffff,inset_0_0_0_1px_rgba(0,0,0,0.05),-5px_0_0_-2px_#dcdcd8]">
          <span className="fridge-handle absolute left-3.5 top-6 h-[45%] w-[5px] rounded" />
          <span className="fridge-gloss absolute left-10 right-5 top-4 h-[20%] rounded-xl" />
        </div>
      </div>

      <button
        type="button"
        onClick={onTalk}
        aria-live="polite"
        className="fade-up absolute z-10 w-max max-w-[220px] rounded-[14px] bg-[#111111] px-3.5 py-2.5 text-left text-[13px] font-semibold leading-normal text-white"
        style={{ left: '-26%', bottom: '41%' }}
        key={line}
      >
        {line}
        <span className="absolute bottom-[-5px] left-8 size-2.5 rotate-45 bg-[#111111]" aria-hidden="true" />
      </button>
    </div>
  )
}

function KakaoIcon() {
  return (
    <svg width="20" height="20" viewBox="0 0 24 24" aria-hidden="true">
      <path
        d="M12 4C7 4 3 7.1 3 11c0 2.5 1.7 4.7 4.2 6l-1 3.6c-.1.3.3.6.6.4l4.2-2.8c.3 0 .7.1 1 .1 5 0 9-3.1 9-7S17 4 12 4z"
        fill="#191600"
      />
    </svg>
  )
}

function GoogleIcon() {
  return (
    <svg width="18" height="18" viewBox="0 0 48 48" aria-hidden="true">
      <path fill="#EA4335" d="M24 9.5c3.5 0 6.6 1.2 9.1 3.6l6.8-6.8C35.8 2.4 30.3 0 24 0 14.6 0 6.6 5.4 2.7 13.3l7.9 6.1C12.5 13.6 17.8 9.5 24 9.5z" />
      <path fill="#4285F4" d="M46.5 24.5c0-1.6-.1-3.1-.4-4.5H24v9h12.7c-.6 3-2.3 5.5-4.8 7.2l7.7 6c4.5-4.2 6.9-10.3 6.9-17.7z" />
      <path fill="#FBBC05" d="M10.6 28.6c-.5-1.4-.8-3-.8-4.6s.3-3.2.8-4.6l-7.9-6.1C1 16.6 0 20.2 0 24s1 7.4 2.7 10.7l7.9-6.1z" />
      <path fill="#34A853" d="M24 48c6.5 0 11.9-2.1 15.9-5.8l-7.7-6c-2.2 1.5-5 2.3-8.2 2.3-6.2 0-11.5-4.1-13.4-9.9l-7.9 6.1C6.6 42.6 14.6 48 24 48z" />
    </svg>
  )
}
