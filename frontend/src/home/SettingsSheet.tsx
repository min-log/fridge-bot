import { useState } from 'react'
import { Link } from 'react-router'
import { useHousehold, useMe, useRegenerateInviteCode } from '../api/queries'
import { useAuth } from '../auth/useAuth'
import { Button, ErrorText } from '../components/ui'
import PushSetting from './PushSetting'
import Sheet from './Sheet'

function inviteLink(code: string) {
  return `${window.location.origin}/join?code=${encodeURIComponent(code)}`
}

/** 가족에게 초대 링크를 보낸다. 공유 창이 없는 기기에서는 복사한다 */
async function shareInvite(code: string, householdName: string): Promise<'shared' | 'copied' | 'failed'> {
  const url = inviteLink(code)
  try {
    if (navigator.share) {
      await navigator.share({ title: '냉큼 먹자', text: `${householdName} 냉장고를 같이 써요`, url })
      return 'shared'
    }
    await navigator.clipboard.writeText(url)
    return 'copied'
  } catch {
    return 'failed'
  }
}

const providerLabel = { GOOGLE: '구글', KAKAO: '카카오' } as const

export default function SettingsSheet({ onClose }: { onClose: () => void }) {
  const me = useMe()
  const household = useHousehold()
  const regenerate = useRegenerateInviteCode()
  const { logout } = useAuth()
  const [shareResult, setShareResult] = useState<'shared' | 'copied' | 'failed' | null>(null)
  const isOwner = me.data?.household?.role === 'OWNER'

  return (
    <Sheet title="설정" onClose={onClose} tone="gray">
      <div className="space-y-3">
        {me.data && (
          <section className="flex items-center gap-3.5 rounded-2xl bg-white p-4">
            <span className="flex size-12 items-center justify-center rounded-full bg-[#111111] text-lg font-extrabold text-white" aria-hidden="true">
              {me.data.nickname.slice(0, 1)}
            </span>
            <span>
              <span className="block font-bold">{me.data.nickname}</span>
              <span className="block text-xs text-[#8a8a85]">
                {providerLabel[me.data.provider]}로 로그인함{me.data.email && ` · ${me.data.email}`}
              </span>
            </span>
          </section>
        )}

        <section className="rounded-2xl bg-white p-4">
          <ErrorText error={household.error} />
          {household.data && (
            <>
              <p className="text-[13px] font-bold text-[#8a8a85]">가구</p>
              <p className="mt-1.5 text-[17px] font-bold">
                {household.data.name} · {household.data.members.length}명
              </p>
              <ul className="mt-2.5 flex flex-wrap gap-1.5">
                {household.data.members.map((m) => (
                  <li key={m.userId} className="rounded-full bg-[#f4f4f2] px-2.5 py-1.5 text-[13px]">
                    {m.nickname}
                    {m.role === 'OWNER' && ' (소유자)'}
                  </li>
                ))}
              </ul>
              <Button
                className="mt-3.5 w-full"
                onClick={async () => setShareResult(await shareInvite(household.data.inviteCode, household.data.name))}
              >
                가족 초대 링크 공유
              </Button>
              <p className="mt-2 text-center text-xs text-[#8a8a85]" role="status">
                {shareResult === 'copied'
                  ? '링크를 복사했어요'
                  : shareResult === 'failed'
                    ? `공유하지 못했어요. 초대 코드 ${household.data.inviteCode}를 알려 주세요`
                    : `${new Date(household.data.inviteCodeExpiresAt).toLocaleDateString('ko-KR')}까지 쓸 수 있어요 · 코드 ${household.data.inviteCode}`}
              </p>
              {isOwner && (
                <Button variant="secondary" className="mt-2 w-full" disabled={regenerate.isPending} onClick={() => regenerate.mutate(undefined)}>
                  새 초대 링크 만들기
                </Button>
              )}
              <ErrorText error={regenerate.error} />
            </>
          )}
        </section>

        <PushSetting />

        <nav aria-label="통계" className="overflow-hidden rounded-2xl bg-white">
          <Link to="/spending" className="flex min-h-[54px] items-center border-b border-[#f0f0ed] px-4 font-semibold">
            <span className="flex-1">식비 통계</span>
            <span aria-hidden="true" className="text-[#8a8a85]">›</span>
          </Link>
          <Link to="/stats" className="flex min-h-[54px] items-center border-b border-[#f0f0ed] px-4 font-semibold">
            <span className="flex-1">월별 추이</span>
            <span aria-hidden="true" className="text-[#8a8a85]">›</span>
          </Link>
          <Link to="/ai-usage" className="flex min-h-[54px] items-center px-4 font-semibold">
            <span className="flex-1">AI 사용량</span>
            <span aria-hidden="true" className="text-[#8a8a85]">›</span>
          </Link>
        </nav>

        <section className="overflow-hidden rounded-2xl bg-white">
          {['기본 보관 기간', '가구 나가기'].map((label) => (
            <div key={label} className="flex min-h-[54px] items-center border-b border-[#f0f0ed] px-4 last:border-b-0">
              <span className="flex-1">{label}</span>
              <span className="text-[13px] text-[#8a8a85]">준비 중</span>
            </div>
          ))}
        </section>

        <button type="button" className="min-h-[50px] w-full rounded-2xl bg-white font-semibold text-[#d93a3f]" onClick={() => logout()}>
          로그아웃
        </button>
      </div>
    </Sheet>
  )
}
