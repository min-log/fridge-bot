import { Link } from 'react-router'
import { useSavedRecipes } from '../api/queries'
import { SubPage } from '../components/Layout'
import { Button, ErrorText } from '../components/ui'
import { RecipeRow } from './RecipesPage'

/** 찜한 레시피 (설계 2.9): 같은 가구가 찜한 것을 최근 찜한 순서로. 재료 중 몇 개가 냉장고에 있는지 함께 */
export default function SavedRecipesPage() {
  const saved = useSavedRecipes()
  const items = saved.data?.pages.flatMap((p) => p.items) ?? []

  return (
    <SubPage title="찜한 레시피">
      {saved.isPending && <p className="py-6 text-sm text-[#8a8a85]">불러오는 중…</p>}
      <ErrorText error={saved.error} />
      {saved.data && items.length === 0 && (
        <div className="py-10 text-center">
          <p className="text-sm text-[#6b6b66]">아직 찜한 레시피가 없어요. 레시피 화면 위의 찜하기를 눌러 보세요.</p>
          <div className="mt-4 flex justify-center gap-2">
            <Link to="/menus" className="rounded-xl bg-[#111111] px-4 py-2.5 text-sm font-bold text-white">
              메뉴 추천 받기
            </Link>
            <Link to="/recipes" className="rounded-xl bg-white px-4 py-2.5 text-sm font-bold ring-1 ring-[#dcdcd8]">
              레시피 찾기
            </Link>
          </div>
        </div>
      )}
      <ul aria-label="찜한 레시피 목록">
        {items.map((r) => (
          <RecipeRow key={r.id} recipe={r} />
        ))}
      </ul>
      {saved.hasNextPage && (
        <Button variant="secondary" className="mt-4 w-full" disabled={saved.isFetchingNextPage} onClick={() => saved.fetchNextPage()}>
          더 보기
        </Button>
      )}
    </SubPage>
  )
}
