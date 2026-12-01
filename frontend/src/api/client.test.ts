import { http, HttpResponse } from 'msw'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { server } from '../test/server'
import { api, ApiError, setAccessToken, setSessionExpiredHandler } from './client'

describe('api client', () => {
  beforeEach(() => setAccessToken('expired'))

  it('동시에 여러 요청이 401을 받아도 리프레시는 한 번만 보내고 모두 다시 시도한다', async () => {
    let refreshCalls = 0
    server.use(
      http.post('/api/auth/refresh', async () => {
        refreshCalls++
        return HttpResponse.json({ accessToken: 'fresh', tokenType: 'Bearer', expiresIn: 1800 })
      }),
      http.get('/api/items', ({ request }) =>
        request.headers.get('Authorization') === 'Bearer fresh'
          ? HttpResponse.json([])
          : HttpResponse.json({ status: 401, code: 'UNAUTHORIZED' }, { status: 401 }),
      ),
    )

    const results = await Promise.all([api('GET', '/api/items'), api('GET', '/api/items'), api('GET', '/api/items')])

    expect(results).toEqual([[], [], []])
    // 리프레시 토큰은 회전되므로 두 번 보내면 한쪽이 실패한다
    expect(refreshCalls).toBe(1)
  })

  it('리프레시도 실패하면 로그아웃 상태로 알리고 401 오류를 던진다', async () => {
    const expired = vi.fn()
    setSessionExpiredHandler(expired)
    server.use(
      http.post('/api/auth/refresh', () => HttpResponse.json({ status: 401 }, { status: 401 })),
      http.get('/api/me', () => HttpResponse.json({ status: 401, code: 'UNAUTHORIZED' }, { status: 401 })),
    )

    const error = await api('GET', '/api/me').catch((e: unknown) => e)

    expect(error).toBeInstanceOf(ApiError)
    expect((error as ApiError).status).toBe(401)
    expect(expired).toHaveBeenCalledOnce()
  })

  it('ProblemDetail의 code와 추가 속성을 그대로 담는다', async () => {
    setAccessToken('ok')
    server.use(
      http.post('/api/items/1/consume', () =>
        HttpResponse.json({ status: 409, detail: '충돌', code: 'VERSION_CONFLICT', current: { id: 1, version: 3 } }, { status: 409 }),
      ),
    )

    const error = (await api('POST', '/api/items/1/consume', { quantity: 1, version: 0 }).catch((e) => e)) as ApiError

    expect(error.code).toBe('VERSION_CONFLICT')
    expect(error.problem.current).toMatchObject({ version: 3 })
  })
})
