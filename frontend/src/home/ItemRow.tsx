import { useState } from 'react'
import { ApiError } from '../api/client'
import { daysLeftLabel, discardReasonLabels, entries, unitLabels } from '../api/labels'
import { useConsumeItem, useDeleteItem, useDiscardItem } from '../api/queries'
import type { DiscardReason, InventoryItem } from '../api/types'
import { Button, ErrorText } from '../components/ui'
import { inputClass } from '../components/styles'
import { itemLook } from './itemLook'

type Mode = 'none' | 'consume' | 'discard' | 'delete'

function dday(daysLeft: number) {
  if (daysLeft <= 1) return { text: 'text-[#d93a3f]', dot: 'bg-[#d93a3f]' }
  if (daysLeft <= 3) return { text: 'text-[#b86e00]', dot: 'bg-[#e5a000]' }
  return { text: 'text-[#6b6b66]', dot: 'bg-[#c9c9c4]' }
}

/** 냉장고 목록의 한 줄. 누르면 먹었어요·버렸어요·삭제가 펼쳐진다 */
export default function ItemRow({ item }: { item: InventoryItem }) {
  const [expanded, setExpanded] = useState(false)
  const [mode, setMode] = useState<Mode>('none')
  const [quantity, setQuantity] = useState(String(item.quantity))
  const [reason, setReason] = useState<DiscardReason>(item.daysLeft < 0 ? 'EXPIRED' : 'SPOILED')
  const consume = useConsumeItem()
  const discard = useDiscardItem()
  const remove = useDeleteItem()
  const pending = consume.isPending || discard.isPending || remove.isPending
  const error = consume.error ?? discard.error ?? remove.error
  const look = itemLook(item.category)
  const color = dday(item.daysLeft)

  const open = (next: Mode) => {
    consume.reset()
    discard.reset()
    remove.reset()
    setQuantity(String(item.quantity))
    setMode(mode === next ? 'none' : next)
  }
  const close = {
    onSuccess: () => {
      setMode('none')
      setExpanded(false)
    },
  }

  return (
    <article className="border-b border-[#f0f0ed]">
      <button
        type="button"
        className="flex min-h-16 w-full items-center gap-3.5 text-left"
        aria-expanded={expanded}
        onClick={() => setExpanded(!expanded)}
      >
        <span className="flex size-10 shrink-0 items-center justify-center rounded-xl bg-[#f4f4f2]" aria-hidden="true">
          <span
            style={{ width: look.w * 0.7, height: look.h * 0.7, borderRadius: look.radius, background: look.color }}
            className="shadow-[inset_-3px_0_4px_rgba(0,0,0,0.1)]"
          />
        </span>
        <span className="min-w-0 flex-1">
          <span className="block truncate font-semibold">{item.name}</span>
          <span className="block text-xs text-[#8a8a85]">
            {item.quantity}
            {unitLabels[item.unit]}
          </span>
        </span>
        <span className={`flex items-center gap-1.5 text-sm font-bold ${color.text}`}>
          <span className={`size-1.5 rounded-full ${color.dot}`} />
          {daysLeftLabel(item.daysLeft)}
        </span>
      </button>

      {expanded && (
        <div className="space-y-3 pb-4">
          <p className="text-xs text-[#8a8a85]">
            유통기한 {item.expiresOn}
            {item.expiresOnEstimated && ' (추정)'}
          </p>
          <div className="flex gap-2">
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
              className="flex gap-2"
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
              className="flex gap-2"
              onSubmit={(e) => {
                e.preventDefault()
                discard.mutate({ item, reason }, close)
              }}
            >
              <select aria-label="버린 이유" className={inputClass} value={reason} onChange={(e) => setReason(e.target.value as DiscardReason)}>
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
            <div className="space-y-2">
              <p className="text-sm text-[#6b6b66]">잘못 등록한 재고만 삭제하세요. 삭제하면 먹은·버린 기록에 남지 않아요.</p>
              <Button variant="danger" className="w-full" disabled={pending} onClick={() => remove.mutate(item, close)}>
                잘못 등록해서 삭제
              </Button>
            </div>
          )}

          {mode !== 'none' && <ErrorText error={error} />}
        </div>
      )}
    </article>
  )
}
