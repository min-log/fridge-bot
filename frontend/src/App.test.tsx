import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Me, Receipt } from './api/types'
import { EMPTY_LINE } from './home/tofuLines'
import { renderApp } from './test/render'

type User = ReturnType<typeof userEvent.setup>

/** 냉장고를 열고 재료 줄을 펼친다 */
async function openRow(user: User, name: string) {
  await user.click(await screen.findByRole('button', { name: '냉장고 열기' }))
  await user.click(await screen.findByRole('button', { name: new RegExp(name) }))
}
import { expiryEstimate, item, me, problem, server, signedIn } from './test/server'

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
    // 하나만 먹는 일이 많아 1개부터 시작한다. 직접 적을 수도 있다
    const amount = screen.getByLabelText('먹은 양')
    expect(amount).toHaveValue(1)
    await user.clear(amount)
    await user.type(amount, '0.5')
    await user.click(screen.getByRole('button', { name: '0.5개 먹었어요' }))

    await waitFor(() => expect(screen.getByText(/1\.5개/)).toBeInTheDocument())
    expect(body).toEqual({ quantity: 0.5, version: 0 })
  })

  it('먹은 양은 하나씩 늘리고 줄이거나, 다 먹었어요로 남은 양 전부를 보낸다', async () => {
    const bodies: unknown[] = []
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/items', () => HttpResponse.json([item({ quantity: 3 })])),
      http.post('/api/items/10/consume', async ({ request }) => {
        bodies.push(await request.json())
        return HttpResponse.json(item({ quantity: 1, version: 1 }))
      }),
    )
    const user = userEvent.setup()
    renderApp('/')

    await openRow(user, '우유')
    await user.click(screen.getByRole('button', { name: '먹었어요' }))
    await user.click(screen.getByRole('button', { name: '먹은 양 늘리기' }))
    await user.click(screen.getByRole('button', { name: '먹은 양 늘리기' }))
    expect(screen.getByLabelText('먹은 양')).toHaveValue(3)
    expect(screen.getByRole('button', { name: '먹은 양 늘리기' })).toBeDisabled()
    await user.click(screen.getByRole('button', { name: '먹은 양 줄이기' }))
    await user.click(screen.getByRole('button', { name: '2개 먹었어요' }))
    await waitFor(() => expect(bodies).toEqual([{ quantity: 2, version: 0 }]))

    await user.click(await screen.findByRole('button', { name: /우유/ }))
    await user.click(screen.getByRole('button', { name: '먹었어요' }))
    await user.click(screen.getByRole('button', { name: '다 먹었어요' }))
    await waitFor(() => expect(bodies).toHaveLength(2))
    expect(bodies[1]).toEqual({ quantity: 3, version: 0 })
  })

  it('더 보기에서 시트로 보관 위치·유통기한을 고치고, 잘못 등록한 재고는 삭제한다', async () => {
    let patched: unknown
    let deleted = false
    server.use(
      signedIn(),
      expiryEstimate(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/items', () => HttpResponse.json([item({ quantity: 2 })])),
      http.patch('/api/items/10', async ({ request }) => {
        patched = await request.json()
        return HttpResponse.json(item({ quantity: 2, location: 'FREEZER', version: 1 }))
      }),
      http.delete('/api/items/10', () => {
        deleted = true
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const user = userEvent.setup()
    renderApp('/')

    await openRow(user, '우유')
    await user.click(screen.getByRole('button', { name: '더 보기' }))
    await user.click(screen.getByRole('button', { name: '유통기한·보관 위치 고치기' }))
    const sheet = await screen.findByRole('dialog', { name: '우유' })
    await user.click(within(sheet).getByRole('radio', { name: '냉동' }))
    await user.click(within(sheet).getByRole('button', { name: /^유통기한/ }))
    await user.click(within(sheet).getByRole('button', { name: '12월 24일' }))
    await user.click(within(sheet).getByRole('button', { name: '저장' }))

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(patched).toEqual({ version: 0, location: 'FREEZER', expiresOn: '2026-12-24' })

    await user.click(screen.getByRole('button', { name: '더 보기' }))
    await user.click(screen.getByRole('button', { name: '잘못 등록해서 삭제' }))
    await waitFor(() => expect(deleted).toBe(true))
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
    await user.click(screen.getByRole('button', { name: '1개 먹었어요' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('다른 기기에서 먼저 바뀌었어요')
    expect(screen.getByLabelText('먹은 양')).toHaveValue(0.5)
  })

})

describe('재료 시트', () => {
  const setup = () => {
    const sent: { bulk: unknown } = { bulk: null }
    server.use(
      signedIn(),
      expiryEstimate(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/items', () => HttpResponse.json([])),
      http.post('/api/items/bulk', async ({ request }) => {
        sent.bulk = await request.json()
        return HttpResponse.json([item({ id: 30 })], { status: 201 })
      }),
    )
    return sent
  }

  it('재료를 누르면 시트에서 보관 위치·양·유통기한을 정하고, 추천 날짜로 되돌릴 수 있다', async () => {
    const sent = setup()
    const user = userEvent.setup()
    renderApp('/items/add')

    await user.click(await screen.findByRole('button', { name: '양파 자세히 정하기' }))
    const sheet = await screen.findByRole('dialog', { name: '양파' })
    expect(within(sheet).getByRole('radio', { name: '실온' })).toHaveAttribute('aria-checked', 'true')
    expect(await within(sheet).findByText(/두부 추천: 실온에 두면 30일쯤 괜찮아요/)).toBeInTheDocument()
    expect(within(sheet).getByRole('button', { name: '유통기한 1월 1일 (금) 두부 추천' })).toBeInTheDocument()

    // 달력에서 다른 날을 고르면 그 날짜로, "추천대로"를 누르면 다시 추정 날짜로
    await user.click(within(sheet).getByRole('button', { name: /^유통기한/ }))
    await user.click(within(sheet).getByRole('button', { name: '이전 달' }))
    await user.click(within(sheet).getByRole('button', { name: '12월 20일' }))
    expect(within(sheet).getByRole('button', { name: '유통기한 12월 20일 (일)' })).toBeInTheDocument()
    expect(within(sheet).getByText('실온에 두면 30일쯤 괜찮아요')).toBeInTheDocument()
    await user.click(within(sheet).getByRole('button', { name: '추천대로' }))
    expect(within(sheet).getByRole('button', { name: '유통기한 1월 1일 (금) 두부 추천' })).toBeInTheDocument()

    await user.click(within(sheet).getByRole('button', { name: /^유통기한/ }))
    await user.click(within(sheet).getByRole('button', { name: '이전 달' }))
    await user.click(within(sheet).getByRole('button', { name: '12월 20일' }))
    await user.click(within(sheet).getByRole('button', { name: '양 늘리기' }))
    await user.click(within(sheet).getByRole('button', { name: '담기' }))

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(screen.getByText('실온 · 2개 · 12월 20일까지')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: '1개 담기' }))
    await screen.findByRole('heading', { name: '냉장고에 1개 쏙 넣었어요' })
    expect(sent.bulk).toEqual({
      items: [{ name: '양파', category: 'VEGETABLE', unit: 'PIECE', location: 'PANTRY', quantity: 2, expiresOn: '2026-12-20' }],
    })
  })

  it('추정 날짜를 그대로 두면 유통기한을 보내지 않아 서버가 같은 규칙으로 정한다', async () => {
    const sent = setup()
    const user = userEvent.setup()
    renderApp('/items/add')

    await user.click(await screen.findByRole('button', { name: '두부 자세히 정하기' }))
    const sheet = await screen.findByRole('dialog', { name: '두부' })
    expect(await within(sheet).findByText(/두부 추천: 냉장에 두면 5일쯤 괜찮아요/)).toBeInTheDocument()
    await user.click(within(sheet).getByRole('button', { name: '담기' }))
    await user.click(screen.getByRole('button', { name: '1개 담기' }))

    await screen.findByRole('heading', { name: '냉장고에 1개 쏙 넣었어요' })
    expect(sent.bulk).toEqual({ items: [{ name: '두부', category: 'TOFU_BEAN', unit: 'PIECE', location: 'FRIDGE', quantity: 1 }] })
  })

  it('냉장고에 있던 같은 재료와 합쳐지면 이번에 담은 양과 모두 몇 개인지 따로 보여 준다', async () => {
    setup()
    server.use(
      http.post('/api/items/bulk', () =>
        HttpResponse.json([item({ id: 31, name: '두부', category: 'TOFU_BEAN', quantity: 2, expiresOn: '2026-12-08' })], { status: 201 }),
      ),
    )
    const user = userEvent.setup()
    renderApp('/items/add')

    await user.click(await screen.findByRole('button', { name: '두부 담기' }))
    await user.click(screen.getByRole('button', { name: '1개 담기' }))

    await screen.findByRole('heading', { name: '냉장고에 1개 쏙 넣었어요' })
    expect(screen.getByText(/1개 더해 모두 2개/)).toBeInTheDocument()
  })

  it('직접 입력한 이름은 같은 이름 재료의 카테고리를 고르고, 직접 고른 카테고리는 바꾸지 않는다', async () => {
    const sent = setup()
    const user = userEvent.setup()
    renderApp('/items/add')

    await user.type(await screen.findByLabelText('재료 이름'), '할머니 장아찌')
    await user.click(screen.getByRole('button', { name: '‘할머니 장아찌’ 직접 입력' }))
    const sheet = await screen.findByRole('dialog', { name: '할머니 장아찌' })
    expect(within(sheet).getByLabelText('카테고리')).toHaveValue('VEGETABLE')

    await user.click(within(sheet).getByRole('button', { name: '이름 고치기' }))
    const name = within(sheet).getByLabelText('이름')
    await user.clear(name)
    await user.type(name, '고등어')
    await waitFor(() => expect(within(sheet).getByLabelText('카테고리')).toHaveValue('SEAFOOD'))
    expect(within(sheet).getByText('재료 이름을 보고 골랐어요. 다르면 바꿔 주세요.')).toBeInTheDocument()

    await user.selectOptions(within(sheet).getByLabelText('카테고리'), 'PROCESSED')
    await user.click(within(sheet).getByRole('button', { name: '이름 고치기' }))
    await user.clear(within(sheet).getByLabelText('이름'))
    await user.type(within(sheet).getByLabelText('이름'), '돼지 삼겹살')
    expect(within(sheet).getByLabelText('카테고리')).toHaveValue('PROCESSED')
    await user.click(within(sheet).getByRole('button', { name: '담기' }))
    await user.click(screen.getByRole('button', { name: '1개 담기' }))

    await screen.findByRole('heading', { name: '냉장고에 1개 쏙 넣었어요' })
    expect(sent.bulk).toEqual({ items: [{ name: '돼지 삼겹살', category: 'PROCESSED', unit: 'PIECE', location: 'FRIDGE', quantity: 1 }] })
  })
})

describe('냉장고 화면', () => {
  it('목록 손잡이를 끝까지 올리면 전체 화면, 다시 누르면 원래 크기로 돌아간다', async () => {
    server.use(signedIn(), http.get('/api/me', () => HttpResponse.json(me())), http.get('/api/items', () => HttpResponse.json([item()])))
    const user = userEvent.setup()
    renderApp('/')

    await user.click(await screen.findByRole('button', { name: '냉장고 열기' }))
    const list = await screen.findByRole('region', { name: '냉장고 목록' })
    expect(list).toHaveStyle({ height: '64dvh' })

    const handle = within(list).getByRole('button', { name: '목록 크게 보기' })
    await user.pointer([
      { keys: '[MouseLeft>]', target: handle, coords: { clientY: 400 } },
      { target: handle, coords: { clientY: 200 } },
      { keys: '[/MouseLeft]', target: handle, coords: { clientY: 200 } },
    ])
    expect(list).toHaveStyle({ height: '100dvh' })
    expect(screen.queryByRole('status')).not.toBeInTheDocument()
    await user.click(within(list).getByRole('button', { name: '목록 작게 보기' }))
    expect(list).toHaveStyle({ height: '64dvh' })
    // 전체 화면으로 올리면 두부가 사라지고, 내리면 목록 뒤에서 다시 올라와 말풍선을 보인다
    expect(await screen.findByRole('status')).toBeInTheDocument()
  })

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

describe('재료 담기', () => {
  const receipt = (overrides: Partial<Receipt> = {}): Receipt => ({
    id: 7,
    status: 'PARSED',
    failureReason: null,
    storeName: '동네마트',
    purchasedOn: '2026-12-01',
    totalAmount: 8790,
    itemsTotal: 8790,
    totalMismatch: false,
    items: [
      { id: 1, rawName: '국산콩두부 300g', name: '두부', category: 'TOFU_BEAN', quantity: 1, unit: 'PIECE', unitPrice: null, amount: 2500, excluded: false },
      { id: 2, rawName: '서울우유 1L', name: '우유', category: 'DAIRY', quantity: 2, unit: 'PIECE', unitPrice: 2900, amount: 5800, excluded: false },
      { id: 3, rawName: '종량제봉투', name: '종량제봉투', category: 'ETC', quantity: 1, unit: 'PIECE', unitPrice: null, amount: 490, excluded: true },
    ],
    editedAt: null,
    version: 3,
    confirmedAt: null,
    createdAt: '2026-12-02T10:00:00Z',
    ...overrides,
  })
  // 읽는 중에 테스트가 끝나면 화면이 내려가며 읽기 멈춤(cancel)을 보낸다
  const base = () => [
    signedIn(),
    expiryEstimate(),
    http.get('/api/me', () => HttpResponse.json(me())),
    http.get('/api/items', () => HttpResponse.json([])),
    http.post('/api/receipts/7/cancel', () => new HttpResponse(null, { status: 204 })),
  ]

  it('여러 재료를 골라 한 번에 담고, 담은 날 기준 유통기한을 보여 주며 수정할 수 있다', async () => {
    let bulk: unknown = null
    let patch: unknown = null
    server.use(
      ...base(),
      http.post('/api/items/bulk', async ({ request }) => {
        bulk = await request.json()
        return HttpResponse.json(
          [
            item({ id: 21, name: '대파', category: 'VEGETABLE', unit: 'BUNCH', expiresOn: '2026-12-09', expiresOnEstimated: true }),
            item({ id: 22, name: '양파', category: 'VEGETABLE', location: 'PANTRY', expiresOn: '2027-01-01', expiresOnEstimated: true }),
          ],
          { status: 201 },
        )
      }),
      http.patch('/api/items/22', async ({ request }) => {
        patch = await request.json()
        return HttpResponse.json(
          item({ id: 22, name: '양파', category: 'VEGETABLE', location: 'PANTRY', expiresOn: '2026-12-20', expiresOnEstimated: false, version: 1 }),
        )
      }),
    )
    const user = userEvent.setup()
    renderApp('/')

    await user.click(await screen.findByRole('button', { name: '재료 담기' }))
    await user.type(await screen.findByLabelText('재료 이름'), '대파')
    await user.click(screen.getByRole('button', { name: '대파 담기' }))
    await user.clear(screen.getByLabelText('재료 이름'))
    await user.click(screen.getByRole('button', { name: '양파 담기' }))
    expect(screen.getByRole('button', { name: '양파 담기' })).toHaveAttribute('aria-pressed', 'true')
    await user.click(screen.getByRole('button', { name: '2개 담기' }))

    expect(await screen.findByRole('heading', { name: '냉장고에 2개 쏙 넣었어요' })).toBeInTheDocument()
    expect(bulk).toEqual({
      items: [
        { name: '대파', category: 'VEGETABLE', unit: 'BUNCH', location: 'FRIDGE', quantity: 1 },
        { name: '양파', category: 'VEGETABLE', unit: 'PIECE', location: 'PANTRY', quantity: 1 },
      ],
    })
    const list = screen.getByRole('list', { name: '담은 재료' })
    expect(within(list).getByText('냉장 · 1묶음 · 12월 9일까지')).toBeInTheDocument()
    expect(within(list).getByText('실온 · 1개 · 1월 1일까지')).toBeInTheDocument()
    expect(within(list).getAllByText('두부 추천')).toHaveLength(2)

    await user.click(screen.getByRole('button', { name: '양파 수정' }))
    const sheet = await screen.findByRole('dialog', { name: '양파' })
    await user.click(within(sheet).getByRole('button', { name: /^유통기한/ }))
    await user.click(within(sheet).getByRole('button', { name: '이전 달' }))
    await user.click(within(sheet).getByRole('button', { name: '12월 20일' }))
    await user.click(within(sheet).getByRole('button', { name: '저장' }))

    expect(await within(list).findByText('실온 · 1개 · 12월 20일까지')).toBeInTheDocument()
    expect(within(list).getAllByText('두부 추천')).toHaveLength(1)
    expect(patch).toEqual({ version: 0, expiresOn: '2026-12-20' })
    await user.click(screen.getByRole('link', { name: '완료' }))
    await screen.findByText(EMPTY_LINE)
  })

  it('흔한 재료 목록에 없는 재료도 공공데이터 목록에서 찾고, 다른 이름으로도 찾는다', async () => {
    server.use(...base())
    const user = userEvent.setup()
    renderApp('/items/add')

    await user.type(await screen.findByLabelText('재료 이름'), '큰느타리')

    expect(await screen.findByRole('button', { name: '새송이버섯 담기' })).toBeInTheDocument()
    expect(screen.getByText('채소 · 큰느타리버섯')).toBeInTheDocument()

    await user.clear(screen.getByLabelText('재료 이름'))
    await user.type(screen.getByLabelText('재료 이름'), '깻잎')
    expect(await screen.findByRole('button', { name: '깻잎 담기' })).toBeInTheDocument()
  })

  it('사진을 고르면 영수증을 올리고, 읽는 동안 기다렸다가 읽은 품목을 보여 준다', async () => {
    let uploaded = ''
    let reads = 0
    server.use(
      ...base(),
      http.post('/api/receipts', async ({ request }) => {
        // formData()로 읽으면 Node 24(CI)에서 multipart 파싱이 실패해 본문을 그대로 읽는다
        uploaded = await request.text()
        return HttpResponse.json({ id: 7, status: 'UPLOADED' }, { status: 202 })
      }),
      http.get('/api/receipts/7', () => {
        reads += 1
        return HttpResponse.json(reads === 1 ? receipt({ status: 'PARSING', items: [] }) : receipt())
      }),
    )
    const user = userEvent.setup()
    renderApp('/items/add')

    await user.click(await screen.findByRole('button', { name: /사진으로 한 번에 담기/ }))
    const dialog = await screen.findByRole('dialog', { name: '장 본 재료, 사진 한 장이면 끝' })
    await user.upload(within(dialog).getByLabelText('앨범에서 고르기'), new File(['jpeg'], 'receipt.jpg', { type: 'image/jpeg' }))

    expect(await screen.findByText('두부가 영수증을 읽고 있어요')).toBeInTheDocument()
    expect(screen.getByRole('progressbar', { name: '영수증 읽는 중' })).toBeInTheDocument()
    const list = await screen.findByRole('list', { name: '읽은 품목' }, { timeout: 4000 })
    expect(within(list).getAllByRole('listitem')).toHaveLength(3)
    // 처음에는 모두 체크. AI가 식품이 아니라고 본 품목은 표시만 한다
    expect(within(list).getAllByRole('checkbox', { checked: true })).toHaveLength(3)
    expect(within(list).getByText('식품 아닐 수 있음')).toBeInTheDocument()
    expect(screen.getByText(/동네마트/).nextElementSibling).toHaveTextContent('품목 3개')
    expect(screen.getByRole('button', { name: '재료 3개 냉장고에 넣기' })).toBeEnabled()
    // 테스트 환경(jsdom → Node fetch)에서는 파일 이름이 'blob'으로 바뀌고, Node 24에서는 파일 내용도 비어서 전달돼
    // 필드 이름과 형식만 본다
    expect(uploaded).toContain('name="image"')
    expect(uploaded).toContain('Content-Type: image/jpeg')
  })

  it('읽는 중에 화면을 나가면 읽기를 멈추고, 다 읽은 뒤에 나가면 멈추지 않는다', async () => {
    let status: Receipt['status'] = 'PARSING'
    let cancels = 0
    server.use(
      // 같은 요청에는 앞에 둔 처리기가 먼저 답한다
      http.post('/api/receipts/7/cancel', () => {
        cancels += 1
        return new HttpResponse(null, { status: 204 })
      }),
      ...base(),
      http.get('/api/receipts/7', () => HttpResponse.json(status === 'PARSING' ? receipt({ status, items: [] }) : receipt())),
    )
    const reading = renderApp('/receipts/7')
    expect(await screen.findByText('두부가 영수증을 읽고 있어요')).toBeInTheDocument()
    expect(screen.getByText(/나가면 읽기를 멈춰요/)).toBeInTheDocument()
    // StrictMode가 한 번 더 그려도 멈추지 않는다
    await new Promise((resolve) => setTimeout(resolve, 20))
    expect(cancels).toBe(0)

    reading.unmount()
    await waitFor(() => expect(cancels).toBe(1))

    status = 'PARSED'
    const done = renderApp('/receipts/7')
    expect(await screen.findByRole('list', { name: '읽은 품목' })).toBeInTheDocument()
    done.unmount()
    await new Promise((resolve) => setTimeout(resolve, 20))
    expect(cancels).toBe(1)
  })

  it('이미 올린 영수증이면 그때 읽은 결과로 보낸다', async () => {
    server.use(
      ...base(),
      http.post('/api/receipts', () => problem(409, 'DUPLICATE_RECEIPT', { receiptId: 7 })),
      http.get('/api/receipts/7', () => HttpResponse.json(receipt())),
    )
    const user = userEvent.setup()
    renderApp('/items/add')

    await user.click(await screen.findByRole('button', { name: /사진으로 한 번에 담기/ }))
    await user.upload(await screen.findByLabelText('사진 찍기'), new File(['jpeg'], 'receipt.jpg', { type: 'image/jpeg' }))

    expect(await screen.findByText(/이미 올린 영수증이에요/)).toBeInTheDocument()
    expect(await screen.findByRole('list', { name: '읽은 품목' })).toBeInTheDocument()
  })

  it('체크한 재료를 바로 냉장고에 넣고 지출로 확정한 뒤 담은 화면에서 고칠 수 있다', async () => {
    let confirmBody: unknown = null
    server.use(
      ...base(),
      http.get('/api/receipts/7', () => HttpResponse.json(receipt())),
      http.post('/api/receipts/7/confirm', async ({ request }) => {
        confirmBody = await request.json()
        return HttpResponse.json({
          receipt: receipt({ status: 'CONFIRMED', confirmedAt: '2026-12-03T10:00:00Z' }),
          items: [
            item({ id: 30, name: '두부', category: 'TOFU_BEAN', quantity: 1, purchasedOn: '2026-12-01', expiresOn: '2026-12-06', expiresOnEstimated: true }),
            item({ id: 31, name: '우유', category: 'DAIRY', quantity: 2, purchasedOn: '2026-12-01', expiresOn: '2026-12-08', expiresOnEstimated: true }),
          ],
        })
      }),
    )
    const user = userEvent.setup()
    renderApp('/receipts/7')

    // 체크를 풀면 버튼 개수와 넣는 재료에서 빠진다
    await user.click(await screen.findByRole('checkbox', { name: '종량제봉투 냉장고에 넣기' }))
    expect(screen.getByRole('checkbox', { name: '종량제봉투 냉장고에 넣기' })).not.toBeChecked()
    await user.click(screen.getByRole('button', { name: '재료 2개 냉장고에 넣기' }))

    // 담기 화면을 거치지 않고 바로 담은 화면으로 가서, 줄마다 보관 위치·양·유통기한을 고칠 수 있다
    expect(await screen.findByRole('heading', { name: '냉장고에 2개 쏙 넣었어요' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '우유 수정' })).toBeInTheDocument()
    expect(confirmBody).toEqual({
      version: 3,
      items: [
        { name: '두부', category: 'TOFU_BEAN', unit: 'PIECE', location: 'FRIDGE', quantity: 1 },
        { name: '우유', category: 'DAIRY', unit: 'PIECE', location: 'FRIDGE', quantity: 2 },
      ],
    })
  })

  it('넣을 품목을 모두 빼면 지출로만 확정한다', async () => {
    let confirmBody: unknown = null
    const onlyBag = receipt({ items: [receipt().items[2]] })
    server.use(
      ...base(),
      http.get('/api/receipts/7', () => HttpResponse.json(onlyBag)),
      http.post('/api/receipts/7/confirm', async ({ request }) => {
        confirmBody = await request.json()
        return HttpResponse.json({ receipt: { ...onlyBag, status: 'CONFIRMED', confirmedAt: '2026-12-03T10:00:00Z' }, items: [] })
      }),
    )
    const user = userEvent.setup()
    renderApp('/receipts/7')

    expect(await screen.findByRole('button', { name: '재료 1개 냉장고에 넣기' })).toBeInTheDocument()
    await user.click(screen.getByRole('checkbox', { name: '종량제봉투 냉장고에 넣기' }))
    await user.click(screen.getByRole('button', { name: '지출로만 기록하기' }))

    expect(await screen.findByText('냉장고에 넣고 지출로 기록한 영수증이에요')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '지출로만 기록하기' })).not.toBeInTheDocument()
    expect(confirmBody).toEqual({ version: 3, items: [] })
  })

  it('읽지 못한 영수증은 이유를 알려 주고 다시 읽기를 요청한다', async () => {
    let retried = false
    server.use(
      ...base(),
      http.get('/api/receipts/7', () =>
        HttpResponse.json(retried ? receipt({ status: 'PARSING', items: [] }) : receipt({ status: 'FAILED', failureReason: 'NO_ITEMS', items: [] })),
      ),
      http.post('/api/receipts/7/retry', () => {
        retried = true
        return HttpResponse.json({ id: 7, status: 'UPLOADED' }, { status: 202 })
      }),
    )
    const user = userEvent.setup()
    renderApp('/receipts/7')

    expect(await screen.findByText(/품목을 찾지 못했어요/)).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: '다시 읽기' }))

    expect(await screen.findByText('두부가 영수증을 읽고 있어요')).toBeInTheDocument()
    expect(retried).toBe(true)
  })
})

describe('식비 통계', () => {
  it('이번 달 식비를 전월과 비교하고 분류별로 보여 주며, 이전 달로 넘길 수 있다', async () => {
    const months: string[] = []
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/spending', ({ request }) => {
        const month = new URL(request.url).searchParams.get('month') ?? ''
        months.push(month)
        if (months.length > 1) {
          return HttpResponse.json({ month, total: 0, previousTotal: 0, changePercent: null, categories: [], receipts: [] })
        }
        return HttpResponse.json({
          month,
          total: 7300,
          previousTotal: 5000,
          changePercent: 46,
          categories: [
            { category: 'TOFU_BEAN', amount: 4000 },
            { category: 'DAIRY', amount: 2800 },
            { category: 'ETC', amount: 500 },
          ],
          receipts: [{ id: 7, storeName: '동네마트', purchasedOn: '2026-12-01', amount: 7300 }],
        })
      }),
    )
    const user = userEvent.setup()
    renderApp('/spending')

    const total = await screen.findByRole('region', { name: '합계' })
    expect(within(total).getByText('7,300원')).toBeInTheDocument()
    expect(within(total).getByText('지난달보다 2,300원(46%) 더 썼어요')).toBeInTheDocument()
    const categories = screen.getByRole('region', { name: '분류별 금액' })
    expect(within(categories).getAllByRole('listitem').map((li) => li.textContent)).toEqual(['두부·콩4,000원55%', '유제품2,800원38%', '기타500원7%'])
    expect(screen.getByRole('link', { name: /동네마트/ })).toHaveAttribute('href', '/receipts/7')
    expect(screen.getByRole('button', { name: '다음 달' })).toBeDisabled()

    await user.click(screen.getByRole('button', { name: '이전 달' }))

    expect(await screen.findByText('이 달에 기록한 식비가 없어요')).toBeInTheDocument()
    expect(months[1]).not.toEqual(months[0])
    expect(months[0]).toMatch(/^\d{4}-\d{2}$/)
  })
})

describe('월별 추이', () => {
  const month = (m: string, extra: Record<string, unknown> = {}) => ({
    month: m, spending: 0, receipts: 0, consumed: 0, discarded: 0, expiredDiscarded: 0, discardPercent: null, ...extra,
  })

  it('달마다 식비와 버린 비율을 막대로 보여 주고, 막대를 누르면 그달 숫자, 표로 보기에 모든 숫자가 있다', async () => {
    const asked: string[] = []
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/stats/monthly', ({ request }) => {
        const months = Number(new URL(request.url).searchParams.get('months'))
        asked.push(String(months))
        const list = [
          month('2026-11', { spending: 50000, receipts: 3, consumed: 6, discarded: 2, expiredDiscarded: 2, discardPercent: 25 }),
          month('2026-12', { spending: 12300, receipts: 1, consumed: 3, discarded: 1, expiredDiscarded: 1, discardPercent: 25 }),
        ]
        return HttpResponse.json({ months: [...Array.from({ length: months - 2 }, (_, i) => month(`2026-0${i + 1}`)), ...list] })
      }),
    )
    const user = userEvent.setup()
    renderApp('/stats')

    const spending = await screen.findByRole('region', { name: '식비' })
    expect(spending).toHaveTextContent('이번 달 12,300원')
    expect(within(spending).getByRole('button', { name: '12월 12,300원' })).toHaveAttribute('aria-pressed', 'true')

    await user.click(within(spending).getByRole('button', { name: '11월 50,000원' }))
    expect(spending).toHaveTextContent('11월 50,000원영수증 3장')

    const discard = screen.getByRole('region', { name: '버린 비율' })
    expect(discard).toHaveTextContent('이번 달 25%')
    expect(within(discard).getByRole('button', { name: '1월 기록 없음' })).toBeInTheDocument()

    await user.click(screen.getByText('표로 보기'))
    const rows = screen.getAllByRole('row')
    expect(rows[rows.length - 1]).toHaveTextContent('2026-1212,300원3125%')

    await user.click(screen.getByRole('button', { name: '12개월' }))
    expect(await within(screen.getByRole('region', { name: '식비' })).findAllByRole('button')).toHaveLength(12)
    expect(asked).toEqual(['6', '12'])
  })

  it('기록이 없으면 막대 대신 안내를 보여 준다', async () => {
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/stats/monthly', () => HttpResponse.json({ months: [month('2026-11'), month('2026-12')] })),
    )
    renderApp('/stats')

    expect(await screen.findByText('확정한 영수증이 없어요')).toBeInTheDocument()
    expect(screen.getByText('먹었어요·버렸어요 기록이 없어요')).toBeInTheDocument()
  })
})

describe('AI 사용량', () => {
  const feature = (f: string, calls: number, extra: Record<string, unknown> = {}) => ({
    feature: f, calls, failures: 0, costUsd: 0, inputTokens: 0, outputTokens: 0, avgLatencyMs: calls ? 1000 : null, usedToday: 0, dailyLimit: 20, ...extra,
  })

  it('설정에서 열면 우리 집 호출 수·비용, 기능별·모델별, 내가 오늘 남은 횟수를 보여 준다', async () => {
    const months: string[] = []
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/ai-usage', ({ request }) => {
        const month = new URL(request.url).searchParams.get('month') ?? ''
        months.push(month)
        if (months.length > 1) {
          return HttpResponse.json({ month, calls: 0, failures: 0, costUsd: 0, budgetReached: true, features: [feature('CHAT', 0, { dailyLimit: 50 })], models: [] })
        }
        return HttpResponse.json({
          month,
          calls: 3,
          failures: 1,
          costUsd: 0.0123,
          budgetReached: false,
          features: [
            feature('RECEIPT', 2, { failures: 1, costUsd: 0.0123, avgLatencyMs: 4200, usedToday: 2 }),
            feature('CHAT', 1, { usedToday: 1, dailyLimit: 50 }),
            feature('MENU', 0),
          ],
          models: [
            { model: 'claude-haiku', calls: 2, failures: 1, costUsd: 0.0123, avgLatencyMs: 4200 },
            { model: 'qwen2.5:7b', calls: 1, failures: 0, costUsd: 0, avgLatencyMs: 1000 },
          ],
        })
      }),
    )
    const user = userEvent.setup()
    renderApp('/ai-usage')

    const total = await screen.findByRole('region', { name: '합계' })
    expect(within(total).getByText('3번')).toBeInTheDocument()
    expect(total).toHaveTextContent('실패 1번 · 비용 $0.0123')
    const today = screen.getByRole('region', { name: '오늘 남은 횟수' })
    expect(within(today).getAllByRole('listitem').map((li) => li.textContent)).toEqual([
      '영수증 인식18번 남음2/20',
      '냉장고 대화49번 남음1/50',
      '메뉴 찾기20번 남음0/20',
    ])
    // 기능별은 쓴 것만
    const features = screen.getByRole('region', { name: '기능별' })
    expect(within(features).getAllByRole('listitem')).toHaveLength(2)
    expect(features).toHaveTextContent('평균 4.2초 · 실패 1번')
    expect(within(screen.getByRole('region', { name: '모델별' })).getByText('qwen2.5:7b')).toBeInTheDocument()
    expect(screen.queryByRole('status')).not.toBeInTheDocument()

    // 지난달은 오늘 남은 횟수와 상한 안내 없이
    await user.click(screen.getByRole('button', { name: '이전 달' }))
    expect(await screen.findByText('이 달에는 AI를 쓰지 않았어요.')).toBeInTheDocument()
    expect(screen.queryByRole('region', { name: '오늘 남은 횟수' })).not.toBeInTheDocument()
    expect(screen.queryByRole('status')).not.toBeInTheDocument()
  })

  it('이번 달 비용 상한에 닿으면 AI 없이 동작한다고 알린다', async () => {
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/ai-usage', () =>
        HttpResponse.json({ month: '2026-12', calls: 0, failures: 0, costUsd: 0, budgetReached: true, features: [], models: [] }),
      ),
    )
    renderApp('/ai-usage')

    expect(await screen.findByRole('status')).toHaveTextContent('이번 달 AI 사용 한도에 닿았어요')
  })
})

describe('유통기한 알림', () => {
  // 테스트 전용 VAPID 공개키 (백엔드 application-test.yml과 같은 값)
  const PUBLIC_KEY = 'BCOPUszFrYmPchHm7_3kcQMbkvAp240usJZ7dhX0G3-K9jCnrBfAWH2JXZAv8drQjfWt0AzaY5BLtaUfWaYYwN4'
  const ENDPOINT = 'https://fcm.googleapis.com/fcm/send/abc'
  const keyBytes = () => Uint8Array.from(atob(PUBLIC_KEY.replace(/-/g, '+').replace(/_/g, '/') + '='), (c) => c.charCodeAt(0))

  /** jsdom에는 서비스 워커·PushManager·Notification이 없어 흉내 낸다 */
  function fakeBrowserPush({ permission = 'default', grant = true, subscribed = false } = {}) {
    let current: object | null = null
    const subscription = {
      endpoint: ENDPOINT,
      options: { applicationServerKey: keyBytes().buffer },
      toJSON: () => ({ endpoint: ENDPOINT, expirationTime: null, keys: { p256dh: 'p256dh-key', auth: 'auth-key' } }),
      unsubscribe: vi.fn(async () => {
        current = null
        return true
      }),
    }
    if (subscribed) current = subscription
    const pushManager = {
      getSubscription: vi.fn(async () => current),
      subscribe: vi.fn(async () => {
        current = subscription
        return subscription
      }),
    }
    Object.defineProperty(navigator, 'serviceWorker', { value: { ready: Promise.resolve({ pushManager }) }, configurable: true })
    vi.stubGlobal('PushManager', function PushManager() {})
    const notification = {
      permission,
      requestPermission: vi.fn(async () => {
        notification.permission = grant ? 'granted' : 'denied'
        return notification.permission
      }),
    }
    vi.stubGlobal('Notification', notification)
    return { pushManager, subscription, notification }
  }

  afterEach(() => {
    vi.unstubAllGlobals()
    delete (navigator as { serviceWorker?: unknown }).serviceWorker
  })

  function openSettings(extra: Parameters<typeof server.use> = []) {
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/items', () => HttpResponse.json([])),
      http.get('/api/households/me', () =>
        HttpResponse.json({ id: 1, name: '우리 집', inviteCode: 'ABCD2345', inviteCodeExpiresAt: '2026-12-08T00:00:00Z', members: [] }),
      ),
      ...extra,
    )
    const user = userEvent.setup()
    renderApp('/')
    return user
  }

  it('켜면 권한을 묻고 서버 키로 구독해 등록하고, 시험 알림을 보낸 뒤 끌 수 있다', async () => {
    const { pushManager, subscription } = fakeBrowserPush()
    const registered: unknown[] = []
    const removed: unknown[] = []
    const user = openSettings([
      http.get('/api/push/vapid-public-key', () => HttpResponse.json({ publicKey: PUBLIC_KEY })),
      http.post('/api/push/subscriptions', async ({ request }) => {
        registered.push(await request.json())
        return new HttpResponse(null, { status: 204 })
      }),
      http.delete('/api/push/subscriptions', async ({ request }) => {
        removed.push(await request.json())
        return new HttpResponse(null, { status: 204 })
      }),
      http.post('/api/push/test', () => HttpResponse.json({ sent: 1 })),
    ])

    await user.click(await screen.findByRole('button', { name: '설정' }))
    const toggle = await screen.findByRole('switch', { name: '유통기한 알림' })
    await waitFor(() => expect(toggle).toBeEnabled())
    expect(toggle).not.toBeChecked()

    await user.click(toggle)

    await waitFor(() => expect(toggle).toBeChecked())
    expect(pushManager.subscribe).toHaveBeenCalledWith({ userVisibleOnly: true, applicationServerKey: keyBytes() })
    expect(registered).toEqual([{ endpoint: ENDPOINT, expirationTime: null, keys: { p256dh: 'p256dh-key', auth: 'auth-key' } }])

    await user.click(screen.getByRole('button', { name: '시험 알림 보내기' }))
    expect(await screen.findByText('시험 알림을 보냈어요')).toBeInTheDocument()

    await user.click(toggle)

    await waitFor(() => expect(toggle).not.toBeChecked())
    expect(removed).toEqual([{ endpoint: ENDPOINT }])
    expect(subscription.unsubscribe).toHaveBeenCalled()
  })

  it('알림 권한을 거절하면 브라우저 설정에서 허용하라고 알려 준다', async () => {
    const { pushManager } = fakeBrowserPush({ grant: false })
    const user = openSettings()

    await user.click(await screen.findByRole('button', { name: '설정' }))
    const toggle = await screen.findByRole('switch', { name: '유통기한 알림' })
    await waitFor(() => expect(toggle).toBeEnabled())
    await user.click(toggle)

    expect(await screen.findByRole('alert')).toHaveTextContent('브라우저 설정에서 이 사이트의 알림을 허용해 주세요')
    expect(toggle).not.toBeChecked()
    expect(pushManager.subscribe).not.toHaveBeenCalled()
  })

  it('이 브라우저가 이미 구독 중이면 켜진 상태로 보여 주고 지금 계정으로 다시 등록한다', async () => {
    fakeBrowserPush({ permission: 'granted', subscribed: true })
    const registered: unknown[] = []
    const user = openSettings([
      http.post('/api/push/subscriptions', async ({ request }) => {
        registered.push(await request.json())
        return new HttpResponse(null, { status: 204 })
      }),
    ])

    await user.click(await screen.findByRole('button', { name: '설정' }))

    await waitFor(() => expect(screen.getByRole('switch', { name: '유통기한 알림' })).toBeChecked())
    expect(registered.length).toBeGreaterThan(0)
  })

  it('알림을 지원하지 않는 iPhone Safari 탭에서는 홈 화면에 추가하라고 안내한다', async () => {
    vi.spyOn(navigator, 'userAgent', 'get').mockReturnValue('Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X)')
    const user = openSettings()

    await user.click(await screen.findByRole('button', { name: '설정' }))

    expect(await screen.findByText(/홈 화면에 추가로 설치한 앱에서 켤 수 있어요/)).toBeInTheDocument()
    expect(screen.queryByRole('switch')).not.toBeInTheDocument()
  })
})

describe('레시피', () => {
  const summary = (id: number, title: string, ownedCount = 1) => ({
    id, title, category: '반찬', source: 'PUBLIC_DB', ingredientCount: 3, ownedCount,
  })

  it('홈에서 레시피를 찾아 열면 재료마다 냉장고에 있는지와 만드는 법, 출처를 보여 준다', async () => {
    const queries: (string | null)[] = []
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/items', () => HttpResponse.json([])),
      http.get('/api/recipes', ({ request }) => {
        const q = new URL(request.url).searchParams.get('q')
        queries.push(q)
        return HttpResponse.json({ items: q ? [summary(7, '두부조림', 2)] : [summary(1, '계란말이')], hasNext: false })
      }),
      http.get('/api/recipes/7', () =>
        HttpResponse.json({
          id: 7,
          title: '두부조림',
          category: '반찬',
          source: 'PUBLIC_DB',
          attribution: '식품의약품안전처 조리식품의 레시피 DB',
          ingredients: [
            { section: null, name: '두부', amountText: '300g', rawText: '두부 300g(1모)', owned: true },
            { section: null, name: '대파', amountText: '10g', rawText: '대파 10g', owned: false },
            { section: '양념장', name: '진간장', amountText: '2큰술', rawText: '진간장 2큰술', owned: true },
            { section: '양념장', name: null, amountText: null, rawText: '200g', owned: false },
          ],
          ingredientCount: 3,
          ownedCount: 2,
          steps: ['두부를 도톰하게 썬다.', '양념장을 끼얹어 조린다.'],
          sourceUrls: [],
          saved: false,
        }),
      ),
    )
    const user = userEvent.setup()
    renderApp('/')

    await user.click(await screen.findByRole('button', { name: /메뉴 추천 받기/ }))
    await user.click(await screen.findByRole('link', { name: '레시피 이름으로 찾아보기' }))
    expect(await screen.findByRole('link', { name: /계란말이/ })).toBeInTheDocument()

    await user.type(screen.getByRole('searchbox', { name: '레시피 이름' }), '두부')
    await user.click(screen.getByRole('button', { name: '찾기' }))
    const row = await screen.findByRole('link', { name: /두부조림/ })
    expect(row).toHaveTextContent('재료 3개 중 2개 있어요')
    expect(queries).toContain('두부')

    await user.click(row)

    const ingredients = await screen.findByRole('region', { name: '재료' })
    expect(within(ingredients).getByText('3개 중 2개 있어요')).toBeInTheDocument()
    const rows = within(ingredients).getAllByRole('listitem')
    expect(rows.map((r) => r.textContent)).toEqual(['두부300g있음', '대파10g없음', '진간장2큰술있음', '200g'])
    expect(within(ingredients).getByRole('heading', { name: '양념장' })).toBeInTheDocument()
    const steps = within(screen.getByRole('region', { name: '만드는 법' })).getAllByRole('listitem')
    expect(steps.map((s) => s.textContent)).toEqual(['1두부를 도톰하게 썬다.', '2양념장을 끼얹어 조린다.'])
    expect(screen.getByText('출처: 식품의약품안전처 조리식품의 레시피 DB')).toBeInTheDocument()
  })

  it('결과가 많으면 더 보기로 다음 20개를 불러오고, 없으면 없다고 알려 준다', async () => {
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/recipes', ({ request }) => {
        const url = new URL(request.url)
        if (url.searchParams.get('q') === '없는요리') return HttpResponse.json({ items: [], hasNext: false })
        return url.searchParams.get('page') === '0'
          ? HttpResponse.json({ items: [summary(1, '김치찌개')], hasNext: true })
          : HttpResponse.json({ items: [summary(2, '된장찌개')], hasNext: false })
      }),
    )
    const user = userEvent.setup()
    renderApp('/recipes')

    expect(await screen.findByRole('link', { name: /김치찌개/ })).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: '더 보기' }))
    expect(await screen.findByRole('link', { name: /된장찌개/ })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '더 보기' })).not.toBeInTheDocument()

    await user.type(screen.getByRole('searchbox', { name: '레시피 이름' }), '없는요리{Enter}')
    expect(await screen.findByText("'없는요리' 레시피가 없어요")).toBeInTheDocument()
  })

  it('질문으로 메뉴를 찾고, DB에 없는 메뉴는 정리 화면에서 기다린 뒤 AI가 정리한 레시피로 연다', async () => {
    let asked: unknown = null
    let reported = false
    let resolves = 0
    let finish: () => void = () => {}
    const resolving = new Promise<void>((resolve) => (finish = resolve))
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/items', () => HttpResponse.json([])),
      http.get('/api/menus/status', () => HttpResponse.json({ available: true, reason: null })),
      http.post('/api/menus/search', async ({ request }) => {
        asked = await request.json()
        return HttpResponse.json({
          question: '집들이 음식',
          menus: [
            { name: '밀푀유나베', recipeId: null },
            { name: '월남쌈', recipeId: 3 },
          ],
          links: [{ title: '집들이 음식 추천', url: 'https://blog.example/1' }],
        })
      }),
      http.post('/api/menus/resolve', async () => {
        resolves += 1
        await resolving
        return HttpResponse.json({ menuName: '밀푀유나베', recipeId: 9, generated: true, links: [] })
      }),
      http.get('/api/recipes/9', () =>
        HttpResponse.json({
          id: 9,
          title: '밀푀유나베',
          category: null,
          source: 'GENERATED',
          attribution: null,
          ingredients: [{ section: null, name: '배추', amountText: '1/4통', rawText: '배추 1/4통', owned: false }],
          ingredientCount: 1,
          ownedCount: 0,
          steps: ['배추와 고기를 겹친다.', '육수를 붓고 끓인다.'],
          sourceUrls: ['https://blog.example/post/1'],
          saved: false,
        }),
      ),
      http.post('/api/recipes/9/report', () => {
        reported = true
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const user = userEvent.setup()
    renderApp('/')

    await user.click(await screen.findByRole('button', { name: /메뉴 추천 받기/ }))
    await user.click(await screen.findByRole('button', { name: '집들이 음식' }))

    const menus = await screen.findByRole('list', { name: '찾은 메뉴' })
    expect(asked).toEqual({ question: '집들이 음식' })
    // 내 질문은 말풍선으로 남는다
    expect(within(screen.getByRole('main', { name: '대화' })).getByText('집들이 음식')).toBeInTheDocument()
    expect(within(menus).getByRole('link', { name: /월남쌈/ })).toHaveTextContent('레시피 보기')
    await user.click(within(menus).getByRole('link', { name: /밀푀유나베/ }))

    // 누르자마자 정리 화면으로 가서 진행 막대를 보여 준다. StrictMode여도 한 번만 부른다
    expect(await screen.findByRole('progressbar', { name: '레시피 정리 중' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: '밀푀유나베' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '대화로 돌아가기' })).toHaveAttribute('href', '/menus')
    finish()

    const generated = await screen.findByRole('region', { name: 'AI가 정리한 레시피' })
    expect(within(generated).getByRole('link', { name: 'blog.example/post/1' })).toHaveAttribute('href', 'https://blog.example/post/1')
    await user.click(within(generated).getByRole('button', { name: '별로였어요 (숨기기)' }))
    await waitFor(() => expect(reported).toBe(true))
    expect(resolves).toBe(1)
  })

  it('레시피를 정리하지 못하면 참고할 글을 보여 주고, 메뉴 찾기를 못 쓰면 이유를 알려 준다', async () => {
    let searches = 0
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/items', () => HttpResponse.json([])),
      http.get('/api/menus/status', () => HttpResponse.json({ available: true, reason: null })),
      http.post('/api/menus/search', () => {
        searches += 1
        return searches === 1
          ? HttpResponse.json({ question: '맥주 안주', menus: [{ name: '새우회', recipeId: null }], links: [] })
          : problem(503, 'MENU_SEARCH_UNAVAILABLE', { detail: '지금은 메뉴를 찾을 수 없어요. 레시피 이름으로 찾아 주세요.' })
      }),
      http.post('/api/menus/resolve', () =>
        HttpResponse.json({ menuName: '새우회', recipeId: null, generated: false, links: [{ title: '새우회 손질법', url: 'https://blog.example/2' }] }),
      ),
    )
    const user = userEvent.setup()
    renderApp('/')

    await user.click(await screen.findByRole('button', { name: /메뉴 추천 받기/ }))
    await user.click(await screen.findByRole('button', { name: '맥주 안주' }))
    await user.click(await screen.findByRole('link', { name: /새우회/ }))
    expect(await screen.findByText('레시피를 정리하지 못했어요. 이 글들을 참고해 주세요.')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '새우회 손질법' })).toHaveAttribute('href', 'https://blog.example/2')
    await user.click(screen.getByRole('button', { name: '다른 메뉴 고르기' }))

    await user.type(screen.getByRole('textbox', { name: '어떤 메뉴를 찾을까요' }), '크리스마스 요리')
    await user.click(screen.getByRole('button', { name: '보내기' }))
    expect(await screen.findByText(/지금은 메뉴를 찾을 수 없어요/)).toBeInTheDocument()
    // 정리 화면에 다녀와도 앞의 대화는 그대로 남아 있다
    expect(screen.getByRole('link', { name: /새우회/ })).toBeInTheDocument()
  })

  it('레시피 화면에서 찜하면 홈의 찜한 레시피 목록에서 다시 볼 수 있고, 취소하면 빠진다', async () => {
    const saved = new Set<number>()
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/items', () => HttpResponse.json([])),
      http.get('/api/recipes/saved', () =>
        HttpResponse.json({ items: saved.has(7) ? [summary(7, '두부조림', 2)] : [], hasNext: false }),
      ),
      http.get('/api/recipes/7', () =>
        HttpResponse.json({
          id: 7, title: '두부조림', category: '반찬', source: 'PUBLIC_DB', attribution: null,
          ingredients: [], ingredientCount: 0, ownedCount: 0, steps: ['굽는다.', '조린다.'], sourceUrls: [], saved: saved.has(7),
        }),
      ),
      http.put('/api/recipes/7/saved', () => {
        saved.add(7)
        return new HttpResponse(null, { status: 204 })
      }),
      http.delete('/api/recipes/7/saved', () => {
        saved.delete(7)
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const user = userEvent.setup()
    const home = renderApp('/')

    await user.click(await screen.findByRole('button', { name: '찜한 레시피' }))
    expect(await screen.findByText(/아직 찜한 레시피가 없어요/)).toBeInTheDocument()
    home.unmount()

    const page = renderApp('/recipes/7')
    const heart = await within(page.container).findByRole('button', { name: '찜하기' })
    expect(heart).toHaveAttribute('aria-pressed', 'false')
    await user.click(heart)
    await waitFor(() => expect(saved.has(7)).toBe(true))
    expect(heart).toHaveAttribute('aria-pressed', 'true')
    page.unmount()

    const list = renderApp('/recipes/saved')
    const row = await within(list.container).findByRole('link', { name: /두부조림/ })
    expect(row).toHaveTextContent('재료 3개 중 2개 있어요')
    await user.click(row)
    const again = await within(list.container).findByRole('button', { name: '찜하기' })
    await waitFor(() => expect(again).toHaveAttribute('aria-pressed', 'true'))
    await user.click(again)
    await waitFor(() => expect(saved.has(7)).toBe(false))
  })

  it('레시피의 없는 재료를 장보기에 담고, 산 것을 체크해 두었다가 냉장고에 넣으면 목록에서 빠진다', async () => {
    let stored: unknown = null
    type Row = { id: number; name: string; amountText: string | null; recipeId: number | null; recipeTitle: string | null; status: 'TODO' | 'BOUGHT'; version: number }
    let rows: Row[] = []
    const checked: unknown[] = []
    const ingredient = (name: string, amountText: string, owned: boolean) => ({
      section: null, name, amountText, rawText: `${name} ${amountText}`, owned,
      inShoppingList: rows.some((r) => r.status === 'TODO' && r.name === name),
    })
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/items', () => HttpResponse.json([])),
      http.get('/api/recipes/9', () =>
        HttpResponse.json({
          id: 9, title: '계란감자국', category: '국', source: 'PUBLIC_DB', attribution: null,
          ingredients: [ingredient('감자', '1개', true), ingredient('계란', '2개', false), ingredient('대파', '1/3대', false)],
          ingredientCount: 3, ownedCount: 1, steps: ['끓인다.'], sourceUrls: [], saved: false,
        }),
      ),
      http.post('/api/recipes/9/cook', () => {
        const added: Row[] = [
          { id: 1, name: '계란', amountText: '2개', recipeId: 9, recipeTitle: '계란감자국', status: 'TODO', version: 0 },
          { id: 2, name: '대파', amountText: '1/3대', recipeId: 9, recipeTitle: '계란감자국', status: 'TODO', version: 0 },
        ]
        rows = added
        return HttpResponse.json({ added, alreadyInList: 0 })
      }),
      http.get('/api/shopping-items', () =>
        HttpResponse.json({ toBuy: rows.filter((r) => r.status === 'TODO'), bought: rows.filter((r) => r.status === 'BOUGHT') }),
      ),
      http.post('/api/shopping-items/store', async ({ request }) => {
        stored = await request.json()
        rows = rows.filter((r) => r.status !== 'BOUGHT')
        return HttpResponse.json({ items: [item({ id: 50, name: '계란', category: 'EGG', quantity: 2 })], added: { 50: 2 } })
      }),
      http.post('/api/shopping-items/:id/check', async ({ params, request }) => {
        checked.push(await request.json())
        rows = rows.map((r) => (r.id === Number(params.id) ? { ...r, status: 'BOUGHT', version: 1 } : r))
        return HttpResponse.json(rows.find((r) => r.id === Number(params.id)))
      }),
    )
    const user = userEvent.setup()
    const page = renderApp('/recipes/9')

    await user.click(await within(page.container).findByRole('button', { name: '없는 재료 2개 장보기에 담기' }))
    expect(await within(page.container).findByText('2개를 장보기 목록에 담았어요')).toBeInTheDocument()
    // 담은 재료는 "장보기"로 바뀌고, 더 담을 것이 없으면 버튼이 사라진다
    await waitFor(() => expect(within(page.container).getAllByText('장보기')).toHaveLength(2))
    expect(within(page.container).queryByRole('button', { name: /장보기에 담기/ })).not.toBeInTheDocument()

    await user.click(within(page.container).getByRole('link', { name: '장보기 목록 보기' }))
    const toBuy = await within(page.container).findByRole('region', { name: '살 것' })
    expect(within(toBuy).getAllByRole('link', { name: '계란감자국' })).toHaveLength(2)
    await user.click(within(toBuy).getByRole('checkbox', { name: '계란 샀음' }))

    const bought = await within(page.container).findByRole('region', { name: '산 것' })
    expect(within(bought).getByRole('checkbox', { name: '계란 샀음' })).toHaveAttribute('aria-checked', 'true')
    expect(checked).toEqual([{ version: 0 }])
    // 체크만으로는 냉장고에 넣지 않는다
    expect(stored).toBeNull()

    await user.click(within(bought).getByRole('button', { name: '산 것 1개 냉장고에 넣기' }))
    expect(await screen.findByRole('heading', { name: '냉장고에 1개 쏙 넣었어요' })).toBeInTheDocument()
    expect(stored).toEqual({ items: [{ id: 1, version: 1 }] })
    expect(rows.map((r) => r.name)).toEqual(['대파'])
  })

  it('오늘 메뉴 찾기 한도를 다 쓰면 질문을 받지 않고 레시피 이름으로 찾게 한다', async () => {
    let searched = false
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/items', () => HttpResponse.json([])),
      http.get('/api/menus/status', () => HttpResponse.json({ available: false, reason: 'DAILY_LIMIT' })),
      http.post('/api/menus/search', () => {
        searched = true
        return HttpResponse.json({ question: '', menus: [], links: [] })
      }),
    )
    const user = userEvent.setup()
    renderApp('/menus')

    expect(await screen.findByText(/오늘 메뉴 찾기 횟수를 다 썼어요/)).toBeInTheDocument()
    expect(screen.getByRole('textbox', { name: '어떤 메뉴를 찾을까요' })).toBeDisabled()
    expect(screen.getByRole('button', { name: '보내기' })).toBeDisabled()
    expect(screen.getByRole('button', { name: '집들이 음식' })).toBeDisabled()
    await user.click(screen.getByRole('button', { name: '집들이 음식' }))
    expect(searched).toBe(false)
    expect(screen.getByRole('link', { name: '레시피 이름으로 찾아보기' })).toHaveAttribute('href', '/recipes')
  })

  it('메뉴 추천 창을 닫았다 다시 열면 이전 대화가 지워진다', async () => {
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/items', () => HttpResponse.json([])),
      http.get('/api/menus/status', () => HttpResponse.json({ available: true, reason: null })),
      http.post('/api/menus/search', () =>
        HttpResponse.json({ question: '맥주 안주', menus: [{ name: '감바스', recipeId: 4 }], links: [] }),
      ),
    )
    const user = userEvent.setup()
    renderApp('/')

    await user.click(await screen.findByRole('button', { name: /메뉴 추천 받기/ }))
    await user.click(await screen.findByRole('button', { name: '맥주 안주' }))
    expect(await screen.findByRole('link', { name: /감바스/ })).toBeInTheDocument()

    await user.click(screen.getByRole('link', { name: '냉장고로 돌아가기' }))
    await user.click(await screen.findByRole('button', { name: /메뉴 추천 받기/ }))
    expect(await screen.findByText(/어떤 메뉴를 찾을까요\? 상황을 말해 주면/)).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: /감바스/ })).not.toBeInTheDocument()
  })

  it('냉장고 재료로 추천을 누르면 임박 재료를 쓰는 레시피를 이유와 함께 보여 주고, 메뉴 찾기가 닫힌 날에도 쓸 수 있다', async () => {
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/items', () => HttpResponse.json([])),
      http.get('/api/menus/status', () => HttpResponse.json({ available: false, reason: 'DAILY_LIMIT' })),
      http.get('/api/recommendations', () =>
        HttpResponse.json({
          items: [
            { recipeId: 12, title: '두부조림', reason: '두부를 오늘 먼저 써요', ingredientCount: 4, ownedCount: 3, expiring: ['두부'] },
            { recipeId: 13, title: '된장찌개', reason: '애호박도 같이 써요', ingredientCount: 6, ownedCount: 4, expiring: [] },
          ],
          expiring: ['두부'],
          source: 'AI',
        }),
      ),
    )
    const user = userEvent.setup()
    renderApp('/menus')

    const chip = await screen.findByRole('button', { name: '냉장고 재료로 추천' })
    await waitFor(() => expect(screen.getByRole('button', { name: '집들이 음식' })).toBeDisabled())
    expect(chip).toBeEnabled()
    await user.click(chip)

    expect(await screen.findByText('두부의 유통기한이 가까워요. 이 요리는 어때요?')).toBeInTheDocument()
    const list = screen.getByRole('list', { name: '추천 레시피' })
    const first = within(list).getByRole('link', { name: /두부조림/ })
    expect(first).toHaveAttribute('href', '/recipes/12')
    expect(first).toHaveTextContent('4개 중 3개 있어요')
    expect(first).toHaveTextContent('두부를 오늘 먼저 써요')
    expect(within(screen.getByRole('main', { name: '대화' })).getByText('냉장고 재료로 뭐 만들 수 있어?')).toBeInTheDocument()
  })

  it('냉장고를 열고 오늘 뭐 해먹지?를 누르면 바로 냉장고 재료로 한 번 추천한다', async () => {
    let calls = 0
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/items', () => HttpResponse.json([item()])),
      http.get('/api/menus/status', () => HttpResponse.json({ available: true, reason: null })),
      http.get('/api/recommendations', () => {
        calls++
        return HttpResponse.json({
          items: [{ recipeId: 12, title: '두부조림', reason: '두부를 오늘 먼저 써요', ingredientCount: 4, ownedCount: 3, expiring: ['두부'] }],
          expiring: ['두부'],
          source: 'AI',
        })
      }),
      http.get('/api/recipes/12', () =>
        HttpResponse.json({
          id: 12, title: '두부조림', category: '반찬', source: 'PUBLIC_DB', attribution: null,
          ingredients: [{ section: null, name: '두부', amountText: '1모', rawText: '두부 1모', owned: true }],
          ingredientCount: 1, ownedCount: 1, steps: ['조린다.'], sourceUrls: [], saved: false,
        }),
      ),
    )
    const user = userEvent.setup()
    renderApp('/')

    await user.click(await screen.findByRole('button', { name: '냉장고 열기' }))
    await user.click(await screen.findByRole('button', { name: /오늘 뭐 해먹지/ }))

    const list = await screen.findByRole('list', { name: '추천 레시피' })
    expect(within(list).getByRole('link', { name: /두부조림/ })).toHaveAttribute('href', '/recipes/12')
    expect(calls).toBe(1)

    // 레시피를 보고 뒤로 가면 냉장고가 아니라 나누던 대화로 돌아간다 (다시 추천하지 않는다)
    await user.click(within(list).getByRole('link', { name: /두부조림/ }))
    expect(await screen.findByRole('heading', { name: '두부조림' })).toBeInTheDocument()
    await user.click(screen.getByRole('link', { name: '대화로 돌아가기' }))
    expect(await screen.findByRole('list', { name: '추천 레시피' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: '오늘 뭐 해먹지?' })).toBeInTheDocument()
    expect(calls).toBe(1)
  })

  it('오늘 뭐 해먹지?에서 물으면 같은 대화 ID로 묻고, 먹었다는 제안은 버튼을 눌러야 재고에서 뺀다', async () => {
    const asked: { conversationId: string; message: string }[] = []
    let consumed: unknown = null
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/items', () => HttpResponse.json([item()])),
      http.post('/api/chat', async ({ request }) => {
        const body = (await request.json()) as { conversationId: string; message: string }
        asked.push(body)
        return HttpResponse.json(
          asked.length === 1
            ? { text: '계란이 6개 있어요. 모레까지 드세요.', actions: [], recipes: [], source: 'AI' }
            : { text: '아래 버튼을 누르면 2개를 뺄게요.', actions: [{ type: 'CONSUME', itemId: 7, version: 3, name: '계란', amount: 2, unit: 'PIECE' }], recipes: [], source: 'AI' },
        )
      }),
      http.post('/api/items/7/consume', async ({ request }) => {
        consumed = await request.json()
        return HttpResponse.json(item({ id: 7, version: 4 }))
      }),
    )
    const user = userEvent.setup()
    renderApp('/chat')

    await user.click(await screen.findByRole('button', { name: '계란 남았어?' }))
    expect(await screen.findByText('계란이 6개 있어요. 모레까지 드세요.')).toBeInTheDocument()

    await user.type(screen.getByRole('textbox', { name: '두부에게 물어보기' }), '계란 2개 먹었어')
    await user.click(screen.getByRole('button', { name: '보내기' }))
    const confirm = await screen.findByRole('button', { name: '계란 2개 먹은 걸로 하기' })
    expect(consumed).toBeNull()
    expect(asked[1].conversationId).toBe(asked[0].conversationId)
    expect(asked[1].message).toBe('계란 2개 먹었어')

    await user.click(confirm)
    expect(await screen.findByText('계란 2개 먹은 걸로 했어요')).toBeInTheDocument()
    expect(consumed).toEqual({ quantity: 2, version: 3 })
  })

  it('재료로 만들 수 있는 걸 물으면 찾은 레시피를 카드로 보여 주고, 레시피에서 뒤로 가면 그 대화로 돌아온다', async () => {
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/items', () => HttpResponse.json([item()])),
      http.post('/api/chat', () =>
        HttpResponse.json({
          text: '바나나우유를 만들 수 있어요.',
          actions: [],
          recipes: [{ recipeId: 31, title: '바나나우유', ingredientCount: 2, ownedCount: 1 }],
          source: 'AI',
        }),
      ),
      http.get('/api/recipes/31', () =>
        HttpResponse.json({
          id: 31, title: '바나나우유', category: '음료', source: 'PUBLIC_DB', attribution: null,
          ingredients: [{ section: null, name: '바나나', amountText: '1개', rawText: '바나나 1개', owned: false }],
          ingredientCount: 2, ownedCount: 1, steps: ['간다.'], sourceUrls: [], saved: false,
        }),
      ),
    )
    const user = userEvent.setup()
    renderApp('/chat')

    await user.type(await screen.findByRole('textbox', { name: '두부에게 물어보기' }), '바나나로 만들 수 있는 것')
    await user.click(screen.getByRole('button', { name: '보내기' }))
    const card = await screen.findByRole('link', { name: '바나나우유 (2개 중 1개 있어요)' })
    expect(card).toHaveAttribute('href', '/recipes/31')

    await user.click(card)
    expect(await screen.findByRole('heading', { name: '바나나우유' })).toBeInTheDocument()
    await user.click(screen.getByRole('link', { name: '대화로 돌아가기' }))
    expect(await screen.findByText('바나나우유를 만들 수 있어요.')).toBeInTheDocument()
  })

  it('우리 레시피에 없는 요리를 물으면 메뉴 추천에서 찾아보는 링크를 주고, 눌렀을 때만 검색한 뒤 대화로 돌아온다', async () => {
    const searched: unknown[] = []
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/items', () => HttpResponse.json([item()])),
      http.get('/api/menus/status', () => HttpResponse.json({ available: true, reason: null })),
      http.post('/api/chat', () =>
        HttpResponse.json({ text: '바나나가 들어간 레시피는 아직 없어요.', actions: [], recipes: [], menuQuery: '바나나 요리', source: 'AI' }),
      ),
      http.post('/api/menus/search', async ({ request }) => {
        searched.push(await request.json())
        return HttpResponse.json({ question: '바나나 요리', menus: [{ name: '바나나팬케이크', recipeId: null }], links: [] })
      }),
    )
    const user = userEvent.setup()
    renderApp('/chat')

    await user.type(await screen.findByRole('textbox', { name: '두부에게 물어보기' }), '바나나로 만들 수 있는 것')
    await user.click(screen.getByRole('button', { name: '보내기' }))
    const link = await screen.findByRole('link', { name: /메뉴 추천에서 “바나나 요리” 찾아보기/ })
    expect(searched).toEqual([])

    await user.click(link)
    expect(await screen.findByText('바나나팬케이크')).toBeInTheDocument()
    expect(searched).toEqual([{ question: '바나나 요리' }])

    await user.click(screen.getByRole('link', { name: '대화로 돌아가기' }))
    expect(await screen.findByText('바나나가 들어간 레시피는 아직 없어요.')).toBeInTheDocument()
    expect(searched).toHaveLength(1)
  })

  it('두부가 답하지 못하면 냉장고·식비 화면으로 안내하고, 창을 닫았다 열면 새 대화로 시작한다', async () => {
    const ids: string[] = []
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/items', () => HttpResponse.json([item()])),
      http.get('/api/recommendations', () => HttpResponse.json({ items: [], expiring: [], source: 'EMPTY_FRIDGE' })),
      http.post('/api/chat', async ({ request }) => {
        ids.push(((await request.json()) as { conversationId: string }).conversationId)
        return HttpResponse.json({ text: '지금은 답변할 수 없어요.', actions: [], recipes: [], source: 'FALLBACK' })
      }),
    )
    const user = userEvent.setup()
    renderApp('/chat')

    await user.click(await screen.findByRole('button', { name: '이번 달 식비 얼마야?' }))
    expect(await screen.findByText('지금은 답변할 수 없어요.')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '식비 보기' })).toHaveAttribute('href', '/spending')

    await user.click(screen.getByRole('link', { name: '냉장고로 돌아가기' }))
    await user.click(await screen.findByRole('button', { name: '냉장고 열기' }))
    await user.click(await screen.findByRole('button', { name: /오늘 뭐 해먹지/ }))
    await screen.findByRole('link', { name: '재료 담으러 가기' })
    expect(screen.queryByText('지금은 답변할 수 없어요.')).not.toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: '이번 달 식비 얼마야?' }))
    await screen.findByText('지금은 답변할 수 없어요.')
    expect(ids).toHaveLength(2)
    expect(ids[1]).not.toBe(ids[0])
    expect(ids[1]).toMatch(/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/)
  })

  it('오늘 냉장고 재료로 받은 추천은 홈에 보이고, 누르면 레시피로 간다', async () => {
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/items', () => HttpResponse.json([item()])),
      http.get('/api/recommendations/today', () =>
        HttpResponse.json({ items: [{ recipeId: 12, title: '애호박들깨볶음', reason: '애호박을 먼저 써요', ingredientCount: 9, ownedCount: 3, expiring: ['애호박'] }] }),
      ),
    )
    renderApp('/')

    const today = await screen.findByRole('region', { name: '오늘의 추천' })
    const link = within(today).getByRole('link', { name: /애호박들깨볶음/ })
    expect(link).toHaveAttribute('href', '/recipes/12')
    expect(link).toHaveAccessibleName('애호박들깨볶음 (9개 중 3개 있어요)')
  })

  it('냉장고가 비었으면 재료를 담으라고 안내한다', async () => {
    server.use(
      signedIn(),
      http.get('/api/me', () => HttpResponse.json(me())),
      http.get('/api/menus/status', () => HttpResponse.json({ available: true, reason: null })),
      http.get('/api/recommendations', () => HttpResponse.json({ items: [], expiring: [], source: 'EMPTY_FRIDGE' })),
    )
    const user = userEvent.setup()
    renderApp('/menus')

    await user.click(await screen.findByRole('button', { name: '냉장고 재료로 추천' }))
    expect(await screen.findByRole('link', { name: '재료 담으러 가기' })).toHaveAttribute('href', '/items/add')
  })
})
