import { useEffect, useRef, useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router'
import { exchangeLoginCode } from '../api/client'
import { useAuth } from '../auth/useAuth'
import { errorMessage } from '../components/errors'
import { FullScreenMessage } from '../components/ui'

/** 소셜 로그인 후 서버가 붙여 준 1회용 코드를 토큰으로 바꾼다 (ADR 0003) */
export default function OAuthCallbackPage() {
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const { markSignedIn } = useAuth()
  const [error, setError] = useState<unknown>(null)
  // 코드는 한 번만 쓸 수 있다. 개발 모드(StrictMode)에서 effect가 두 번 돌아도 한 번만 보낸다
  const started = useRef(false)

  useEffect(() => {
    if (started.current) return
    started.current = true
    const code = params.get('code')
    if (!code) {
      navigate('/login?error=oauth', { replace: true })
      return
    }
    exchangeLoginCode(code)
      .then(() => {
        markSignedIn()
        navigate('/', { replace: true })
      })
      .catch(setError)
  }, [params, navigate, markSignedIn])

  if (error)
    return (
      <div className="mx-auto flex min-h-dvh max-w-sm flex-col justify-center gap-4 px-6 text-center">
        <p role="alert" className="text-red-700">
          {errorMessage(error)}
        </p>
        <Link to="/login" replace className="text-teal-700 underline">
          로그인 화면으로
        </Link>
      </div>
    )
  return <FullScreenMessage text="로그인하는 중…" />
}
