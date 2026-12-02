import { useQuery } from '@tanstack/react-query'
import { useEffect, useState } from 'react'
import { categoryLabels, entries, locationLabels, unitLabels } from '../api/labels'
import { useExpiryEstimate } from '../api/queries'
import type { ItemCategory, QuantityUnit, StorageLocation } from '../api/types'
import Calendar from '../components/Calendar'
import { dateWithWeekday, daysLabel } from '../components/dates'
import { ErrorText } from '../components/ui'
import Sheet from '../home/Sheet'
import { findItem, loadIngredients } from './commonItems'
import ItemThumb from './ItemThumb'

/** 시트에서 정하는 재료 한 개. expiresOn이 없으면 서버가 추정한 날짜를 쓴다 */
export interface ItemDraft {
  name: string
  category: ItemCategory
  unit: QuantityUnit
  location: StorageLocation
  quantity: number
  expiresOn?: string
}

/**
 * 재료 하나의 보관 위치·유통기한·양·카테고리를 정하는 아래 창.
 * 재료 담기 화면(고르기·직접 입력)과 담은 뒤 화면(수정)에서 같이 쓴다.
 * 유통기한은 고르지 않으면 재료·보관 위치로 추정한 날짜를 쓰고, 달력에서 고르면 그 날짜를 쓴다
 */
export default function ItemSheet({
  initial,
  categoryChosen,
  submitLabel,
  onSubmit,
  onClose,
  onRemove,
  pending = false,
  error,
}: {
  initial: ItemDraft
  /** 카테고리가 이미 정해졌는지. 아니면 이름이 같은 재료의 카테고리를 골라 둔다 */
  categoryChosen: boolean
  submitLabel: string
  /** estimate: 지금 보여 준 추정 날짜 (expiresOn이 없을 때 쓰인 날짜) */
  onSubmit: (draft: ItemDraft, estimate: string | undefined) => void
  onClose: () => void
  onRemove?: () => void
  pending?: boolean
  error?: unknown
}) {
  const [name, setName] = useState(initial.name)
  const [editingName, setEditingName] = useState(initial.name === '')
  const [chosenCategory, setChosenCategory] = useState<ItemCategory | null>(categoryChosen ? initial.category : null)
  const ingredients = useQuery({ queryKey: ['ingredients'], queryFn: loadIngredients, staleTime: Infinity })
  const known = chosenCategory === null ? findItem(name, ingredients.data) : undefined
  const category = chosenCategory ?? known?.category ?? initial.category
  const [unit, setUnit] = useState(initial.unit)
  const [location, setLocation] = useState(initial.location)
  const [quantity, setQuantity] = useState(String(initial.quantity))
  const [expiresOn, setExpiresOn] = useState(initial.expiresOn)
  const [calendarOpen, setCalendarOpen] = useState(false)

  const estimate = useExpiryEstimate(useDebounced(name.trim(), 300), category, location).data
  const shown = expiresOn ?? estimate?.expiresOn
  const pick = (iso: string) => {
    // 추정 날짜를 고르면 "추정"으로 남긴다 (나중에 보관 위치를 옮기면 다시 추정된다)
    setExpiresOn(iso === estimate?.expiresOn ? undefined : iso)
    setCalendarOpen(false)
  }

  const step = unit === 'G' || unit === 'ML' ? 100 : unit === 'KG' || unit === 'L' ? 0.5 : 1
  const amount = Number(quantity)
  const validAmount = Number.isFinite(amount) && amount > 0
  const changeAmount = (delta: number) => setQuantity(String(Math.max(step, Math.round(((validAmount ? amount : 0) + delta) * 100) / 100)))

  const submit = () =>
    onSubmit({ name: name.trim(), category, unit, location, quantity: amount, expiresOn }, estimate?.expiresOn)

  return (
    <Sheet
      title={name.trim() || '재료'}
      onClose={onClose}
      header={
        <div className="flex min-w-0 flex-1 items-center gap-3.5">
          <ItemThumb category={category} size={56} />
          <div className="min-w-0 flex-1">
            <p className="text-xs font-semibold text-[#8a8a85]">{categoryLabels[category]}</p>
            {editingName ? (
              <label className="mt-0.5 block">
                <span className="sr-only">이름</span>
                <input
                  value={name}
                  onChange={(e) => setName(e.target.value)}
                  onBlur={() => name.trim() && setEditingName(false)}
                  maxLength={100}
                  autoFocus
                  placeholder="재료 이름"
                  className="w-full border-b-2 border-[#111111] bg-transparent py-0.5 text-[22px] font-extrabold outline-none"
                />
              </label>
            ) : (
              <div className="flex items-center gap-1.5">
                <h2 className="truncate text-[22px] font-extrabold">{name}</h2>
                <button
                  type="button"
                  onClick={() => setEditingName(true)}
                  aria-label="이름 고치기"
                  className="flex size-8 shrink-0 items-center justify-center rounded-lg text-[#8a8a85]"
                >
                  <PencilIcon />
                </button>
              </div>
            )}
          </div>
        </div>
      }
      footer={
        <div className="space-y-2 px-4 pb-4 pt-2">
          <ErrorText error={error} />
          <button
            type="button"
            onClick={submit}
            disabled={pending || !name.trim() || !validAmount}
            className="h-14 w-full rounded-2xl bg-[#111111] text-[17px] font-bold text-white disabled:opacity-40"
          >
            {submitLabel}
          </button>
          {onRemove && (
            <button type="button" onClick={onRemove} className="h-11 w-full text-sm font-semibold text-[#8a8a85]">
              고른 재료에서 빼기
            </button>
          )}
        </div>
      }
    >
      <div className="space-y-6 pt-2">
        <section>
          <h3 className="mb-2 text-sm font-bold text-[#6b6b66]">보관 위치</h3>
          <div role="radiogroup" aria-label="보관 위치" className="flex rounded-2xl bg-[#f4f4f2] p-1">
            {entries(locationLabels).map(([v, l]) => (
              <button
                key={v}
                type="button"
                role="radio"
                aria-checked={location === v}
                onClick={() => setLocation(v)}
                className={`h-11 flex-1 rounded-xl text-[15px] font-bold transition-colors ${
                  location === v ? 'bg-white text-[#111111] shadow-[0_1px_3px_rgba(0,0,0,0.12)]' : 'text-[#9a9a95]'
                }`}
              >
                {l}
              </button>
            ))}
          </div>
        </section>

        <section>
          <h3 className="mb-2 text-sm font-bold text-[#6b6b66]">유통기한</h3>
          <button
            type="button"
            onClick={() => setCalendarOpen((open) => !open)}
            aria-expanded={calendarOpen}
            aria-label={`유통기한 ${shown ? dateWithWeekday(shown) : '정하기'}${shown && !expiresOn ? ' 두부 추천' : ''}`}
            className="flex h-14 w-full items-center gap-2 rounded-2xl bg-[#f4f4f2] px-4 text-left"
          >
            <span className={`flex-1 text-[17px] ${shown ? 'font-bold' : 'text-[#9a9a95]'}`}>
              {shown ? dateWithWeekday(shown) : '날짜를 골라 주세요'}
            </span>
            {shown && !expiresOn && <span className="rounded-md bg-white px-2 py-0.5 text-xs font-semibold text-[#6b6b66]">두부 추천</span>}
            <span className={`transition-transform ${calendarOpen ? 'rotate-180' : ''}`}>
              <ChevronDown />
            </span>
          </button>
          {calendarOpen && (
            <div className="mt-2">
              <Calendar value={shown ?? ''} onSelect={pick} marked={estimate?.expiresOn} />
            </div>
          )}
          {estimate &&
            (expiresOn ? (
              // 다른 날을 골랐을 때만 추천 날짜를 따로 보여 주고 되돌릴 수 있게 한다
              <div className="mt-2 flex items-center gap-3 rounded-2xl bg-[#eef6f0] px-4 py-3.5">
                <div className="min-w-0 flex-1">
                  <p className="text-[13px] font-semibold text-[#4d6b57]">두부가 추천하는 날짜</p>
                  <p className="text-[17px] font-extrabold">{dateWithWeekday(estimate.expiresOn)}</p>
                  <p className="text-xs text-[#6b8a74]">
                    {locationLabels[location]}에 두면 {daysLabel(estimate.days)}쯤 괜찮아요
                  </p>
                </div>
                <button type="button" onClick={() => setExpiresOn(undefined)} className="h-10 shrink-0 rounded-xl bg-[#111111] px-4 text-sm font-bold text-white">
                  추천대로
                </button>
              </div>
            ) : (
              <p className="mt-2 flex items-center gap-1.5 px-1 text-[13px] text-[#4d6b57]">
                <CheckIcon />
                두부 추천: {locationLabels[location]}에 두면 {daysLabel(estimate.days)}쯤 괜찮아요. 포장에 날짜가 있으면 골라 주세요.
              </p>
            ))}
        </section>

        <section>
          <div className="mb-2 flex items-center justify-between">
            <h3 className="text-sm font-bold text-[#6b6b66]">양</h3>
            <label className="relative flex items-center gap-1 rounded-lg bg-[#f4f4f2] px-2.5 py-1 text-sm font-semibold">
              <span className="sr-only">단위</span>
              {unitLabels[unit]}
              <ChevronDown small />
              <select
                value={unit}
                onChange={(e) => setUnit(e.target.value as QuantityUnit)}
                className="absolute inset-0 cursor-pointer opacity-0"
                aria-label="단위"
              >
                {entries(unitLabels).map(([v, l]) => (
                  <option key={v} value={v}>
                    {l}
                  </option>
                ))}
              </select>
            </label>
          </div>
          <div className="flex h-14 items-center rounded-2xl bg-[#f4f4f2] px-2">
            <button
              type="button"
              onClick={() => changeAmount(-step)}
              disabled={!validAmount || amount <= step}
              aria-label="양 줄이기"
              className="flex size-11 items-center justify-center rounded-xl text-[#111111] disabled:text-[#c9c9c4]"
            >
              <MinusIcon />
            </button>
            <label className="flex flex-1 items-baseline justify-center gap-1">
              <span className="sr-only">양</span>
              <input
                type="number"
                inputMode="decimal"
                min="0.01"
                step="0.01"
                value={quantity}
                onChange={(e) => setQuantity(e.target.value)}
                className="w-20 bg-transparent text-right text-xl font-extrabold outline-none"
              />
              <span className="text-lg font-bold">{unitLabels[unit]}</span>
            </label>
            <button type="button" onClick={() => changeAmount(step)} aria-label="양 늘리기" className="flex size-11 items-center justify-center rounded-xl">
              <PlusIcon />
            </button>
          </div>
        </section>

        <section className="border-t border-[#eeeeeb] pt-2">
          <label className="relative flex min-h-14 items-center justify-between">
            <span className="text-[15px] font-semibold">카테고리</span>
            <span className="flex items-center gap-1 text-[15px] text-[#4a4a46]">
              {categoryLabels[category]}
              <ChevronRight />
            </span>
            <select
              value={category}
              onChange={(e) => setChosenCategory(e.target.value as ItemCategory)}
              aria-label="카테고리"
              className="absolute inset-0 cursor-pointer opacity-0"
            >
              {entries(categoryLabels).map(([v, l]) => (
                <option key={v} value={v}>
                  {l}
                </option>
              ))}
            </select>
          </label>
          {known && <p className="-mt-2 text-xs text-[#8a8a85]">재료 이름을 보고 골랐어요. 다르면 바꿔 주세요.</p>}
        </section>
      </div>
    </Sheet>
  )
}

/** 이름을 칠 때마다 서버에 묻지 않도록, 입력이 멈추면 값을 넘긴다 */
function useDebounced<T>(value: T, ms: number): T {
  const [debounced, setDebounced] = useState(value)
  useEffect(() => {
    const timer = setTimeout(() => setDebounced(value), ms)
    return () => clearTimeout(timer)
  }, [value, ms])
  return debounced
}

const icon = { width: 20, height: 20, viewBox: '0 0 24 24', fill: 'none', stroke: 'currentColor', strokeWidth: 2.2, strokeLinecap: 'round', strokeLinejoin: 'round', 'aria-hidden': true } as const

function CheckIcon() {
  return (
    <svg {...icon} width={16} height={16}>
      <path d="M5 12.5l4.5 4.5L19 7.5" />
    </svg>
  )
}
function PencilIcon() {
  return (
    <svg {...icon} width={18} height={18}>
      <path d="M4 20h4L19 9l-4-4L4 16v4zM13.5 6.5l4 4" />
    </svg>
  )
}
function MinusIcon() {
  return (
    <svg {...icon}>
      <path d="M5 12h14" />
    </svg>
  )
}
function PlusIcon() {
  return (
    <svg {...icon}>
      <path d="M12 5v14M5 12h14" />
    </svg>
  )
}
function ChevronDown({ small = false }: { small?: boolean }) {
  return (
    <svg {...icon} width={small ? 14 : 18} height={small ? 14 : 18}>
      <path d="M6 9l6 6 6-6" />
    </svg>
  )
}
function ChevronRight() {
  return (
    <svg {...icon} width={16} height={16}>
      <path d="M9 6l6 6-6 6" />
    </svg>
  )
}
