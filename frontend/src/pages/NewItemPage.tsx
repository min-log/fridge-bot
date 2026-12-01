import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router'
import { categoryLabels, entries, locationLabels, unitLabels } from '../api/labels'
import { useCreateItem } from '../api/queries'
import type { ItemCategory, QuantityUnit, StorageLocation } from '../api/types'
import { Button, ErrorText, Field } from '../components/ui'
import { inputClass } from '../components/styles'
import { SubPage } from '../components/Layout'

export default function NewItemPage() {
  const navigate = useNavigate()
  const create = useCreateItem()
  const [name, setName] = useState('')
  const [category, setCategory] = useState<ItemCategory>('VEGETABLE')
  const [quantity, setQuantity] = useState('1')
  const [unit, setUnit] = useState<QuantityUnit>('PIECE')
  const [location, setLocation] = useState<StorageLocation>('FRIDGE')
  const [expiresOn, setExpiresOn] = useState('')

  const onSubmit = (e: FormEvent) => {
    e.preventDefault()
    create.mutate(
      {
        name: name.trim(),
        category,
        quantity: Number(quantity),
        unit,
        location,
        // 비우면 서버가 카테고리·보관 위치별 기본 일수로 추정한다 (ADR 0010)
        expiresOn: expiresOn || undefined,
      },
      { onSuccess: () => navigate('/') },
    )
  }

  return (
    <SubPage title="재료 등록">
    <form onSubmit={onSubmit} className="space-y-4">
      <Field label="이름">
        <input className={inputClass} value={name} onChange={(e) => setName(e.target.value)} maxLength={100} required autoFocus />
      </Field>
      <Field label="카테고리">
        <select className={inputClass} value={category} onChange={(e) => setCategory(e.target.value as ItemCategory)}>
          {entries(categoryLabels).map(([v, l]) => (
            <option key={v} value={v}>
              {l}
            </option>
          ))}
        </select>
      </Field>
      <div className="grid grid-cols-2 gap-2">
        <Field label="양">
          <input
            className={inputClass}
            type="number"
            inputMode="decimal"
            min="0.01"
            step="0.01"
            value={quantity}
            onChange={(e) => setQuantity(e.target.value)}
            required
          />
        </Field>
        <Field label="단위">
          <select className={inputClass} value={unit} onChange={(e) => setUnit(e.target.value as QuantityUnit)}>
            {entries(unitLabels).map(([v, l]) => (
              <option key={v} value={v}>
                {l}
              </option>
            ))}
          </select>
        </Field>
      </div>
      <fieldset>
        <legend className="mb-1 text-sm font-medium text-slate-700">보관 위치</legend>
        <div className="flex gap-2">
          {entries(locationLabels).map(([v, l]) => (
            <label
              key={v}
              className={`flex min-h-11 flex-1 cursor-pointer items-center justify-center rounded-lg text-sm ring-1 ${
                location === v ? 'bg-[#111111] text-white ring-[#111111]' : 'bg-white ring-[#dcdcd8]'
              }`}
            >
              <input type="radio" name="location" value={v} checked={location === v} onChange={() => setLocation(v)} className="sr-only" />
              {l}
            </label>
          ))}
        </div>
      </fieldset>
      <Field label="유통기한" hint="비워 두면 카테고리와 보관 위치로 추정해요. 나중에 바꿀 수 있어요.">
        <input className={inputClass} type="date" value={expiresOn} onChange={(e) => setExpiresOn(e.target.value)} />
      </Field>
      <ErrorText error={create.error} />
      <Button type="submit" className="w-full" disabled={create.isPending || !name.trim()}>
        등록
      </Button>
    </form>
    </SubPage>
  )
}
