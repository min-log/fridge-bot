import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import type { Me } from './api/types'
import { EMPTY_LINE } from './home/tofuLines'
import { renderApp } from './test/render'

type User = ReturnType<typeof userEvent.setup>

/** 냉장고를 열고 재료 줄을 펼친다 */
async function openRow(user: User, name: string) {
  await user.click(await screen.findByRole('button', { name: '냉장고 열기' }))
  await user.click(await screen.findByRole('button', { name: new RegExp(name) }))
}
import { item, me, problem, server, signedIn } from './test/server'

describe('로그인', () => {
  it('리프레시 쿠키가 없으면 로그인 화면으로 보낸다', async () => {
    server.use(http.post('/api/auth/refresh', () => problem(401, 'INVALID_REFRESH_TOKEN')))

    renderApp('/')

    expect(await screen.findByRole('heading', { name: '냉큼 먹자' })).toBeInTheDocument()
    expect(await screen.findByRole('link', { name: '카카오로 시작하기' })).toHaveAttribute('href', '/oauth2/authorization/kakao')
  })

  it('로그인 화면의 두부를 누르면 다른 말을 한다', async () => {
    server.use(http.post('/api/auth/refresh', () => problem(401, 'INVALID_REFRESH_TOKEN')))
    const user = userEvent.setup()
    renderApp('/login')

    await user.click(await screen.findByRole('button', { name: '쉿, 여기예요!' }))

    expect(await screen.findByRole('button', { name: /제가 먼저 알려 드릴게요/ })).toBeInTheDocument()
  })

  it('초대 링크로 들어오면 로그인 화면에서 초대받았다고 알려 준다', async () => {
    server.use(http.post('/api/auth/refresh', () => problem(401, 'INVALID_REFRESH_TOKEN')))
    renderApp('/join?code=abcd2345')

    expect(await screen.findByRole('button', { name: /가족이 냉장고에 초대했어요/ })).toBeInTheDocument()
    expect(screen.getByText('초대받은 냉장고에 들어가려면 먼저 로그인해 주세요.')).toBeInTheDocument()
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
  it('가구가 없으면 먼저 가구를 만들고, 만들면 냉장고 화면으로 바뀐다', async () => {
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

    expect(await screen.findByText(/자취방 · 재료 0개/)).toBeInTheDocument()
    expect(screen.getByText(EMPTY_LINE)).toBeInTheDocument()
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

    await openRow(user, '우유')
    await user.click(screen.getByRole('button', { name: '먹었어요' }))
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

    await openRow(user, '우유')
    await user.click(screen.getByRole('button', { name: '버렸어요' }))
    await user.click(screen.getByRole('button', { name: '확인' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('다른 기기에서 먼저 바뀌었어요')
    const rows = screen.getByRole('region', { name: '냉장고 목록' })
    await waitFor(() => expect(within(rows).getByText('1개')).toBeInTheDocument())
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

    await openRow(user, '우유')
    await user.click(screen.getByRole('button', { name: '먹었어요' }))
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

    await screen.findByText(EMPTY_LINE)
    expect(body).toEqual({ name: '두부', category: 'TOFU_BEAN', quantity: 1, unit: 'PIECE', location: 'FRIDGE' })
  })
})

describe('냉장고 화면', () => {
  it('곧 먹어야 할 재료를 두부가 알려 주고, 열면 보관 위치별 목록을 보여준다', async () => {
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/items', () =>
        HttpResponse.json([
          item({ id: 1, name: '두부', category: 'TOFU_BEAN', daysLeft: 1 }),
          item({ id: 2, name: '만두', category: 'FROZEN_FOOD', location: 'FREEZER', daysLeft: 60 }),
        ]),
      ),
    )
    const user = userEvent.setup()
    renderApp('/')

    expect(await screen.findByText('곧 먹어야 해요')).toBeInTheDocument()
    expect(screen.getByText('두부')).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: '냉장고 열기' }))
    const list = screen.getByRole('region', { name: '냉장고 목록' })
    expect(within(list).getByRole('button', { name: /두부/ })).toBeInTheDocument()
    expect(within(list).queryByText('만두')).not.toBeInTheDocument()

    await user.click(within(list).getByRole('tab', { name: '냉동 1' }))
    expect(within(list).getByText('만두')).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: '냉장고 닫기' }))
    expect(screen.queryByRole('region', { name: '냉장고 목록' })).not.toBeInTheDocument()
  })
})

describe('가족 초대 링크', () => {
  it('설정에서 공유하면 초대 링크를 복사한다 (공유 창이 없는 기기)', async () => {
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/items', () => HttpResponse.json([])),
      http.get('/api/households/me', () =>
        HttpResponse.json({
          id: 1,
          name: '우리 집',
          inviteCode: 'ABCD2345',
          inviteCodeExpiresAt: '2026-12-08T00:00:00Z',
          members: [{ userId: 1, nickname: '지민', role: 'OWNER', joinedAt: '2026-12-01T00:00:00Z' }],
        }),
      ),
    )
    const user = userEvent.setup()
    renderApp('/')

    await user.click(await screen.findByRole('button', { name: '설정' }))
    await user.click(await screen.findByRole('button', { name: '가족 초대 링크 공유' }))

    expect(await screen.findByText('링크를 복사했어요')).toBeInTheDocument()
    expect(await navigator.clipboard.readText()).toBe(`${location.origin}/join?code=ABCD2345`)
  })

  it('링크로 들어오면 로그인 뒤 가구 참여 칸에 코드를 넣어 둔다', async () => {
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me(null))),
    )
    renderApp('/join?code=abcd2345')

    expect(await screen.findByLabelText('초대 코드')).toHaveValue('ABCD2345')
    expect(screen.getByText(/초대 링크의 코드를 넣어 두었어요/)).toBeInTheDocument()
  })
})
