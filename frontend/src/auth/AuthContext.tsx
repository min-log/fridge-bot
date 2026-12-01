import { useQueryClient } from '@tanstack/react-query'
import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { AuthContext, type AuthState, type Status } from './context'
import { logout as apiLogout, refreshAccessToken, setSessionExpiredHandler } from '../api/client'

export function AuthProvider({ children }: { children: ReactNode }) {
  const [status, setStatus] = useState<Status>('loading')
  const queryClient = useQueryClient()

  const signOutLocally = useCallback(() => {
    queryClient.clear()
    setStatus('signedOut')
  }, [queryClient])

  useEffect(() => {
    setSessionExpiredHandler(signOutLocally)
    // 새로고침 후 메모리의 액세스 토큰이 없으므로 리프레시 쿠키로 다시 받는다
    let cancelled = false
    refreshAccessToken().then((ok) => {
      if (!cancelled) setStatus((s) => (s === 'loading' ? (ok ? 'signedIn' : 'signedOut') : s))
    })
    return () => {
      cancelled = true
    }
  }, [signOutLocally])

  const value = useMemo<AuthState>(
    () => ({
      status,
      markSignedIn: () => setStatus('signedIn'),
      logout: async () => {
        await apiLogout()
        signOutLocally()
      },
    }),
    [status, signOutLocally],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}
