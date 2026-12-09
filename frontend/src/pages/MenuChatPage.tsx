import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef, useState, type FormEvent, type ReactNode } from 'react'
import { Link, useNavigate } from 'react-router'
import { api } from '../api/client'
import { useResolveMenu } from '../api/queries'
import type { MenuCandidate, MenuSearchResult, SearchLink } from '../api/types'
import { ErrorText } from '../components/ui'
import { errorMessage } from '../components/errors'
import { TofuFace } from '../home/Tofu'

const EXAMPLES = ['집들이 음식', '크리스마스 요리', '초보도 간단한 요리', '맥주 안주']

type Message =
  | { id: number; role: 'user'; text: string }
  | { id: number; role: 'tofu'; status: 'pending' }
  | { id: number; role: 'tofu'; status: 'done'; result: MenuSearchResult }
  | { id: number; role: 'tofu'; status: 'error'; text: string }

/** 대화는 화면을 나갔다 와도(레시피를 보고 돌아와도) 남게 쿼리 캐시에 둔다. 새로 고치면 사라진다 */
const CHAT_KEY = ['menu-chat'] as const

/**
 * 질문으로 메뉴 찾기 (설계 2.8): 채팅처럼 묻고 두부가 메뉴를 답한다.
 * 메뉴를 누르면 우리 레시피로 가고, 없으면 AI가 정리한 뒤 간다. 정리하지 못하면 참고할 글을 보여 준다
 */
export default function MenuChatPage() {
  const queryClient = useQueryClient()
  const messages = useQuery({ queryKey: CHAT_KEY, queryFn: () => [] as Message[], staleTime: Infinity, gcTime: Infinity }).data ?? []
  const [text, setText] = useState('')
  const bottom = useRef<HTMLDivElement>(null)
  const pending = messages.some((m) => m.role === 'tofu' && m.status === 'pending')

  useEffect(() => {
    bottom.current?.scrollIntoView?.({ block: 'end' })
  }, [messages.length, pending])

  const update = (fn: (prev: Message[]) => Message[]) => queryClient.setQueryData<Message[]>(CHAT_KEY, (prev) => fn(prev ?? []))

  const ask = (question: string) => {
    const q = question.trim()
    if (q.length < 2 || pending) return
    setText('')
    const id = Date.now()
    update((prev) => [...prev, { id, role: 'user', text: q }, { id: id + 1, role: 'tofu', status: 'pending' }])
    const answer = (message: Message) => update((prev) => prev.map((m) => (m.id === id + 1 ? message : m)))
    api<MenuSearchResult>('POST', '/api/menus/search', { question: q })
      .then((result) => answer({ id: id + 1, role: 'tofu', status: 'done', result }))
      .catch((error: unknown) => answer({ id: id + 1, role: 'tofu', status: 'error', text: errorMessage(error) }))
  }
  const submit = (e: FormEvent) => {
    e.preventDefault()
    ask(text)
  }

  return (
    <div className="mx-auto flex h-dvh max-w-lg flex-col bg-[#f3f3f1]">
      <header className="shrink-0 px-4 pt-[max(12px,env(safe-area-inset-top))]">
        <div className="flex items-center gap-2 py-3">
          <Link to="/" aria-label="냉장고로 돌아가기" className="flex size-10 items-center justify-center rounded-xl bg-white ring-1 ring-[#dcdcd8]">
            <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
              <path d="M15 18l-6-6 6-6" />
            </svg>
          </Link>
          <h1 className="text-lg font-bold">메뉴 추천 받기</h1>
        </div>
        <div className="-mx-4 flex gap-2 overflow-x-auto px-4 pb-3" aria-label="예시 질문">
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
        <form onSubmit={submit} className="flex gap-2">
          <label className="min-w-0 flex-1">
            <span className="sr-only">어떤 메뉴를 찾을까요</span>
            <input
              value={text}
              onChange={(e) => setText(e.target.value)}
              maxLength={50}
              placeholder="예: 집들이 음식"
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
        <Links links={links} />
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

function MenuRow({ menu }: { menu: MenuCandidate }) {
  const navigate = useNavigate()
  const resolve = useResolveMenu()
  const open = () => {
    if (menu.recipeId !== null) return navigate(`/recipes/${menu.recipeId}`)
    resolve.mutate(menu.name, {
      onSuccess: (resolved) => {
        if (resolved.recipeId !== null) navigate(`/recipes/${resolved.recipeId}`)
      },
    })
  }
  const failed = resolve.data && resolve.data.recipeId === null
  return (
    <li className="rounded-xl bg-[#f4f4f2] p-3">
      <button type="button" onClick={open} disabled={resolve.isPending} className="flex w-full items-center gap-3 text-left">
        <span className="min-w-0 flex-1 truncate font-semibold">{menu.name}</span>
        <span className="shrink-0 text-xs font-semibold text-[#8a8a85]">
          {resolve.isPending ? '레시피 정리하는 중…' : menu.recipeId !== null ? '레시피 보기 ›' : 'AI가 정리해요 ›'}
        </span>
      </button>
      <ErrorText error={resolve.error} />
      {failed && (
        <div className="mt-2 space-y-1.5">
          <p className="text-sm text-[#6b6b66]">레시피를 정리하지 못했어요. 이 글들을 참고해 주세요.</p>
          <Links links={resolve.data.links} />
        </div>
      )}
    </li>
  )
}

function Links({ links }: { links: SearchLink[] }) {
  return (
    <ul aria-label="검색 결과" className="space-y-1.5">
      {links.map((link) => (
        <li key={link.url}>
          <a href={link.url} target="_blank" rel="noreferrer" className="block truncate text-sm font-semibold text-[#2b5fd9] underline">
            {link.title}
          </a>
        </li>
      ))}
    </ul>
  )
}
