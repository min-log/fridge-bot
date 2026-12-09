import { Link, useLocation } from 'react-router'
import type { RecommendationResult } from '../api/types'
import { backToChat } from './backLink'
import { TofuBubble } from './Bubbles'

/** 냉장고 재료로 고른 레시피: 이유와 가진 재료 수. 누르면 레시피 화면 */
export function RecommendAnswer({ result }: { result: RecommendationResult }) {
  const { pathname } = useLocation()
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
        <p>냉장고 재료로 만들 수 있는 레시피를 찾지 못했어요. 레시피 이름으로 찾아보세요.</p>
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
            <Link to={`/recipes/${item.recipeId}`} state={backToChat(pathname)} className="block rounded-xl bg-[#f4f4f2] p-3">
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
