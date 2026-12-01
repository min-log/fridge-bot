import { Navigate, useSearchParams } from 'react-router'
import { useAuth } from '../auth/useAuth'

export default function LoginPage() {
  const { status } = useAuth()
  const [params] = useSearchParams()
  if (status === 'signedIn') return <Navigate to="/" replace />

  return (
    <div className="mx-auto flex min-h-dvh max-w-sm flex-col justify-center gap-6 px-6">
      <div className="text-center">
        <h1 className="text-2xl font-bold">냉장고 관리</h1>
        <p className="mt-2 text-sm text-slate-600">유통기한 지나기 전에 먹자</p>
      </div>
      {params.get('error') && (
        <p role="alert" className="rounded-lg bg-red-50 px-3 py-2 text-center text-sm text-red-700">
          로그인하지 못했어요. 다시 시도해 주세요.
        </p>
      )}
      {/* 서버의 OAuth2 로그인으로 화면 전체를 이동한다 (fetch가 아님) */}
      <a
        href="/oauth2/authorization/google"
        className="flex min-h-12 items-center justify-center rounded-lg bg-white font-medium text-slate-800 ring-1 ring-slate-300"
      >
        구글로 시작하기
      </a>
      <a
        href="/oauth2/authorization/kakao"
        className="flex min-h-12 items-center justify-center rounded-lg bg-[#FEE500] font-medium text-black/85"
      >
        카카오로 시작하기
      </a>
    </div>
  )
}
