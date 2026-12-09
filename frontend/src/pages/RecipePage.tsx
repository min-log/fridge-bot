import { useNavigate, useParams } from 'react-router'
import { useRecipe, useReportRecipe, useToggleSaved } from '../api/queries'
import type { RecipeDetail, RecipeIngredient } from '../api/types'
import { SubPage } from '../components/Layout'
import { Button, ErrorText } from '../components/ui'

/** 레시피 보기: 재료마다 냉장고에 있는지, 조리 순서, 출처 */
export default function RecipePage() {
  const id = Number(useParams().id)
  const recipe = useRecipe(id)

  return (
    <SubPage title={recipe.data?.title ?? '레시피'} action={recipe.data && <SaveButton recipe={recipe.data} />}>
      {recipe.isPending && <p className="py-6 text-sm text-[#8a8a85]">불러오는 중…</p>}
      <ErrorText error={recipe.error} />
      {recipe.data && <RecipeBody recipe={recipe.data} />}
    </SubPage>
  )
}

/** 찜하기: 누르면 바로 하트가 바뀌고, 찜한 레시피 목록에 들어간다 */
function SaveButton({ recipe }: { recipe: RecipeDetail }) {
  const toggle = useToggleSaved(recipe.id)
  return (
    <button
      type="button"
      onClick={() => toggle.mutate(!recipe.saved)}
      aria-pressed={recipe.saved}
      aria-label="찜하기"
      className={`flex h-10 shrink-0 items-center gap-1.5 rounded-xl px-3 text-sm font-bold ring-1 ${
        recipe.saved ? 'bg-[#111111] text-white ring-[#111111]' : 'bg-white ring-[#dcdcd8]'
      }`}
    >
      <svg width="18" height="18" viewBox="0 0 24 24" fill={recipe.saved ? 'currentColor' : 'none'} stroke="currentColor" strokeWidth="2" strokeLinejoin="round" aria-hidden="true">
        <path d="M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z" />
      </svg>
      {recipe.saved ? '찜함' : '찜하기'}
    </button>
  )
}

function RecipeBody({ recipe }: { recipe: RecipeDetail }) {
  const sections = groupBySection(recipe.ingredients)
  const missing = recipe.ingredientCount - recipe.ownedCount
  return (
    <div>
      <section aria-label="재료" className="rounded-2xl bg-white p-4 ring-1 ring-[#eeeeeb]">
        <div className="flex items-baseline justify-between">
          <h2 className="text-[15px] font-bold">재료</h2>
          <p className="text-sm text-[#4a4a46]">
            {missing === 0 ? '재료가 다 있어요' : `${recipe.ingredientCount}개 중 ${recipe.ownedCount}개 있어요`}
          </p>
        </div>
        {sections.map(([section, ingredients]) => (
          <div key={section ?? ''} className="mt-3">
            {section && <h3 className="mb-1 text-[13px] font-bold text-[#8a8a85]">{section}</h3>}
            <ul>
              {ingredients.map((ingredient, i) => (
                <IngredientRow key={i} ingredient={ingredient} />
              ))}
            </ul>
          </div>
        ))}
      </section>

      <section aria-label="만드는 법" className="mt-6">
        <h2 className="mb-2 text-[15px] font-bold">만드는 법</h2>
        <ol className="space-y-3">
          {recipe.steps.map((step, i) => (
            <li key={i} className="flex gap-3">
              <span className="flex size-6 shrink-0 items-center justify-center rounded-full bg-[#111111] text-xs font-bold text-white" aria-hidden="true">
                {i + 1}
              </span>
              <span className="leading-relaxed">{step}</span>
            </li>
          ))}
        </ol>
      </section>

      {recipe.attribution && <p className="mt-8 text-xs text-[#8a8a85]">출처: {recipe.attribution}</p>}
      {recipe.source === 'GENERATED' && <Generated recipe={recipe} />}
    </div>
  )
}

/** AI가 검색 요약을 참고해 정리한 레시피: 참고한 글과 "별로였어요" (설계 2.8) */
function Generated({ recipe }: { recipe: RecipeDetail }) {
  const navigate = useNavigate()
  const report = useReportRecipe(recipe.id)
  return (
    <section aria-label="AI가 정리한 레시피" className="mt-8 space-y-3 rounded-2xl bg-[#f4f4f2] p-4">
      <p className="text-sm font-bold">AI가 정리한 레시피예요</p>
      <p className="text-xs leading-relaxed text-[#6b6b66]">검색 결과의 요약을 참고해 새로 썼어요. 양과 시간은 참고한 글과 다를 수 있어요.</p>
      {recipe.sourceUrls.length > 0 && (
        <ul aria-label="참고한 글" className="space-y-1">
          {recipe.sourceUrls.map((url) => (
            <li key={url}>
              <a href={url} target="_blank" rel="noreferrer" className="block truncate text-xs font-semibold underline">
                {hostOf(url)}
              </a>
            </li>
          ))}
        </ul>
      )}
      <Button
        variant="secondary"
        className="w-full"
        disabled={report.isPending}
        onClick={() => report.mutate(undefined, { onSuccess: () => navigate(-1) })}
      >
        별로였어요 (숨기기)
      </Button>
      <ErrorText error={report.error} />
    </section>
  )
}

const hostOf = (url: string) => {
  try {
    const { hostname, pathname } = new URL(url)
    return hostname + pathname
  } catch {
    return url
  }
}

function IngredientRow({ ingredient }: { ingredient: RecipeIngredient }) {
  if (!ingredient.name) {
    return <li className="py-1.5 text-sm text-[#6b6b66]">{ingredient.rawText}</li>
  }
  return (
    <li className="flex items-center gap-2 py-1.5">
      <span className="min-w-0 flex-1">
        <span className="font-semibold">{ingredient.name}</span>
        {ingredient.amountText && <span className="ml-1.5 text-sm text-[#6b6b66]">{ingredient.amountText}</span>}
      </span>
      {ingredient.owned ? (
        <span className="shrink-0 rounded-full bg-[#111111] px-2 py-0.5 text-xs font-semibold text-white">있음</span>
      ) : (
        <span className="shrink-0 rounded-full bg-[#f4f4f2] px-2 py-0.5 text-xs font-semibold text-[#8a8a85]">없음</span>
      )}
    </li>
  )
}

/** 원본 순서를 지키며 묶음(양념장, 고명 등)별로 나눈다 */
function groupBySection(ingredients: RecipeIngredient[]): [string | null, RecipeIngredient[]][] {
  const groups: [string | null, RecipeIngredient[]][] = []
  for (const ingredient of ingredients) {
    const last = groups.at(-1)
    if (last && last[0] === ingredient.section) last[1].push(ingredient)
    else groups.push([ingredient.section, [ingredient]])
  }
  return groups
}
