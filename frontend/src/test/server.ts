import { http, HttpResponse } from 'msw'
import { setupServer } from 'msw/node'
import type { InventoryItem, Me } from '../api/types'

/** 모든 테스트에 깔리는 기본 응답 (테스트에서 server.use로 덮어쓴다): 홈의 오늘의 추천은 기본으로 없음 */
export const server = setupServer(http.get('/api/recommendations/today', () => HttpResponse.json({ items: [] })))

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

/** 등록 화면의 유통기한 추정: 오늘(2026-12-02) + 5일. 양파만 30일 */
export const expiryEstimate = () =>
  http.get('/api/items/expiry-estimate', ({ request }) => {
    const days = new URL(request.url).searchParams.get('name') === '양파' ? 30 : 5
    return HttpResponse.json({ expiresOn: days === 30 ? '2027-01-01' : '2026-12-07', days })
  })

/** 로그인된 상태로 시작: 리프레시가 성공한다 */
export const signedIn = () =>
  http.post('/api/auth/refresh', () => HttpResponse.json({ accessToken: 'access-1', tokenType: 'Bearer', expiresIn: 1800 }))
