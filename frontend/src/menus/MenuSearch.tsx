import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router'
import { useMenuSearch, useResolveMenu } from '../api/queries'
import type { MenuCandidate, SearchLink } from '../api/types'
import { Button, ErrorText } from '../components/ui'

const EXAMPLES = ['집들이 음식', '크리스마스 요리', '초보도 간단한 요리', '맥주 안주']

/**
 * 질문으로 메뉴 찾기 (설계 2.8). 메뉴를 누르면 우리 레시피로 가고, 없으면 AI가 정리한 뒤 간다.
 * 정리하지 못하면 참고할 검색 결과 링크를 보여 준다
 */
export default function MenuSearch() {
  const [question, setQuestion] = useState('')
  const search = useMenuSearch()

  const ask = (text: string) => {
    const q = text.trim()
    if (q.length < 2 || search.isPending) return
    setQuestion(q)
    search.mutate(q)
  }
  const submit = (e: FormEvent) => {
    e.preventDefault()
    ask(question)
  }

  return (
    <div className="space-y-4">
      <form onSubmit={submit} className="flex gap-2">
        <label className="min-w-0 flex-1">
          <span className="sr-only">어떤 메뉴를 찾을까요</span>
          <input
            value={question}
            onChange={(e) => setQuestion(e.target.value)}
            maxLength={50}
            placeholder="예: 집들이 음식"
            className="h-12 w-full rounded-xl bg-[#f4f4f2] px-4 outline-none focus:ring-2 focus:ring-[#111111]"
          />
        </label>
        <Button type="submit" className="h-12 shrink-0 px-5" disabled={search.isPending || question.trim().length < 2}>
          찾기
        </Button>
      </form>
      <div className="flex flex-wrap gap-2">
        {EXAMPLES.map((example) => (
          <button
            key={example}
            type="button"
            onClick={() => ask(example)}
            disabled={search.isPending}
            className="rounded-full bg-white px-3 py-1.5 text-sm font-semibold ring-1 ring-[#dcdcd8] disabled:opacity-40"
          >
            {example}
          </button>
        ))}
      </div>

      {search.isPending && (
        <p role="status" className="py-4 text-center text-sm text-[#6b6b66]">
          두부가 메뉴를 찾고 있어요…
        </p>
      )}
      <ErrorText error={search.error} />
      {search.data && !search.isPending && (
        <Results key={search.data.question} menus={search.data.menus} links={search.data.links} />
      )}
    </div>
  )
}

function Results({ menus, links }: { menus: MenuCandidate[]; links: SearchLink[] }) {
  if (menus.length === 0) {
    return (
      <div className="space-y-2">
        <p className="text-sm text-[#6b6b66]">메뉴를 고르지 못했어요. 검색 결과를 참고해 주세요.</p>
        <Links links={links} />
      </div>
    )
  }
  return (
    <ul aria-label="찾은 메뉴" className="space-y-2">
      {menus.map((menu) => (
        <MenuRow key={menu.name} menu={menu} />
      ))}
    </ul>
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
          {resolve.isPending ? '레시피 정리하는 중…' : menu.recipeId !== null ? '레시피 보기' : 'AI가 레시피를 정리해요'}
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
    <ul aria-label="검색 결과" className="space-y-1">
      {links.map((link) => (
        <li key={link.url}>
          <a href={link.url} target="_blank" rel="noreferrer" className="block truncate text-sm font-semibold underline">
            {link.title}
          </a>
        </li>
      ))}
    </ul>
  )
}
