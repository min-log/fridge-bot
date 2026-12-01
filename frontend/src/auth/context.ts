import { createContext } from 'react'

export type Status = 'loading' | 'signedIn' | 'signedOut'

export interface AuthState {
  status: Status
  markSignedIn: () => void
  logout: () => Promise<void>
}

export const AuthContext = createContext<AuthState | null>(null)
