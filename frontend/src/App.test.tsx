import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import type { Me } from './api/types'
import { renderApp } from './test/render'
import { item, me, problem, server, signedIn } from './test/server'

describe('로그인', () => {
  it('리프레시 쿠키가 없으면 로그인 화면으로 보낸다', async () => {
    server.use(http.post('/api/auth/refresh', () => problem(401, 'INVALID_REFRESH_TOKEN')))

    renderApp('/')

    expect(await screen.findByRole('heading', { name: '냉큼 먹자' })).toBeInTheDocument()
    expect(await screen.findByRole('link', { name: '카카오로 시작하기' })).toHaveAttribute('href', '/oauth2/authorization/kakao')
  })

  it('1회용 로그인 코드는 StrictMode에서도 한 번만 교환하고 재고 화면으로 간다', async () => {
    const exchanged: string[] = []
    server.use(
      http.post('/api/auth/refresh', () => problem(401, 'INVALID_REFRESH_TOKEN')),
      http.post('/api/auth/token', async ({ request }) => {
        exchanged.push(((await request.json()) as { code: string }).code)
        return HttpResponse.json({ accessToken: 'a', tokenType: 'Bearer', expiresIn: 1800 })
      }),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/items', () => HttpResponse.json([item()])),
    )

    renderApp('/oauth/callback?code=one-time')

    expect(await screen.findByText('우유')).toBeInTheDocument()
    expect(exchanged).toEqual(['one-time'])
  })

  it('만료된 로그인 코드면 안내하고 로그인 화면 링크를 보여준다', async () => {
    server.use(
      http.post('/api/auth/refresh', () => problem(401, 'INVALID_REFRESH_TOKEN')),
      http.post('/api/auth/token', () => problem(400, 'INVALID_LOGIN_CODE')),
    )

    renderApp('/oauth/callback?code=old')

    expect(await screen.findByRole('alert')).toHaveTextContent('다시 로그인해 주세요')
    expect(screen.getByRole('link', { name: '로그인 화면으로' })).toBeInTheDocument()
  })
})

describe('가구', () => {
  it('가구가 없으면 먼저 가구를 만들고, 만들면 재고 화면으로 바뀐다', async () => {
    let household: Me['household'] = null
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me(household))),
      http.post('/api/households', async ({ request }) => {
        const { name } = (await request.json()) as { name: string }
        household = { id: 1, name, role: 'OWNER' }
        return HttpResponse.json({ id: 1, name, inviteCode: 'ABCD2345', inviteCodeExpiresAt: '2026-12-08T00:00:00Z', members: [] }, { status: 201 })
      }),
      http.get('/api/items', () => HttpResponse.json([])),
    )
    const user = userEvent.setup()
    renderApp('/')

    const nameInput = await screen.findByLabelText('이름')
    await user.clear(nameInput)
    await user.type(nameInput, '자취방')
    await user.click(screen.getByRole('button', { name: '만들기' }))

    expect(await screen.findByRole('heading', { name: '자취방' })).toBeInTheDocument()
    expect(screen.getByText('보관 중인 재료가 없어요.')).toBeInTheDocument()
  })
})

describe('재고', () => {
  it('먹은 양과 현재 version을 보내고, 목록을 다시 읽는다', async () => {
    let body: unknown
    let list = [item({ quantity: 2 })]
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/items', () => HttpResponse.json(list)),
      http.post('/api/items/10/consume', async ({ request }) => {
        body = await request.json()
        list = [item({ quantity: 1.5, version: 1 })]
        return HttpResponse.json(list[0])
      }),
    )
    const user = userEvent.setup()
    renderApp('/')

    await user.click(await screen.findByRole('button', { name: '먹었어요' }))
    const amount = screen.getByLabelText('먹은 양')
    await user.clear(amount)
    await user.type(amount, '0.5')
    await user.click(screen.getByRole('button', { name: '확인' }))

    await waitFor(() => expect(screen.getByText(/1\.5개/)).toBeInTheDocument())
    expect(body).toEqual({ quantity: 0.5, version: 0 })
  })

  it('다른 기기가 먼저 바꿔 409가 나면 안내하고 최신 목록을 다시 읽는다', async () => {
    let list = [item({ quantity: 2, version: 0 })]
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/items', () => HttpResponse.json(list)),
      http.post('/api/items/10/discard', () => {
        list = [item({ quantity: 1, version: 1 })]
        return problem(409, 'VERSION_CONFLICT', { current: list[0] })
      }),
    )
    const user = userEvent.setup()
    renderApp('/')

    await user.click(await screen.findByRole('button', { name: '버렸어요' }))
    await user.click(screen.getByRole('button', { name: '확인' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('다른 기기에서 먼저 바뀌었어요')
    await waitFor(() => expect(screen.getByText(/1개/)).toBeInTheDocument())
  })

  it('먹은 양을 보내다 409가 나면 입력값을 최신 수량으로 맞춘다', async () => {
    let list = [item({ quantity: 2, version: 0 })]
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/items', () => HttpResponse.json(list)),
      http.post('/api/items/10/consume', () => {
        list = [item({ quantity: 0.5, version: 1 })]
        return problem(409, 'VERSION_CONFLICT', { current: list[0] })
      }),
    )
    const user = userEvent.setup()
    renderApp('/')

    await user.click(await screen.findByRole('button', { name: '먹었어요' }))
    await user.click(screen.getByRole('button', { name: '확인' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('다른 기기에서 먼저 바뀌었어요')
    expect(screen.getByLabelText('먹은 양')).toHaveValue(0.5)
  })

  it('유통기한을 비우면 보내지 않아 서버가 추정하게 한다', async () => {
    let body: Record<string, unknown> = {}
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/items', () => HttpResponse.json([])),
      http.post('/api/items', async ({ request }) => {
        body = (await request.json()) as Record<string, unknown>
        return HttpResponse.json(item(), { status: 201 })
      }),
    )
    const user = userEvent.setup()
    renderApp('/items/new')

    await user.type(await screen.findByLabelText('이름'), '두부')
    await user.selectOptions(screen.getByLabelText('카테고리'), 'TOFU_BEAN')
    await user.click(screen.getByRole('button', { name: '등록' }))

    await screen.findByText('보관 중인 재료가 없어요.')
    expect(body).toEqual({ name: '두부', category: 'TOFU_BEAN', quantity: 1, unit: 'PIECE', location: 'FRIDGE' })
  })
})
