import { http, HttpResponse } from 'msw'
import { setupServer } from 'msw/node'
import type { InventoryItem, Me } from '../api/types'

export const server = setupServer()

export const me = (household: Me['household'] = { id: 1, name: '우리 집', role: 'OWNER' }): Me => ({
  id: 1,
  nickname: '지민',
  email: null,
  provider: 'KAKAO',
  household,
})

export const item = (overrides: Partial<InventoryItem> = {}): InventoryItem => ({
  id: 10,
  name: '우유',
  category: 'DAIRY',
  quantity: 1,
  unit: 'PIECE',
  location: 'FRIDGE',
  purchasedOn: '2026-12-01',
  expiresOn: '2026-12-03',
  expiresOnEstimated: true,
  daysLeft: 2,
  status: 'ACTIVE',
  version: 0,
  ...overrides,
})

export const problem = (status: number, code: string, extra: object = {}) =>
  HttpResponse.json({ status, title: 'error', detail: code, code, ...extra }, {
    status,
    headers: { 'Content-Type': 'application/problem+json' },
  })

/** 로그인된 상태로 시작: 리프레시가 성공한다 */
export const signedIn = () =>
  http.post('/api/auth/refresh', () => HttpResponse.json({ accessToken: 'access-1', tokenType: 'Bearer', expiresIn: 1800 }))
