import { useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router'
import { useAddShoppingItem, useDeleteShoppingItem, useShoppingList, useStoreBought, useToggleBought } from '../api/queries'
import type { ShoppingItem } from '../api/types'
import { SubPage } from '../components/Layout'
import { Button, ErrorText } from '../components/ui'

/**
 * 장보기 목록 (설계 2.9): 레시피에서 담거나 직접 적는다.
 * 산 것을 체크해 두었다가 "냉장고에 넣기"로 확정하면 냉장고에 들어가고 목록에서 빠진다 (ADR 0026)
 */
export default function ShoppingPage() {
  const list = useShoppingList()
  const toggle = useToggleBought()
  const remove = useDeleteShoppingItem()

  return (
    <SubPage title="장보기 목록">
      <AddForm />
      {list.isPending && <p className="py-6 text-sm text-[#8a8a85]">불러오는 중…</p>}
      <ErrorText error={list.error ?? toggle.error ?? remove.error} />
      {list.data && (
        <>
          <section aria-label="살 것" className="mt-5">
            <h2 className="mb-2 text-[15px] font-bold">살 것 {list.data.toBuy.length > 0 && list.data.toBuy.length}</h2>
            {list.data.toBuy.length === 0 ? (
              <p className="rounded-2xl bg-white p-4 text-sm leading-relaxed text-[#6b6b66] ring-1 ring-[#eeeeeb]">
                살 것이 없어요. 레시피 화면에서 없는 재료를 담거나 위에 직접 적어 주세요.
              </p>
            ) : (
              <ul className="divide-y divide-[#f0f0ed] rounded-2xl bg-white px-4 ring-1 ring-[#eeeeeb]">
                {list.data.toBuy.map((item) => (
                  <Row key={item.id} item={item} busy={toggle.isPending || remove.isPending} onToggle={() => toggle.mutate({ item, bought: true })} onDelete={() => remove.mutate(item)} />
                ))}
              </ul>
            )}
          </section>

          {list.data.bought.length > 0 && (
            <section aria-label="산 것" className="mt-6">
              <h2 className="mb-2 text-[15px] font-bold">산 것 {list.data.bought.length}</h2>
              <ul className="divide-y divide-[#f0f0ed] rounded-2xl bg-white px-4 ring-1 ring-[#eeeeeb]">
                {list.data.bought.map((item) => (
                  <Row key={item.id} item={item} busy={toggle.isPending || remove.isPending} onToggle={() => toggle.mutate({ item, bought: false })} onDelete={() => remove.mutate(item)} />
                ))}
              </ul>
              <StoreBought items={list.data.bought} />
            </section>
          )}
        </>
      )}
    </SubPage>
  )
}

/** 산 것을 한 번에 냉장고에 넣고, 영수증처럼 넣은 재료 화면에서 보관 위치·양·유통기한을 고친다 */
function StoreBought({ items }: { items: ShoppingItem[] }) {
  const navigate = useNavigate()
  const store = useStoreBought()
  return (
    <div className="mt-3 space-y-2">
      <Button
        type="button"
        className="w-full"
        disabled={store.isPending}
        onClick={() =>
          store.mutate(items, {
            onSuccess: (stored) => navigate('/items/added', { state: { items: stored.items, added: stored.added } }),
          })
        }
      >
        {store.isPending ? '넣는 중…' : `산 것 ${items.length}개 냉장고에 넣기`}
      </Button>
      <ErrorText error={store.error} />
      <p className="text-center text-xs text-[#8a8a85]">넣은 뒤에 보관 위치·양·유통기한을 고칠 수 있어요.</p>
    </div>
  )
}

function AddForm() {
  const add = useAddShoppingItem()
  const [name, setName] = useState('')
  const submit = (e: FormEvent) => {
    e.preventDefault()
    const value = name.trim()
    if (!value) return
    add.mutate(value, { onSuccess: () => setName('') })
  }
  return (
    <form onSubmit={submit} className="space-y-1">
      <div className="flex gap-2">
        <label className="min-w-0 flex-1">
          <span className="sr-only">살 재료</span>
          <input
            value={name}
            onChange={(e) => setName(e.target.value)}
            maxLength={100}
            placeholder="예: 우유"
            className="h-12 w-full rounded-xl bg-white px-4 outline-none ring-1 ring-[#dcdcd8] focus:ring-2 focus:ring-[#111111]"
          />
        </label>
        <Button type="submit" className="shrink-0 px-5" disabled={add.isPending || name.trim() === ''}>
          담기
        </Button>
      </div>
      <ErrorText error={add.error} />
    </form>
  )
}

function Row({ item, busy, onToggle, onDelete }: { item: ShoppingItem; busy: boolean; onToggle: () => void; onDelete: () => void }) {
  const bought = item.status === 'BOUGHT'
  return (
    <li className="flex items-center gap-3 py-3">
      <button
        type="button"
        role="checkbox"
        aria-checked={bought}
        aria-label={`${item.name} 샀음`}
        disabled={busy}
        onClick={onToggle}
        className={`flex size-6 shrink-0 items-center justify-center rounded-md ring-1 ${bought ? 'bg-[#111111] text-white ring-[#111111]' : 'bg-white ring-[#c9c9c4]'}`}
      >
        {bought && (
          <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="3" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            <path d="M5 12l5 5L20 7" />
          </svg>
        )}
      </button>
      <span className="min-w-0 flex-1">
        <span className={`font-semibold ${bought ? 'text-[#8a8a85] line-through' : ''}`}>{item.name}</span>
        {item.amountText && <span className="ml-1.5 text-sm text-[#6b6b66]">{item.amountText}</span>}
        {item.recipeTitle && item.recipeId !== null && (
          <Link to={`/recipes/${item.recipeId}`} className="block truncate text-xs text-[#8a8a85] underline">
            {item.recipeTitle}
          </Link>
        )}
      </span>
      <button type="button" aria-label={`${item.name} 지우기`} disabled={busy} onClick={onDelete} className="flex size-8 shrink-0 items-center justify-center rounded-lg text-[#8a8a85]">
        <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" aria-hidden="true">
          <path d="M6 6l12 12M18 6L6 18" />
        </svg>
      </button>
    </li>
  )
}
