import { useParams } from 'react-router'
import { useRecipe } from '../api/queries'
import type { RecipeDetail, RecipeIngredient } from '../api/types'
import { SubPage } from '../components/Layout'
import { ErrorText } from '../components/ui'

/** 레시피 보기: 재료마다 냉장고에 있는지, 조리 순서, 출처 */
export default function RecipePage() {
  const id = Number(useParams().id)
  const recipe = useRecipe(id)

  return (
    <SubPage title={recipe.data?.title ?? '레시피'}>
      {recipe.isPending && <p className="py-6 text-sm text-[#8a8a85]">불러오는 중…</p>}
      <ErrorText error={recipe.error} />
      {recipe.data && <RecipeBody recipe={recipe.data} />}
    </SubPage>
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
    </div>
  )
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
