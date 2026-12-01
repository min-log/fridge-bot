import { useState } from 'react'
import { useHousehold, useMe, useRegenerateInviteCode } from '../api/queries'
import { useAuth } from '../auth/useAuth'
import { Button, ErrorText } from '../components/ui'

export default function HouseholdPage() {
  const me = useMe()
  const household = useHousehold()
  const regenerate = useRegenerateInviteCode()
  const { logout } = useAuth()
  const [copied, setCopied] = useState(false)
  const isOwner = me.data?.household?.role === 'OWNER'

  const copy = async (code: string) => {
    try {
      await navigator.clipboard.writeText(code)
      setCopied(true)
    } catch {
      setCopied(false)
    }
  }

  return (
    <div className="space-y-6">
      <ErrorText error={household.error} />
      {household.data && (
        <>
          <section className="rounded-xl bg-white p-4 ring-1 ring-slate-200">
            <h2 className="font-medium">구성원</h2>
            <ul className="mt-2 divide-y divide-slate-100">
              {household.data.members.map((m) => (
                <li key={m.userId} className="flex justify-between py-2 text-sm">
                  <span>{m.nickname}</span>
                  <span className="text-slate-500">{m.role === 'OWNER' ? '소유자' : '구성원'}</span>
                </li>
              ))}
            </ul>
          </section>

          <section className="space-y-3 rounded-xl bg-white p-4 ring-1 ring-slate-200">
            <h2 className="font-medium">가족 초대</h2>
            <p className="text-sm text-slate-600">함께 쓰고 싶은 사람에게 초대 코드를 알려 주세요.</p>
            <div className="flex items-center justify-between rounded-lg bg-slate-100 px-3 py-2">
              <code className="text-lg tracking-widest">{household.data.inviteCode}</code>
              <Button variant="secondary" onClick={() => copy(household.data.inviteCode)}>
                {copied ? '복사됨' : '복사'}
              </Button>
            </div>
            <p className="text-xs text-slate-500">
              {new Date(household.data.inviteCodeExpiresAt).toLocaleDateString('ko-KR')}까지 쓸 수 있어요.
            </p>
            {isOwner && (
              <Button variant="secondary" className="w-full" disabled={regenerate.isPending} onClick={() => regenerate.mutate(undefined)}>
                새 코드 받기
              </Button>
            )}
            <ErrorText error={regenerate.error} />
          </section>
        </>
      )}
      <Button variant="secondary" className="w-full" onClick={() => logout()}>
        로그아웃
      </Button>
    </div>
  )
}
