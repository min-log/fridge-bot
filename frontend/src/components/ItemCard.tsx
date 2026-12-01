import { useState } from 'react'
import { ApiError } from '../api/client'
import { categoryLabels, daysLeftLabel, discardReasonLabels, entries, locationLabels, unitLabels } from '../api/labels'
import { useConsumeItem, useDeleteItem, useDiscardItem } from '../api/queries'
import type { DiscardReason, InventoryItem } from '../api/types'
import { Button, ErrorText } from './ui'
import { inputClass } from './styles'

type Mode = 'closed' | 'consume' | 'discard' | 'delete'

function badgeClass(daysLeft: number) {
  if (daysLeft <= 1) return 'bg-red-100 text-red-800'
  if (daysLeft <= 3) return 'bg-amber-100 text-amber-800'
  return 'bg-slate-100 text-slate-700'
}

export default function ItemCard({ item }: { item: InventoryItem }) {
  const [mode, setMode] = useState<Mode>('closed')
  const [quantity, setQuantity] = useState(String(item.quantity))
  const [reason, setReason] = useState<DiscardReason>(item.daysLeft < 0 ? 'EXPIRED' : 'SPOILED')
  const consume = useConsumeItem()
  const discard = useDiscardItem()
  const remove = useDeleteItem()
  const pending = consume.isPending || discard.isPending || remove.isPending
  const error = consume.error ?? discard.error ?? remove.error

  const open = (next: Mode) => {
    consume.reset()
    discard.reset()
    remove.reset()
    setQuantity(String(item.quantity))
    setMode(mode === next ? 'closed' : next)
  }
  const close = { onSuccess: () => setMode('closed') }

  return (
    <article className="rounded-xl bg-white p-4 shadow-sm ring-1 ring-slate-200">
      <div className="flex items-start justify-between gap-3">
        <div className="min-w-0">
          <h3 className="truncate font-medium">{item.name}</h3>
          <p className="mt-0.5 text-sm text-slate-500">
            {item.quantity}
            {unitLabels[item.unit]} · {locationLabels[item.location]} · {categoryLabels[item.category]}
          </p>
        </div>
        <div className="shrink-0 text-right">
          <span className={`inline-block rounded-md px-2 py-0.5 text-sm font-semibold ${badgeClass(item.daysLeft)}`}>
            {daysLeftLabel(item.daysLeft)}
          </span>
          <p className="mt-1 text-xs text-slate-500">
            {item.expiresOn}
            {item.expiresOnEstimated && <span title="입력하지 않아 기본 일수로 계산했어요"> (추정)</span>}
          </p>
        </div>
      </div>

      <div className="mt-3 flex gap-2">
        <Button variant="secondary" className="flex-1" onClick={() => open('consume')} aria-expanded={mode === 'consume'}>
          먹었어요
        </Button>
        <Button variant="secondary" className="flex-1" onClick={() => open('discard')} aria-expanded={mode === 'discard'}>
          버렸어요
        </Button>
        <Button variant="secondary" onClick={() => open('delete')} aria-label="삭제" aria-expanded={mode === 'delete'}>
          ⋯
        </Button>
      </div>

      {mode === 'consume' && (
        <form
          className="mt-3 flex gap-2"
          onSubmit={(e) => {
            e.preventDefault()
            consume.mutate(
              { item, quantity: Number(quantity) },
              {
                ...close,
                // 충돌하면 서버가 준 최신 수량으로 입력값을 맞춘다
                onError: (e) => {
                  if (e instanceof ApiError && e.problem.current) setQuantity(String(e.problem.current.quantity))
                },
              },
            )
          }}
        >
          <input
            aria-label="먹은 양"
            className={inputClass}
            type="number"
            inputMode="decimal"
            min="0.01"
            step="0.01"
            max={item.quantity}
            value={quantity}
            onChange={(e) => setQuantity(e.target.value)}
            required
          />
          <Button type="submit" disabled={pending}>
            확인
          </Button>
        </form>
      )}

      {mode === 'discard' && (
        <form
          className="mt-3 flex gap-2"
          onSubmit={(e) => {
            e.preventDefault()
            discard.mutate({ item, reason }, close)
          }}
        >
          <select
            aria-label="버린 이유"
            className={inputClass}
            value={reason}
            onChange={(e) => setReason(e.target.value as DiscardReason)}
          >
            {entries(discardReasonLabels).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </select>
          <Button type="submit" disabled={pending}>
            확인
          </Button>
        </form>
      )}

      {mode === 'delete' && (
        <div className="mt-3 space-y-2">
          <p className="text-sm text-slate-600">잘못 등록한 재고만 삭제하세요. 삭제하면 먹은·버린 기록에 남지 않아요.</p>
          <Button variant="danger" className="w-full" disabled={pending} onClick={() => remove.mutate(item, close)}>
            잘못 등록해서 삭제
          </Button>
        </div>
      )}

      {mode !== 'closed' && (
        <div className="mt-2">
          <ErrorText error={error} />
        </div>
      )}
    </article>
  )
}
