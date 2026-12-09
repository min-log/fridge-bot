import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef, useState, type FormEvent, type ReactNode } from 'react'
import { Link, useLocation, useNavigate } from 'react-router'
import { api, ApiError } from '../api/client'
import { menuStatusKey, useMenuStatus } from '../api/queries'
import type { MenuCandidate, MenuSearchResult, RecommendationResult } from '../api/types'
import { errorMessage } from '../components/errors'
import { TofuFace } from '../home/Tofu'
import { CHAT_KEY, resetMenuChat } from '../menus/menuChat'
import { SearchLinks } from '../menus/SearchLinks'

const EXAMPLES = ['집들이 음식', '크리스마스 요리', '초보도 간단한 요리', '맥주 안주']

/** 냉장고 재료로 추천 받기 (설계 2.6). 네이버 검색을 쓰지 않아 메뉴 찾기가 닫힌 날에도 쓴다 */
const FROM_FRIDGE = '냉장고 재료로 추천'

type Message =
  | { id: number; role: 'user'; text: string }
  | { id: number; role: 'tofu'; status: 'pending' }
  | { id: number; role: 'tofu'; status: 'done'; result: MenuSearchResult }
  | { id: number; role: 'tofu'; status: 'recommend'; result: RecommendationResult }
  | { id: number; role: 'tofu'; status: 'error'; text: string }

/**
 * 질문으로 메뉴 찾기 (설계 2.8): 채팅처럼 묻고 두부가 메뉴를 답한다.
 * 메뉴를 누르면 우리 레시피로 가고, 없으면 정리 화면으로 가서 AI가 정리하는 동안 기다린다.
 * "냉장고 재료로 추천"은 유통기한이 가까운 재료를 먼저 쓰는 레시피를 고른다 (설계 2.6)
 */
export default function MenuChatPage() {
  const queryClient = useQueryClient()
  // initialData라 처음 열 때 queryFn이 돌지 않는다: 들어오자마자 넣은 말을 빈 목록으로 덮지 않게
  const messages = useQuery({ queryKey: CHAT_KEY, queryFn: () => [] as Message[], initialData: [] as Message[], staleTime: Infinity, gcTime: Infinity }).data
  const [text, setText] = useState('')
  const bottom = useRef<HTMLDivElement>(null)
  const pending = messages.some((m) => m.role === 'tofu' && m.status === 'pending')
  const status = useMenuStatus().data
  const closed = status !== undefined && !status.available
  const busy = pending || closed

  useEffect(() => {
    bottom.current?.scrollIntoView?.({ block: 'end' })
  }, [messages.length, pending])

  const update = (fn: (prev: Message[]) => Message[]) => queryClient.setQueryData<Message[]>(CHAT_KEY, (prev) => fn(prev ?? []))

  const fromFridge = () => {
    if (queryClient.getQueryData<Message[]>(CHAT_KEY)?.some((m) => m.role === 'tofu' && m.status === 'pending')) return
    const id = Date.now()
    update((prev) => [...prev, { id, role: 'user', text: '냉장고 재료로 뭐 만들 수 있어?' }, { id: id + 1, role: 'tofu', status: 'pending' }])
    const answer = (message: Message) => update((prev) => prev.map((m) => (m.id === id + 1 ? message : m)))
    api<RecommendationResult>('GET', '/api/recommendations')
      .then((result) => answer({ id: id + 1, role: 'tofu', status: 'recommend', result }))
      .catch((error: unknown) => answer({ id: id + 1, role: 'tofu', status: 'error', text: errorMessage(error) }))
  }

  // 홈의 "오늘 뭐 해먹지?"로 들어오면 바로 냉장고 재료로 추천한다 (한 번만: 상태를 지운다)
  const location = useLocation()
  const navigate = useNavigate()
  const startFromFridge = (location.state as { start?: string } | null)?.start === 'fridge'
  useEffect(() => {
    if (!startFromFridge) return
    navigate('.', { replace: true, state: null })
    fromFridge()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [startFromFridge])

  const ask = (question: string) => {
    const q = question.trim()
    if (q.length < 2 || busy) return
    setText('')
    const id = Date.now()
    update((prev) => [...prev, { id, role: 'user', text: q }, { id: id + 1, role: 'tofu', status: 'pending' }])
    const answer = (message: Message) => update((prev) => prev.map((m) => (m.id === id + 1 ? message : m)))
    api<MenuSearchResult>('POST', '/api/menus/search', { question: q })
      .then((result) => answer({ id: id + 1, role: 'tofu', status: 'done', result }))
      .catch((error: unknown) => {
        answer({ id: id + 1, role: 'tofu', status: 'error', text: errorMessage(error) })
        // 한도에 막혔으면 화면을 닫힌 상태로 바꾼다
        if (error instanceof ApiError && error.code === 'MENU_SEARCH_DAILY_LIMIT') void queryClient.invalidateQueries({ queryKey: menuStatusKey })
      })
  }
  const submit = (e: FormEvent) => {
    e.preventDefault()
    ask(text)
  }

  return (
    <div className="mx-auto flex h-dvh max-w-lg flex-col bg-[#f3f3f1]">
      <header className="shrink-0 px-4 pt-[max(12px,env(safe-area-inset-top))]">
        <div className="flex items-center gap-2 py-3">
          <Link to="/" onClick={() => resetMenuChat(queryClient)} aria-label="냉장고로 돌아가기" className="flex size-10 items-center justify-center rounded-xl bg-white ring-1 ring-[#dcdcd8]">
            <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
              <path d="M15 18l-6-6 6-6" />
            </svg>
          </Link>
          <h1 className="text-lg font-bold">메뉴 추천 받기</h1>
        </div>
        <div className="-mx-4 flex gap-2 overflow-x-auto px-4 pb-3" aria-label="예시 질문">
          <button
            type="button"
            onClick={fromFridge}
            disabled={pending}
            className="shrink-0 rounded-full bg-[#111111] px-3.5 py-2 text-sm font-semibold text-white disabled:opacity-40"
          >
            {FROM_FRIDGE}
          </button>
          {EXAMPLES.map((example) => (
            <button
              key={example}
              type="button"
              onClick={() => ask(example)}
              disabled={busy}
              className="shrink-0 rounded-full bg-white px-3.5 py-2 text-sm font-semibold ring-1 ring-[#dcdcd8] disabled:opacity-40"
            >
              {example}
            </button>
          ))}
        </div>
      </header>

      <main className="min-h-0 flex-1 overflow-y-auto px-4 py-2" aria-label="대화">
        <ol className="space-y-4">
          <li>
            <TofuBubble>
              <p>어떤 메뉴를 찾을까요? 상황을 말해 주면 메뉴를 골라 드릴게요.</p>
            </TofuBubble>
          </li>
          {messages.map((m) => (
            <li key={m.id}>{m.role === 'user' ? <UserBubble text={m.text} /> : <TofuAnswer message={m} />}</li>
          ))}
        </ol>
        <div ref={bottom} />
      </main>

      <footer className="shrink-0 space-y-2 border-t border-[#e6e6e3] bg-white px-4 pb-[max(12px,env(safe-area-inset-bottom))] pt-3">
        {closed && (
          <p role="status" className="rounded-xl bg-[#f4f4f2] px-4 py-3 text-sm leading-relaxed text-[#4a4a46]">
            {status.reason === 'DAILY_LIMIT'
              ? '오늘 메뉴 찾기 횟수를 다 썼어요. 내일 다시 열려요. 그동안은 레시피 이름으로 찾아 주세요.'
              : '지금은 메뉴 찾기를 쓸 수 없어요. 레시피 이름으로 찾아 주세요.'}
          </p>
        )}
        <form onSubmit={submit} className="flex gap-2">
          <label className="min-w-0 flex-1">
            <span className="sr-only">어떤 메뉴를 찾을까요</span>
            <input
              value={text}
              onChange={(e) => setText(e.target.value)}
              maxLength={50}
              disabled={closed}
              placeholder="예: 집들이 음식"
              className="h-12 w-full rounded-full bg-[#f4f4f2] px-5 outline-none focus:ring-2 focus:ring-[#111111]"
            />
          </label>
          <button
            type="submit"
            disabled={busy || text.trim().length < 2}
            className="h-12 shrink-0 rounded-full bg-[#111111] px-5 font-bold text-white disabled:opacity-40"
          >
            보내기
          </button>
        </form>
        <Link to="/recipes" className="flex h-10 items-center justify-center text-sm font-semibold text-[#4a4a46] underline">
          레시피 이름으로 찾아보기
        </Link>
      </footer>
    </div>
  )
}

function UserBubble({ text }: { text: string }) {
  return (
    <div className="flex justify-end">
      <p className="max-w-[80%] rounded-2xl rounded-br-md bg-[#111111] px-4 py-2.5 text-white">{text}</p>
    </div>
  )
}

function TofuBubble({ children, label }: { children: ReactNode; label?: string }) {
  return (
    <div className="flex items-start gap-2">
      <span className="shrink-0" aria-hidden="true">
        <TofuFace size={32} />
      </span>
      <div className="min-w-0 max-w-[85%] space-y-3 rounded-2xl rounded-tl-md bg-white px-4 py-3 ring-1 ring-[#eeeeeb]" aria-label={label}>
        {children}
      </div>
    </div>
  )
}

function TofuAnswer({ message }: { message: Exclude<Message, { role: 'user' }> }) {
  if (message.status === 'recommend') return <RecommendAnswer result={message.result} />
  if (message.status === 'pending') {
    return (
      <TofuBubble>
        <p role="status" className="text-[#6b6b66]">
          메뉴를 찾고 있어요…
        </p>
      </TofuBubble>
    )
  }
  if (message.status === 'error') {
    return (
      <TofuBubble>
        <p className="text-red-700">{message.text}</p>
      </TofuBubble>
    )
  }
  const { menus, links } = message.result
  if (menus.length === 0) {
    return (
      <TofuBubble>
        <p>메뉴를 딱 고르지 못했어요. 이 글들을 참고해 보세요.</p>
        <SearchLinks links={links} />
      </TofuBubble>
    )
  }
  return (
    <TofuBubble>
      <p>이런 메뉴는 어때요? 누르면 레시피를 보여 드릴게요.</p>
      <ul aria-label="찾은 메뉴" className="space-y-2">
        {menus.map((menu) => (
          <MenuRow key={menu.name} menu={menu} />
        ))}
      </ul>
    </TofuBubble>
  )
}

/** 냉장고 재료로 고른 레시피: 이유와 가진 재료 수. 누르면 레시피 화면 */
function RecommendAnswer({ result }: { result: RecommendationResult }) {
  if (result.source === 'EMPTY_FRIDGE') {
    return (
      <TofuBubble>
        <p>냉장고가 비어 있어요. 재료를 담으면 그걸로 만들 수 있는 요리를 골라 드릴게요.</p>
        <Link to="/items/add" className="inline-block text-sm font-semibold text-[#2b5fd9] underline">
          재료 담으러 가기
        </Link>
      </TofuBubble>
    )
  }
  if (result.items.length === 0) {
    return (
      <TofuBubble>
        <p>냉장고 재료로 만들 수 있는 레시피를 찾지 못했어요. 위의 예시나 질문으로 찾아보세요.</p>
      </TofuBubble>
    )
  }
  const soon = result.expiring.slice(0, 2).join(', ')
  return (
    <TofuBubble>
      <p>{result.expiring.length > 0 ? `${soon}${result.expiring.length > 2 ? ' 등' : ''}의 유통기한이 가까워요. 이 요리는 어때요?` : '냉장고 재료로 이런 요리를 만들 수 있어요.'}</p>
      <ul aria-label="추천 레시피" className="space-y-2">
        {result.items.map((item) => (
          <li key={item.recipeId}>
            <Link to={`/recipes/${item.recipeId}`} className="block rounded-xl bg-[#f4f4f2] p-3">
              <span className="flex items-center gap-3">
                <span className="min-w-0 flex-1 truncate font-semibold">{item.title}</span>
                <span className="shrink-0 text-xs font-semibold text-[#8a8a85]">
                  {item.ingredientCount}개 중 {item.ownedCount}개 있어요 ›
                </span>
              </span>
              <span className="mt-1 block text-sm leading-snug text-[#4a4a46]">{item.reason}</span>
            </Link>
          </li>
        ))}
      </ul>
    </TofuBubble>
  )
}

/** 누르면 바로 다음 화면으로 간다. 우리 레시피가 없으면 그 화면에서 AI가 정리하는 동안 기다린다 */
function MenuRow({ menu }: { menu: MenuCandidate }) {
  const to = menu.recipeId !== null ? `/recipes/${menu.recipeId}` : `/menus/${encodeURIComponent(menu.name)}/recipe`
  return (
    <li>
      <Link to={to} className="flex w-full items-center gap-3 rounded-xl bg-[#f4f4f2] p-3 text-left">
        <span className="min-w-0 flex-1 truncate font-semibold">{menu.name}</span>
        <span className="shrink-0 text-xs font-semibold text-[#8a8a85]">{menu.recipeId !== null ? '레시피 보기 ›' : 'AI가 정리해요 ›'}</span>
      </Link>
    </li>
  )
}
