import { useState } from 'react'
import { Navigate, useSearchParams } from 'react-router'
import { savePendingInvite } from '../auth/pendingInvite'
import { useAuth } from '../auth/useAuth'
import { FullScreenMessage } from '../components/ui'

/** 가족 초대 링크(/join?code=...). 코드를 기억해 두고 로그인 → 가구 참여 화면으로 보낸다 */
export default function JoinPage() {
  const [params] = useSearchParams()
  const { status } = useAuth()
  // 바로 다른 화면으로 넘어가므로 effect가 아니라 첫 렌더에서 한 번 저장한다 (같은 값을 다시 써도 결과가 같다)
  useState(() => {
    const code = params.get('code')?.trim().toUpperCase()
    if (code) savePendingInvite(code)
  })

  if (status === 'loading') return <FullScreenMessage text="불러오는 중…" />
  return <Navigate to={status === 'signedIn' ? '/' : '/login'} replace />
}
