import { Link, Outlet } from 'react-router'
import type { ReactNode } from 'react'
import { useMe } from '../api/queries'
import HouseholdSetup from './HouseholdSetup'
import { ErrorText, FullScreenMessage } from './ui'

export default function Layout() {
  const me = useMe()

  if (me.isPending) return <FullScreenMessage text="불러오는 중…" />
  if (me.isError)
    return (
      <div className="p-4">
        <ErrorText error={me.error} />
      </div>
    )

  // 가구가 없으면 다른 화면 대신 가구 만들기·참여부터 (재고는 가구 단위, ADR 0006)
  if (!me.data.household) return <HouseholdSetup nickname={me.data.nickname} />

  return <Outlet />
}

/** 냉장고 화면에서 들어가는 하위 화면: 뒤로 가기와 제목 */
/** action: 제목 줄 오른쪽에 둘 버튼 (예: 찜하기). back: 뒤로 가기가 갈 곳 (기본은 냉장고) */
export function SubPage({
  title,
  children,
  action,
  back = { to: '/', label: '냉장고로 돌아가기' },
}: {
  title: string
  children: ReactNode
  action?: ReactNode
  back?: { to: string; label: string }
}) {
  return (
    <div className="mx-auto min-h-dvh max-w-lg px-4 pb-10">
      <header className="flex items-center gap-2 py-4">
        <Link to={back.to} aria-label={back.label} className="flex size-10 items-center justify-center rounded-xl bg-white ring-1 ring-[#dcdcd8]">
          <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            <path d="M15 18l-6-6 6-6" />
          </svg>
        </Link>
        <h1 className="min-w-0 flex-1 truncate text-lg font-bold">{title}</h1>
        {action}
      </header>
      {children}
    </div>
  )
}
