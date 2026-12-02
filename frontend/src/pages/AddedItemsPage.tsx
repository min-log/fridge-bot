import { useState } from 'react'
import { Link, Navigate, useLocation } from 'react-router'
import { locationLabels, unitLabels } from '../api/labels'
import { useUpdateItem } from '../api/queries'
import type { InventoryItem } from '../api/types'
import ItemSheet, { type ItemDraft } from '../items/ItemSheet'
import Tofu from '../home/Tofu'
import ItemThumb from '../items/ItemThumb'
import { draftOfItem, itemChanges } from '../items/itemChanges'

/** 여러 재료를 담은 뒤: 담은 날 기준으로 추정한 유통기한을 보여 주고, 하나씩 고칠 수 있다 */
export default function AddedItemsPage() {
  const state = useLocation().state as { items?: InventoryItem[]; added?: Record<number, number> } | null
  const created = state?.items
  const [items, setItems] = useState(created ?? [])
  if (!created?.length) return <Navigate to="/" replace />

  const replace = (next: InventoryItem) => setItems((prev) => prev.map((i) => (i.id === next.id ? next : i)))

  return (
    <div className="mx-auto flex min-h-dvh max-w-lg flex-col bg-white px-5 pb-[max(20px,env(safe-area-inset-bottom))] pt-[max(48px,env(safe-area-inset-top))]">
      <div className="flex items-end gap-2">
        <div className="min-w-0 flex-1 pb-3">
          <h1 className="text-[25px] font-extrabold leading-snug">
            냉장고에 {items.length}개{' '}
            <br />
            쏙 넣었어요
          </h1>
          <p className="mt-2 text-sm leading-relaxed text-[#6b6b66]">
            날짜는 두부가 어림잡아 뒀어요.
            <br />
            포장에 적힌 날짜가 다르면 고쳐 주세요.
          </p>
        </div>
        <Tofu size={96} />
      </div>

      <ul className="mt-6 rounded-2xl bg-[#f4f4f2] px-4" aria-label="담은 재료">
        {items.map((item) => (
          <AddedRow key={item.id} item={item} added={state?.added?.[item.id]} onSaved={replace} />
        ))}
      </ul>

      <div className="mt-auto pt-8">
        <Link to="/" className="flex h-14 items-center justify-center rounded-2xl bg-[#111111] text-[17px] font-bold text-white">
          완료
        </Link>
      </div>
    </div>
  )
}

const dateLabel = (iso: string) => {
  const [, m, d] = iso.split('-').map(Number)
  return `${m}월 ${d}일까지`
}

/** added: 이번에 담은 양. 냉장고에 있던 같은 재료와 합쳐졌으면 재고 양보다 적다 */
function AddedRow({ item, added, onSaved }: { item: InventoryItem; added?: number; onSaved: (item: InventoryItem) => void }) {
  const [editing, setEditing] = useState(false)
  const update = useUpdateItem()

  const save = (draft: ItemDraft, estimate: string | undefined) => {
    const changes = itemChanges(item, draft, estimate)
    if (Object.keys(changes).length === 0) return setEditing(false)
    update.mutate(
      { item, changes },
      {
        onSuccess: (saved) => {
          onSaved(saved)
          setEditing(false)
        },
      },
    )
  }

  return (
    <li className="flex items-center gap-3 border-b border-[#e6e6e3] py-3.5 last:border-b-0">
      <ItemThumb category={item.category} tone="white" />
      <span className="min-w-0 flex-1">
        <span className="block truncate text-[16px] font-semibold">{item.name}</span>
        <span className="block text-xs text-[#8a8a85]">
          {locationLabels[item.location]} ·{' '}
          {added && added < item.quantity
            ? `${added}${unitLabels[item.unit]} 더해 모두 ${item.quantity}${unitLabels[item.unit]}`
            : `${item.quantity}${unitLabels[item.unit]}`}{' '}
          · {dateLabel(item.expiresOn)}
          {item.expiresOnEstimated && <span className="ml-1.5 whitespace-nowrap rounded bg-[#eef6f0] px-1.5 py-px text-[11px] font-semibold text-[#2f7d4f]">두부 추천</span>}
        </span>
      </span>
      <button
        type="button"
        onClick={() => {
          update.reset()
          setEditing(true)
        }}
        aria-label={`${item.name} 수정`}
        className="h-9 shrink-0 rounded-xl bg-white px-3.5 text-sm font-bold ring-1 ring-[#dcdcd8]"
      >
        수정
      </button>
      {editing && (
        <ItemSheet
          initial={draftOfItem(item)}
          categoryChosen
          submitLabel={update.isPending ? '저장하는 중…' : '저장'}
          onSubmit={save}
          onClose={() => setEditing(false)}
          pending={update.isPending}
          error={update.error}
        />
      )}
    </li>
  )
}
