import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef, useState, type FormEvent } from 'react'
import { Link, useLocation, useNavigate } from 'react-router'
import { api, ApiError } from '../api/client'
import { keys, menuStatusKey, useMenuStatus } from '../api/queries'
import type { MenuCandidate, MenuSearchResult, RecommendationResult } from '../api/types'
import { errorMessage } from '../components/errors'
import { TopBar } from '../components/Layout'
import { backToChat } from '../chat/backLink'
import { TofuBubble, UserBubble } from '../chat/Bubbles'
import { RecommendAnswer } from '../chat/RecommendAnswer'
import { CHAT_BACK_KEY, CHAT_KEY, menuStartFrom, resetMenuChat } from '../menus/menuChat'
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
  const location = useLocation()
  const navigate = useNavigate()
  const startQuestion = menuStartFrom(location.state)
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
    if (pending) return
    const id = Date.now()
    update((prev) => [...prev, { id, role: 'user', text: '냉장고 재료로 뭐 만들 수 있어?' }, { id: id + 1, role: 'tofu', status: 'pending' }])
    const answer = (message: Message) => update((prev) => prev.map((m) => (m.id === id + 1 ? message : m)))
    api<RecommendationResult>('GET', '/api/recommendations')
      .then((result) => {
        void queryClient.invalidateQueries({ queryKey: keys.todayRecommendations })
        answer({ id: id + 1, role: 'tofu', status: 'recommend', result })
      })
      .catch((error: unknown) => answer({ id: id + 1, role: 'tofu', status: 'error', text: errorMessage(error) }))
  }

  /** 물었으면 true. 입력칸은 부른 쪽에서 비운다 (들어오자마자 묻는 경우 effect 안에서 상태를 바꾸지 않게) */
  const ask = (question: string): boolean => {
    const q = question.trim()
    // 들어오자마자 묻는 경우 StrictMode에서 두 번 불려도 한 번만: 캐시로 확인한다
    const waiting = queryClient.getQueryData<Message[]>(CHAT_KEY)?.some((m) => m.role === 'tofu' && m.status === 'pending')
    if (q.length < 2 || busy || waiting) return false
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
    return true
  }
  // 냉장고 대화의 "메뉴 추천에서 찾아보기"로 들어오면 그 말로 바로 찾고, 닫으면 그 대화로 돌아간다 (한 번만: 상태를 지운다)
  const fromFridgeChat = useQuery({ queryKey: CHAT_BACK_KEY, queryFn: () => false, initialData: false, staleTime: Infinity, gcTime: Infinity }).data
  useEffect(() => {
    if (!startQuestion) return
    navigate('.', { replace: true, state: null })
    queryClient.setQueryData(CHAT_BACK_KEY, true)
    ask(startQuestion)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [startQuestion])

  const submit = (e: FormEvent) => {
    e.preventDefault()
    if (ask(text)) setText('')
  }

  return (
    <div className="mx-auto flex h-dvh max-w-lg flex-col bg-[#f3f3f1]">
      <header className="shrink-0 px-4 pt-[max(4px,env(safe-area-inset-top))]">
        <TopBar
          title="메뉴 추천 받기"
          back={fromFridgeChat ? { to: '/chat', label: '대화로 돌아가기' } : undefined}
          onBack={() => resetMenuChat(queryClient)}
        />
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
              onClick={() => ask(example) && setText('')}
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

/** 누르면 바로 다음 화면으로 간다. 우리 레시피가 없으면 그 화면에서 AI가 정리하는 동안 기다린다 */
function MenuRow({ menu }: { menu: MenuCandidate }) {
  const to = menu.recipeId !== null ? `/recipes/${menu.recipeId}` : `/menus/${encodeURIComponent(menu.name)}/recipe`
  return (
    <li>
      <Link to={to} state={backToChat('/menus')} className="flex w-full items-center gap-3 rounded-xl bg-[#f4f4f2] p-3 text-left">
        <span className="min-w-0 flex-1 truncate font-semibold">{menu.name}</span>
        <span className="shrink-0 text-xs font-semibold text-[#8a8a85]">{menu.recipeId !== null ? '레시피 보기 ›' : 'AI가 정리해요 ›'}</span>
      </Link>
    </li>
  )
}
