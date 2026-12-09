import { useEffect } from 'react'
import { useNavigate, useParams } from 'react-router'
import { useMenuRecipe } from '../api/queries'
import { backToChat } from '../chat/backLink'
import { SubPage } from '../components/Layout'
import { TimedProgress } from '../components/TimedProgress'
import { Button, ErrorText } from '../components/ui'
import Tofu from '../home/Tofu'
import { SearchLinks } from '../menus/SearchLinks'

/** AI가 레시피 하나를 정리하는 데 보통 걸리는 시간(초). 로컬 qwen2.5:7b 기준 어림 */
const TYPICAL_SECONDS = 30

const BACK_TO_CHAT = { to: '/menus', label: '대화로 돌아가기' }

/**
 * 메뉴를 누르면 바로 이 화면으로 와서 레시피를 정리하는 동안 기다린다.
 * 대화 화면에 머물면 정리 중인지 모르고 다른 것을 누르기 쉬워서다. 다 되면 레시피 화면으로 바꾼다
 */
export default function MenuRecipePage() {
  const { name = '' } = useParams()
  const navigate = useNavigate()
  const resolved = useMenuRecipe(name)
  const recipeId = resolved.data?.recipeId ?? null

  useEffect(() => {
    if (recipeId !== null) navigate(`/recipes/${recipeId}`, { replace: true, state: backToChat('/menus') })
  }, [recipeId, navigate])

  return (
    <SubPage title={name} back={BACK_TO_CHAT}>
      {resolved.isPending || recipeId !== null ? (
        <div className="flex flex-col items-center py-10 text-center" role="status">
          <Tofu size={120} />
          <p className="mt-4 text-lg font-bold">두부가 레시피를 정리하고 있어요</p>
          <TimedProgress
            startedAt={resolved.startedAt}
            typicalSeconds={TYPICAL_SECONDS}
            label="레시피 정리 중"
            doing="정리하는 중"
            typicalHint="보통 30초쯤 걸려요"
          />
          <p className="mt-3 text-sm text-[#6b6b66]">블로그 글을 모아 따라 하기 쉽게 정리하고 있어요.</p>
        </div>
      ) : (
        <div className="space-y-4 py-6">
          {resolved.isError ? (
            <ErrorText error={resolved.error} />
          ) : (
            <>
              <p className="font-semibold">레시피를 정리하지 못했어요. 이 글들을 참고해 주세요.</p>
              <SearchLinks links={resolved.data.links} />
            </>
          )}
          <Button type="button" onClick={() => navigate('/menus')}>
            다른 메뉴 고르기
          </Button>
        </div>
      )}
    </SubPage>
  )
}
