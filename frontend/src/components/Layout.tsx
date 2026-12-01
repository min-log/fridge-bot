import { NavLink, Outlet } from 'react-router'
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

  const tab = ({ isActive }: { isActive: boolean }) =>
    `flex-1 py-3 text-center text-sm font-medium ${isActive ? 'text-teal-700' : 'text-slate-500'}`

  return (
    <div className="mx-auto flex min-h-dvh max-w-lg flex-col">
      <header className="sticky top-0 z-10 border-b border-slate-200 bg-white/90 px-4 py-3 backdrop-blur">
        <h1 className="text-lg font-semibold">{me.data.household.name}</h1>
      </header>
      <main className="flex-1 px-4 pb-24 pt-4">
        <Outlet />
      </main>
      <nav className="fixed inset-x-0 bottom-0 border-t border-slate-200 bg-white pb-[env(safe-area-inset-bottom)]">
        <div className="mx-auto flex max-w-lg">
          <NavLink to="/" end className={tab}>
            재고
          </NavLink>
          <NavLink to="/items/new" className={tab}>
            등록
          </NavLink>
          <NavLink to="/household" className={tab}>
            가구
          </NavLink>
        </div>
      </nav>
    </div>
  )
}
