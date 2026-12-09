import { useState, type FormEvent } from 'react'
import { Link, useSearchParams } from 'react-router'
import { useRecipes } from '../api/queries'
import type { RecipeSummary } from '../api/types'
import { SubPage } from '../components/Layout'
import { Button, ErrorText } from '../components/ui'

/** 레시피 찾기: 이름으로 찾고, 재료 중 몇 개가 냉장고에 있는지 함께 보여 준다 */
export default function RecipesPage() {
  const [params, setParams] = useSearchParams()
  const q = params.get('q') ?? ''
  const [input, setInput] = useState(q)
  const recipes = useRecipes(q)
  const items = recipes.data?.pages.flatMap((p) => p.items) ?? []

  function submit(e: FormEvent) {
    e.preventDefault()
    const next = input.trim()
    setParams(next ? { q: next } : {}, { replace: true })
  }

  return (
    <SubPage title="레시피">
      <form role="search" onSubmit={submit} className="flex gap-2">
        <input
          type="search"
          value={input}
          onChange={(e) => setInput(e.target.value)}
          placeholder="요리 이름 (예: 두부조림)"
          aria-label="레시피 이름"
          maxLength={50}
          className="h-12 min-w-0 flex-1 rounded-xl bg-white px-4 ring-1 ring-[#dcdcd8] focus:outline-none focus:ring-2 focus:ring-[#111111]"
        />
        <Button type="submit" className="h-12 shrink-0 px-5">
          찾기
        </Button>
      </form>

      {recipes.isPending && <p className="py-6 text-sm text-[#8a8a85]">불러오는 중…</p>}
      <ErrorText error={recipes.error} />
      {recipes.data && items.length === 0 && (
        <p className="py-10 text-center text-sm text-[#6b6b66]">{q ? `'${q}' 레시피가 없어요` : '아직 레시피가 없어요'}</p>
      )}

      <ul className="mt-3">
        {items.map((r) => (
          <RecipeRow key={r.id} recipe={r} />
        ))}
      </ul>
      {recipes.hasNextPage && (
        <Button variant="secondary" className="mt-4 w-full" disabled={recipes.isFetchingNextPage} onClick={() => recipes.fetchNextPage()}>
          더 보기
        </Button>
      )}
    </SubPage>
  )
}

export function RecipeRow({ recipe }: { recipe: RecipeSummary }) {
  const { ingredientCount: total, ownedCount: owned } = recipe
  return (
    <li>
      <Link to={`/recipes/${recipe.id}`} className="flex min-h-16 items-center gap-3 border-b border-[#eeeeeb] py-2">
        <span className="min-w-0 flex-1">
          <span className="block truncate font-semibold">{recipe.title}</span>
          <span className="block text-xs text-[#8a8a85]">
            {recipe.category && `${recipe.category} · `}재료 {total}개 중 {owned}개 있어요
          </span>
        </span>
        {/* 냉장고에 있는 재료 비율 */}
        <span className="h-1.5 w-14 shrink-0 rounded-full bg-[#eeeeeb]" aria-hidden="true">
          <span className="block h-1.5 rounded-full bg-[#111111]" style={{ width: `${total > 0 ? (owned / total) * 100 : 0}%` }} />
        </span>
      </Link>
    </li>
  )
}
