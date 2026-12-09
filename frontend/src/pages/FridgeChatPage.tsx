import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef, useState, type FormEvent } from 'react'
import { Link, useLocation, useNavigate } from 'react-router'
import { api } from '../api/client'
import { unitLabels } from '../api/labels'
import { keys } from '../api/queries'
import type { ChatAction, ChatAnswer, InventoryItem, RecommendationResult } from '../api/types'
import { backToChat } from '../chat/backLink'
import { TofuBubble, UserBubble } from '../chat/Bubbles'
import { FRIDGE_CHAT_KEY, newFridgeChat, resetFridgeChat, type FridgeChat, type FridgeMessage } from '../chat/fridgeChat'
import { RecommendAnswer } from '../chat/RecommendAnswer'
import { askMenus, resetMenuChat } from '../menus/menuChat'
import { errorMessage } from '../components/errors'
import { TopBar } from '../components/Layout'

const FROM_FRIDGE = '냉장고 재료로 추천'

const EXAMPLES = ['먼저 먹어야 할 거 있어?', '이번 달 식비 얼마야?', '계란 남았어?']

/**
 * 오늘 뭐 해먹지? (설계 2.5, 2.6): 냉장고 재료로 추천을 받고, 재고·유통기한·식비를 물어본다.
 * 두부는 도구로 우리 집 데이터를 확인해 답하고, "먹었어"에는 버튼(제안)만 준다. 눌러야 재고가 바뀐다
 */
export default function FridgeChatPage() {
  const queryClient = useQueryClient()
  const chat = useQuery({ queryKey: FRIDGE_CHAT_KEY, queryFn: newFridgeChat, initialData: newFridgeChat, staleTime: Infinity, gcTime: Infinity }).data
  const messages = chat.messages
  const [text, setText] = useState('')
  const bottom = useRef<HTMLDivElement>(null)
  const pending = messages.some((m) => m.role === 'tofu' && m.status === 'pending')

  useEffect(() => {
    bottom.current?.scrollIntoView?.({ block: 'end' })
  }, [messages.length, pending])

  const update = (fn: (prev: FridgeMessage[]) => FridgeMessage[]) =>
    queryClient.setQueryData<FridgeChat>(FRIDGE_CHAT_KEY, (prev) => {
      const base = prev ?? newFridgeChat()
      return { ...base, messages: fn(base.messages) }
    })
  const isPending = () => queryClient.getQueryData<FridgeChat>(FRIDGE_CHAT_KEY)?.messages.some((m) => m.role === 'tofu' && m.status === 'pending')

  /** 질문을 올리고 기다리는 말풍선을 둔 뒤, 답이 오면 바꾼다 */
  const send = (question: string, request: () => Promise<FridgeMessage>) => {
    if (isPending()) return
    const id = Date.now()
    update((prev) => [...prev, { id, role: 'user', text: question }, { id: id + 1, role: 'tofu', status: 'pending' }])
    request()
      .catch((error: unknown): FridgeMessage => ({ id: 0, role: 'tofu', status: 'error', text: errorMessage(error) }))
      .then((message) => update((prev) => prev.map((m) => (m.id === id + 1 ? { ...message, id: id + 1 } : m))))
  }

  const fromFridge = () =>
    send('냉장고 재료로 뭐 만들 수 있어?', () =>
      api<RecommendationResult>('GET', '/api/recommendations').then((result) => {
        void queryClient.invalidateQueries({ queryKey: keys.todayRecommendations })
        return { id: 0, role: 'tofu', status: 'recommend', result }
      }),
    )

  const ask = (question: string) => {
    const q = question.trim()
    if (q.length < 2 || isPending()) return
    setText('')
    send(q, () =>
      api<ChatAnswer>('POST', '/api/chat', { conversationId: chat.conversationId, message: q }).then((answer) => ({
        id: 0,
        role: 'tofu',
        status: 'answer',
        answer,
        done: [],
      })),
    )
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

  const markDone = (messageId: number, itemId: number) =>
    update((prev) => prev.map((m) => (m.id === messageId && m.role === 'tofu' && m.status === 'answer' ? { ...m, done: [...m.done, itemId] } : m)))

  const submit = (e: FormEvent) => {
    e.preventDefault()
    ask(text)
  }

  return (
    <div className="mx-auto flex h-dvh max-w-lg flex-col bg-[#f3f3f1]">
      <header className="shrink-0 px-4 pt-[max(4px,env(safe-area-inset-top))]">
        <TopBar title="오늘 뭐 해먹지?" onBack={() => resetFridgeChat(queryClient)} />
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
              disabled={pending}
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
              <p>냉장고 재료로 뭘 만들지 골라 드리고, 재료가 남았는지, 식비를 얼마 썼는지도 알려 드려요.</p>
            </TofuBubble>
          </li>
          {messages.map((m) => (
            <li key={m.id}>
              {m.role === 'user' ? <UserBubble text={m.text} /> : <TofuAnswer message={m} onDone={(itemId) => markDone(m.id, itemId)} />}
            </li>
          ))}
        </ol>
        <div ref={bottom} />
      </main>

      <footer className="shrink-0 border-t border-[#e6e6e3] bg-white px-4 pb-[max(12px,env(safe-area-inset-bottom))] pt-3">
        <form onSubmit={submit} className="flex gap-2">
          <label className="min-w-0 flex-1">
            <span className="sr-only">두부에게 물어보기</span>
            <input
              value={text}
              onChange={(e) => setText(e.target.value)}
              maxLength={200}
              placeholder="예: 우유 언제까지야?"
              className="h-12 w-full rounded-full bg-[#f4f4f2] px-5 outline-none focus:ring-2 focus:ring-[#111111]"
            />
          </label>
          <button
            type="submit"
            disabled={pending || text.trim().length < 2}
            className="h-12 shrink-0 rounded-full bg-[#111111] px-5 font-bold text-white disabled:opacity-40"
          >
            보내기
          </button>
        </form>
      </footer>
    </div>
  )
}

function TofuAnswer({ message, onDone }: { message: Exclude<FridgeMessage, { role: 'user' }>; onDone: (itemId: number) => void }) {
  const queryClient = useQueryClient()
  if (message.status === 'recommend') return <RecommendAnswer result={message.result} />
  if (message.status === 'pending') {
    return (
      <TofuBubble>
        <p role="status" className="text-[#6b6b66]">
          냉장고를 살펴보는 중이에요…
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
  const { answer, done } = message
  return (
    <TofuBubble>
      <p className="whitespace-pre-line">{answer.text}</p>
      {answer.source === 'FALLBACK' && (
        <span className="flex gap-4 text-sm font-semibold text-[#2b5fd9]">
          <Link to="/" className="underline">
            냉장고 보기
          </Link>
          <Link to="/spending" className="underline">
            식비 보기
          </Link>
        </span>
      )}
      {answer.recipes.length > 0 && (
        <ul aria-label="찾은 레시피" className="space-y-2">
          {answer.recipes.map((recipe) => (
            <li key={recipe.recipeId}>
              <Link
                to={`/recipes/${recipe.recipeId}`}
                state={backToChat('/chat')}
                aria-label={`${recipe.title} (${recipe.ingredientCount}개 중 ${recipe.ownedCount}개 있어요)`}
                className="flex items-center gap-3 rounded-xl bg-[#f4f4f2] p-3"
              >
                <span className="min-w-0 flex-1 truncate font-semibold">{recipe.title}</span>
                <span className="shrink-0 text-xs font-semibold text-[#8a8a85]">
                  {recipe.ingredientCount}개 중 {recipe.ownedCount}개 있어요 ›
                </span>
              </Link>
            </li>
          ))}
        </ul>
      )}
      {answer.menuQuery && answer.recipes.length === 0 && (
        <Link
          to="/menus"
          state={askMenus(answer.menuQuery)}
          onClick={() => resetMenuChat(queryClient)}
          className="block rounded-xl bg-[#f4f4f2] p-3 text-sm font-semibold text-[#2b5fd9]"
        >
          메뉴 추천에서 “{answer.menuQuery}” 찾아보기 ›
        </Link>
      )}
      {answer.actions.length > 0 && (
        <ul aria-label="제안" className="space-y-2">
          {answer.actions.map((action) => (
            <li key={action.itemId}>
              <ConsumeButton action={action} done={done.includes(action.itemId)} onDone={() => onDone(action.itemId)} />
            </li>
          ))}
        </ul>
      )}
    </TofuBubble>
  )
}

/** 두부의 제안을 사용자가 확정한다. 눌러야 재고에서 빠진다 */
function ConsumeButton({ action, done, onDone }: { action: ChatAction; done: boolean; onDone: () => void }) {
  const queryClient = useQueryClient()
  const consume = useMutation({
    mutationFn: () => api<InventoryItem>('POST', `/api/items/${action.itemId}/consume`, { quantity: action.amount, version: action.version }),
    onSuccess: onDone,
    onSettled: () => queryClient.invalidateQueries({ queryKey: keys.allItems }),
  })
  const label = `${action.name} ${action.amount}${unitLabels[action.unit]}`
  if (done) {
    return (
      <p role="status" className="rounded-xl bg-[#eef6ee] px-4 py-3 text-sm font-semibold text-[#2f6b3a]">
        {label} 먹은 걸로 했어요
      </p>
    )
  }
  return (
    <div className="space-y-1">
      <button
        type="button"
        onClick={() => consume.mutate()}
        disabled={consume.isPending}
        className="h-11 w-full rounded-xl bg-[#111111] px-4 text-sm font-bold text-white disabled:opacity-40"
      >
        {label} 먹은 걸로 하기
      </button>
      {consume.error && <p className="text-sm text-red-700">{errorMessage(consume.error)}</p>}
    </div>
  )
}
