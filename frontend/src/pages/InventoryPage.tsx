import { useState } from 'react'
import { Link } from 'react-router'
import { entries, locationLabels } from '../api/labels'
import { useItems } from '../api/queries'
import type { StorageLocation } from '../api/types'
import ItemCard from '../components/ItemCard'
import { ErrorText } from '../components/ui'

export default function InventoryPage() {
  const [location, setLocation] = useState<StorageLocation | undefined>()
  const items = useItems(location)

  const chip = (active: boolean) =>
    `min-h-9 rounded-full px-4 text-sm ${active ? 'bg-teal-700 text-white' : 'bg-white text-slate-600 ring-1 ring-slate-300'}`

  return (
    <div className="space-y-4">
      <div className="flex gap-2" role="group" aria-label="보관 위치">
        <button className={chip(!location)} aria-pressed={!location} onClick={() => setLocation(undefined)}>
          전체
        </button>
        {entries(locationLabels).map(([value, label]) => (
          <button key={value} className={chip(location === value)} aria-pressed={location === value} onClick={() => setLocation(value)}>
            {label}
          </button>
        ))}
      </div>

      {items.isPending && <p className="text-sm text-slate-500">불러오는 중…</p>}
      <ErrorText error={items.error} />
      {items.data?.length === 0 && (
        <div className="rounded-xl bg-white p-8 text-center ring-1 ring-slate-200">
          <p className="text-slate-600">보관 중인 재료가 없어요.</p>
          <Link to="/items/new" className="mt-3 inline-block font-medium text-teal-700">
            재료 등록하기
          </Link>
        </div>
      )}
      {/* 서버가 유통기한이 가까운 순서로 준다 */}
      <ul className="space-y-2">
        {items.data?.map((item) => (
          <li key={item.id}>
            <ItemCard item={item} />
          </li>
        ))}
      </ul>
    </div>
  )
}
