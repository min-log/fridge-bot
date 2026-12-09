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

/**
 * 모든 하위 화면의 맨 위 줄: 테두리·배경 없는 뒤로 가기 화살표와 제목.
 * 제목은 화면마다 같은 크기·굵기로 둔다. 다른 h1이 있는 화면은 titleAs="p"
 */
export function TopBar({
  title,
  back = { to: '/', label: '냉장고로 돌아가기' },
  onBack,
  action,
  titleAs: Title = 'h1',
}: {
  title: string
  back?: { to: string; label: string }
  onBack?: () => void
  action?: ReactNode
  titleAs?: 'h1' | 'p'
}) {
  return (
    <div className="flex items-center gap-1 py-3">
      <Link
        to={back.to}
        onClick={onBack}
        aria-label={back.label}
        className="-ml-2 flex size-10 shrink-0 items-center justify-center rounded-xl text-[#111111] active:bg-black/5"
      >
        <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
          <path d="M15 18l-6-6 6-6" />
        </svg>
      </Link>
      <Title className="min-w-0 flex-1 truncate text-lg font-bold text-[#111111]">{title}</Title>
      {action}
    </div>
  )
}

/** 냉장고 화면에서 들어가는 하위 화면: 뒤로 가기와 제목. action: 제목 줄 오른쪽에 둘 버튼 (예: 찜하기). back: 뒤로 가기가 갈 곳 (기본은 냉장고) */
export function SubPage({
  title,
  children,
  action,
  back,
}: {
  title: string
  children: ReactNode
  action?: ReactNode
  back?: { to: string; label: string }
}) {
  return (
    <div className="mx-auto min-h-dvh max-w-lg px-4 pb-10 pt-[max(4px,env(safe-area-inset-top))]">
      <header>
        <TopBar title={title} back={back} action={action} />
      </header>
      {children}
    </div>
  )
}
