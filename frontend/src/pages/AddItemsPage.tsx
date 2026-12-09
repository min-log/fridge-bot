import { useQuery } from '@tanstack/react-query'
import { useState, type ChangeEvent, type ReactNode } from 'react'
import { Link, useLocation, useNavigate } from 'react-router'
import { ApiError } from '../api/client'
import { categoryLabels, locationLabels, unitLabels } from '../api/labels'
import { useConfirmReceipt, useCreateItems, useItems, useUploadReceipt } from '../api/queries'
import type { InventoryItem, NewItem } from '../api/types'
import { ErrorText } from '../components/ui'
import Sheet from '../home/Sheet'
import Tofu from '../home/Tofu'
import { COMMON_ITEMS, FREQUENT_COUNT, loadIngredients, searchItems, type ItemPreset } from '../items/commonItems'
import ItemSheet, { type ItemDraft } from '../items/ItemSheet'
import ItemThumb from '../items/ItemThumb'
import type { ReceiptHandoff } from '../items/receiptDrafts'

/** 한 번에 담을 수 있는 최대 개수: 한 번에 담기 30개(POST /api/items/bulk), 영수증 확정 100개 */
const MAX_BULK = 30
const MAX_RECEIPT = 100

/** 재료 담기: 이름으로 골라 여러 개를 한 번에 담거나, 사진(영수증)으로 담는다 */
export default function AddItemsPage() {
  const navigate = useNavigate()
  // 영수증 화면에서 "냉장고에 넣기"로 왔으면 읽은 재료를 담은 채로 시작한다
  const fromReceipt = (useLocation().state as { receipt?: ReceiptHandoff } | null)?.receipt
  const [query, setQuery] = useState('')
  const [photoOpen, setPhotoOpen] = useState(false)
  // 고른 재료 (이름 기준). 검색어를 바꿔도 유지된다. 시트에서 양·유통기한 등을 정할 수 있다
  const [picked, setPicked] = useState<ItemDraft[]>(() => fromReceipt?.drafts ?? [])
  // 시트로 자세히 정하는 중인 재료. original: 고른 목록에서 바꿀 항목의 원래 이름
  const [detail, setDetail] = useState<{ draft: ItemDraft; categoryChosen: boolean; original: string } | null>(null)
  const items = useItems()
  const createItems = useCreateItems()
  const confirmReceipt = useConfirmReceipt()
  const saving = fromReceipt ? confirmReceipt : createItems
  const toggle = (preset: ItemPreset) =>
    setPicked((prev) => (prev.some((p) => p.name === preset.name) ? prev.filter((p) => p.name !== preset.name) : [...prev, receiptDraft(preset) ?? draftOf(preset)]))
  // 영수증에서 온 재료는 뺐다가 다시 담아도 영수증의 양·단위로 담는다
  const receiptDraft = (preset: ItemPreset) => fromReceipt?.drafts.find((d) => d.name === preset.name)
  const pickedOf = (name: string) => picked.find((p) => p.name === name)
  const isPicked = (preset: ItemPreset) => pickedOf(preset.name) !== undefined
  const openDetail = (preset: ItemPreset, categoryChosen = true) =>
    setDetail({ draft: pickedOf(preset.name) ?? receiptDraft(preset) ?? draftOf(preset), categoryChosen, original: preset.name })
  const saveDetail = (draft: ItemDraft) => {
    const original = detail?.original
    setPicked((prev) => {
      const rest = prev.filter((p) => p.name !== original && p.name !== draft.name)
      const at = prev.findIndex((p) => p.name === original)
      return at < 0 ? [...rest, draft] : [...rest.slice(0, at), draft, ...rest.slice(at)]
    })
    setDetail(null)
  }
  const submit = () => {
    // 유통기한을 고르지 않은 재료는 보내지 않는다. 서버가 담은 날 기준으로 추정하고, 다음 화면에서 고칠 수 있다
    const requests: NewItem[] = picked.map(({ name, category, unit, location, quantity, expiresOn }) => ({ name, category, unit, location, quantity, expiresOn }))
    // 이미 있던 재고와 합쳐지면 돌아온 양은 합친 양이라, 이번에 담은 양을 따로 넘긴다
    const done = (created: InventoryItem[]) =>
      navigate('/items/added', { replace: fromReceipt !== undefined, state: { items: created, added: addedQuantities(created, requests) } })
    if (fromReceipt) {
      // 영수증에서 왔으면 확정한다: 재고 담기와 영수증 확정이 한 번에 되고, 구매일은 서버가 영수증 날짜로 정한다.
      // 뒤로 가기로 이 화면에 돌아오지 않게 기록을 바꾼다 (다시 보내도 서버가 두 번 담지 않는다)
      confirmReceipt.mutate({ id: fromReceipt.receiptId, version: fromReceipt.version, items: requests }, { onSuccess: (confirmed) => done(confirmed.items) })
    } else {
      createItems.mutate(requests, { onSuccess: done })
    }
  }
  const trimmed = query.trim()
  // 공공데이터 재료 목록은 처음 검색할 때 불러온다. 못 불러와도 흔한 재료와 직접 입력은 쓸 수 있다
  const ingredients = useQuery({ queryKey: ['ingredients'], queryFn: loadIngredients, staleTime: Infinity, enabled: trimmed !== '' })
  const matches = searchItems(trimmed, ingredients.data)

  // 최근에 넣은 재료 (같은 이름은 한 번만). 다 먹은 재료를 다시 담기 쉽게
  const recent: ItemPreset[] = []
  for (const item of [...(items.data ?? [])].sort((a, b) => b.id - a.id)) {
    if (recent.length === 3) break
    if (!recent.some((r) => r.name === item.name))
      recent.push({ name: item.name, category: item.category, unit: item.unit, location: item.location })
  }
  // 최근 목록에 있는 재료는 자주 담는 재료에서 빼서 같은 재료가 두 번 보이지 않게 한다
  const frequent = COMMON_ITEMS.filter((preset) => !recent.some((r) => r.name === preset.name)).slice(0, FREQUENT_COUNT)
  const max = fromReceipt ? MAX_RECEIPT : MAX_BULK
  const tooMany = picked.length > max

  return (
    <div className="mx-auto min-h-dvh max-w-lg bg-white px-5 pb-32 pt-[max(12px,env(safe-area-inset-top))]">
      <header className="flex items-center gap-2.5 pb-1">
        <Link to="/" aria-label="냉장고로 돌아가기" className="flex size-10 items-center justify-center -ml-2 rounded-xl">
          <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            <path d="M15 18l-6-6 6-6" />
          </svg>
        </Link>
        <span className="text-[15px] font-bold text-[#6b6b66]">재료 담기</span>
      </header>

      {/* 긴 영수증을 읽던 두부가 묻는 말풍선 */}
      <div className="mb-3 flex items-start gap-1.5 pt-3">
        <span className="w-[150px] shrink-0">
          <TofuReading />
        </span>
        <div className="mt-3 rounded-2xl rounded-bl-[4px] bg-[#111111] px-4 py-2.5 text-white">
          <h1 className="text-[19px] font-extrabold">오늘 뭐 사 왔어요?</h1>
        </div>
      </div>

      <label className="flex h-12 items-center gap-2.5 rounded-xl bg-white px-3.5 ring-1 ring-[#dcdcd8] focus-within:ring-2 focus-within:ring-[#111111]">
        <SearchIcon />
        <span className="sr-only">재료 이름</span>
        <input
          type="search"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder="재료 이름으로 찾기"
          maxLength={100}
          className="min-w-0 flex-1 bg-transparent text-base outline-none placeholder:text-[#a3a39e]"
        />
      </label>

      {trimmed ? (
        <section aria-label="검색 결과" className="mt-2">
          {matches.map((preset) => (
            <PresetRow
              key={preset.name}
              preset={preset}
              detail={pickedDetail(pickedOf(preset.name)) ?? [categoryLabels[preset.category], preset.alias].filter(Boolean).join(' · ')}
              picked={isPicked(preset)}
              onToggle={toggle}
              onOpen={openDetail}
            />
          ))}
          <button
            type="button"
            onClick={() => {
              const same = presetFor(trimmed, matches)
              openDetail(same ?? { name: trimmed, category: 'VEGETABLE', unit: 'PIECE', location: 'FRIDGE' }, same !== undefined)
            }}
            className="flex min-h-16 w-full items-center gap-3.5 border-t border-[#eeeeeb] text-left first:border-t-0"
          >
            <span className="flex size-11 shrink-0 items-center justify-center rounded-xl bg-[#111111] text-white" aria-hidden="true">
              <PlusIcon />
            </span>
            <span className="min-w-0 flex-1 truncate font-semibold">‘{trimmed}’ 직접 입력</span>
          </button>
        </section>
      ) : (
        <>
          {fromReceipt && (
            <Section title={`영수증에서 읽은 재료${fromReceipt.storeName ? ` · ${fromReceipt.storeName}` : ''}`}>
              <p className="mb-1 text-xs text-[#8a8a85]">이름을 눌러 보관 위치·양·유통기한을 고칠 수 있어요. 필요 없는 재료는 빼 주세요.</p>
              {fromReceipt.drafts.map((draft) => (
                <PresetRow
                  key={draft.name}
                  preset={draft}
                  detail={pickedDetail(pickedOf(draft.name) ?? draft)}
                  picked={isPicked(draft)}
                  onToggle={toggle}
                  onOpen={openDetail}
                />
              ))}
            </Section>
          )}
          {/* 영수증에서 넘어왔으면 읽은 재료만 보여 준다. 같은 재료가 자주 담는 재료에도 나와 두 번 담긴 것처럼 보이지 않게 */}
          {!fromReceipt && (
            <>
              <button
                type="button"
                onClick={() => setPhotoOpen(true)}
                className="mt-3 flex w-full items-center gap-3.5 rounded-xl border-2 border-dashed border-[#d9cfb4] bg-[#fffaf0] px-4 py-3 text-left"
              >
                <MiniReceipt />
                <span className="min-w-0 flex-1">
                  <span className="block text-[15px] font-bold">사진으로 한 번에 담기</span>
                  <span className="mt-0.5 block text-[12.5px] text-[#8a7b55]">영수증을 찍으면 두부가 읽어 줘요</span>
                </span>
                <span className="shrink-0 rounded-full bg-[#111111] px-3 py-1.5 text-xs font-bold text-white">찍기</span>
              </button>

              {recent.length > 0 && (
                <Section title="최근 담은 재료">
                  {recent.map((preset) => (
                    <PresetRow
                      key={preset.name}
                      preset={preset}
                      detail={pickedDetail(pickedOf(preset.name)) ?? `${locationLabels[preset.location]} · ${categoryLabels[preset.category]}`}
                      picked={isPicked(preset)}
                      onToggle={toggle}
                      onOpen={openDetail}
                    />
                  ))}
                </Section>
              )}

              <Section title="자주 담는 재료">
                {frequent.map((preset) => (
                  <PresetRow
                    key={preset.name}
                    preset={preset}
                    detail={pickedDetail(pickedOf(preset.name)) ?? categoryLabels[preset.category]}
                    picked={isPicked(preset)}
                    onToggle={toggle}
                    onOpen={openDetail}
                  />
                ))}
              </Section>
            </>
          )}
        </>
      )}

      {picked.length > 0 && (
        <div className="fixed inset-x-0 bottom-0 z-20 mx-auto max-w-lg bg-white/95 px-5 pb-[max(16px,env(safe-area-inset-bottom))] pt-3 shadow-[0_-1px_0_#eeeeeb]">
          <ErrorText error={saving.error} />
          {tooMany && <p role="alert" className="rounded-lg bg-red-50 px-3 py-2 text-sm text-red-700">한 번에 {max}개까지 담을 수 있어요. {picked.length - max}개를 빼 주세요.</p>}
          <button
            type="button"
            onClick={submit}
            disabled={saving.isPending || tooMany}
            className="mt-2 h-14 w-full rounded-2xl bg-[#111111] text-[17px] font-bold text-white disabled:opacity-50"
          >
            {saving.isPending ? '담는 중…' : `${picked.length}개 담기`}
          </button>
        </div>
      )}

      {photoOpen && <PhotoSheet onClose={() => setPhotoOpen(false)} />}
      {detail && (
        <ItemSheet
          initial={detail.draft}
          categoryChosen={detail.categoryChosen}
          submitLabel={pickedOf(detail.original) ? '바꾸기' : '담기'}
          onSubmit={saveDetail}
          onRemove={
            pickedOf(detail.original)
              ? () => {
                  setPicked((prev) => prev.filter((p) => p.name !== detail.original))
                  setDetail(null)
                }
              : undefined
          }
          onClose={() => setDetail(null)}
        />
      )}
    </div>
  )
}

/** 돌아온 재고마다 이번 요청에서 담은 양. 서버는 이름·분류·단위·보관 위치·유통기한이 같으면 한 재고로 합친다 */
function addedQuantities(created: InventoryItem[], requests: NewItem[]): Record<number, number> {
  const same = (item: InventoryItem, r: NewItem) =>
    r.name.trim() === item.name && r.category === item.category && r.unit === item.unit && r.location === item.location && (!r.expiresOn || r.expiresOn === item.expiresOn)
  return Object.fromEntries(created.map((item) => [item.id, requests.filter((r) => same(item, r)).reduce((sum, r) => sum + r.quantity, 0)]))
}

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section className="mt-8" aria-label={title}>
      <h2 className="mb-1 text-[15px] font-bold text-[#6b6b66]">{title}</h2>
      {children}
    </section>
  )
}

const draftOf = ({ name, category, unit, location }: ItemPreset): ItemDraft => ({ name, category, unit, location, quantity: 1 })

/** 고른 재료를 시트에서 바꿨으면 줄에 요약을 보여 준다 (냉동 · 2개 · 12월 10일까지) */
function pickedDetail(draft: ItemDraft | undefined): string | undefined {
  if (!draft) return undefined
  const parts = [locationLabels[draft.location], `${draft.quantity}${unitLabels[draft.unit]}`]
  if (draft.expiresOn) {
    const [, m, d] = draft.expiresOn.split('-').map(Number)
    parts.push(`${m}월 ${d}일까지`)
  }
  return parts.join(' · ')
}

/** 직접 입력: 이름이 같은 재료가 있으면 그 분류·단위·위치를 쓴다 */
function presetFor(name: string, matches: ItemPreset[]): ItemPreset | undefined {
  const same = matches.find((m) => m.name.replace(/\s+/g, '') === name.replace(/\s+/g, ''))
  return same && { name, category: same.category, unit: same.unit, location: same.location }
}

/** 재료 한 줄. 이름을 누르면 시트에서 자세히 정하고, 담기를 누르면 바로 고른 목록에 넣는다 (다시 누르면 뺀다) */
function PresetRow({
  preset,
  detail,
  picked,
  onToggle,
  onOpen,
}: {
  preset: ItemPreset
  detail?: string
  picked: boolean
  onToggle: (preset: ItemPreset) => void
  onOpen: (preset: ItemPreset) => void
}) {
  return (
    <div className="flex min-h-16 items-center gap-3.5 border-t border-[#eeeeeb] first:border-t-0">
      <button
        type="button"
        onClick={() => onOpen(preset)}
        aria-label={`${preset.name} 자세히 정하기`}
        className="flex min-w-0 flex-1 items-center gap-3.5 py-2 text-left"
      >
        <ItemThumb category={preset.category} />
        <span className="min-w-0 flex-1">
          <span className="block truncate text-[16px] font-semibold">{preset.name}</span>
          {detail && <span className="block truncate text-xs text-[#8a8a85]">{detail}</span>}
        </span>
      </button>
      <button
        type="button"
        onClick={() => onToggle(preset)}
        aria-pressed={picked}
        aria-label={`${preset.name} 담기`}
        className={`flex h-10 shrink-0 items-center gap-1 rounded-xl px-4 text-sm font-bold ${picked ? 'bg-[#111111] text-white' : 'bg-[#f4f4f2]'}`}
      >
        {picked && <CheckIcon />}
        {picked ? '담음' : '담기'}
      </button>
    </div>
  )
}

// 파일 형식을 정해 두면 iPhone은 HEIC 사진을 JPEG로 바꿔 보낸다 (서버는 JPG·PNG·WebP만 받음, ADR 0016)
const ACCEPT = 'image/jpeg,image/png,image/webp'

/** 사진으로 담기: 무엇을 할 수 있는지 보여 주고, 앨범에서 고르거나 바로 찍는다 */
function PhotoSheet({ onClose }: { onClose: () => void }) {
  const navigate = useNavigate()
  const upload = useUploadReceipt()

  const onPick = (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0]
    e.target.value = ''
    if (!file) return
    upload.mutate(file, {
      onSuccess: (accepted) => navigate(`/receipts/${accepted.id}`),
      onError: (error) => {
        // 이미 올린 영수증이면 그 결과로 보낸다
        if (error instanceof ApiError && error.code === 'DUPLICATE_RECEIPT' && error.problem.receiptId) {
          navigate(`/receipts/${error.problem.receiptId}`, { state: { duplicate: true } })
        }
      },
    })
  }

  const pickClass = 'flex h-14 cursor-pointer items-center justify-center rounded-2xl text-[16px] font-bold has-[:focus-visible]:ring-2 has-[:focus-visible]:ring-[#111111]'
  return (
    <Sheet
      title="장 본 재료, 사진 한 장이면 끝"
      subtitle="영수증을 찍으면 품목·수량·금액을 읽어 줘요"
      onClose={onClose}
      footer={
        <div className="grid grid-cols-[1fr_1.4fr] gap-2.5 px-4 pb-5 pt-1">
          <label className={`${pickClass} bg-[#f4f4f2] ${upload.isPending ? 'pointer-events-none opacity-50' : ''}`}>
            앨범에서 고르기
            <input type="file" accept={ACCEPT} onChange={onPick} disabled={upload.isPending} className="sr-only" />
          </label>
          <label className={`${pickClass} bg-[#111111] text-white ${upload.isPending ? 'pointer-events-none opacity-50' : ''}`}>
            {upload.isPending ? '올리는 중…' : '사진 찍기'}
            <input type="file" accept={ACCEPT} capture="environment" onChange={onPick} disabled={upload.isPending} className="sr-only" />
          </label>
        </div>
      }
    >
      <div className="relative flex h-52 items-end justify-center gap-2 overflow-hidden rounded-3xl bg-[#f4f4f2] pt-6" aria-hidden="true">
        <ReceiptPaper />
        <div className="mb-2 w-[110px]">
          <Tofu className="h-auto w-full" />
        </div>
      </div>
      <ul className="mt-4 space-y-1.5 text-sm text-[#6b6b66]">
        <li>· 영수증 전체가 화면에 들어오게, 밝은 곳에서 찍어 주세요</li>
        <li>· 읽은 결과는 냉장고에 넣기 전에 확인하고 고칠 수 있어요</li>
        <li>· 하루 20장까지 읽을 수 있어요</li>
      </ul>
      {upload.error && !(upload.error instanceof ApiError && upload.error.code === 'DUPLICATE_RECEIPT') && (
        <div className="mt-3">
          <ErrorText error={upload.error} />
        </div>
      )}
    </Sheet>
  )
}

/** 시트 그림: 두부 옆의 영수증 한 장 */
function ReceiptPaper() {
  const rows = [70, 52, 62, 44, 58]
  return (
    <div className="mb-[-8px] w-32 rotate-[-6deg] rounded-t-md bg-white px-3 pb-6 pt-3 shadow-[0_6px_18px_rgba(0,0,0,0.12)]">
      <div className="mx-auto mb-3 h-2 w-14 rounded-full bg-[#dcdcd8]" />
      {rows.map((w, i) => (
        <div key={i} className="mb-2 flex items-center justify-between gap-2">
          <span className="h-1.5 rounded-full bg-[#e4e4e0]" style={{ width: `${w}%` }} />
          <span className="h-1.5 w-5 rounded-full bg-[#c9c9c4]" />
        </div>
      ))}
      <div className="mt-3 flex justify-between border-t border-dashed border-[#dcdcd8] pt-2">
        <span className="h-2 w-8 rounded-full bg-[#111111]" />
        <span className="h-2 w-10 rounded-full bg-[#111111]" />
      </div>
    </div>
  )
}

const icon = { fill: 'none', stroke: 'currentColor', strokeLinecap: 'round', strokeLinejoin: 'round', 'aria-hidden': true } as const

const SearchIcon = () => (
  <svg width="22" height="22" viewBox="0 0 24 24" strokeWidth="2" className="shrink-0 text-[#8a8a85]" {...icon}>
    <circle cx="11" cy="11" r="7" />
    <path d="M20 20l-3.5-3.5" />
  </svg>
)
const CheckIcon = () => (
  <svg width="16" height="16" viewBox="0 0 24 24" strokeWidth="2.6" {...icon}>
    <path d="M5 12.5l4.5 4.5L19 7.5" />
  </svg>
)
const PlusIcon = () => (
  <svg width="20" height="20" viewBox="0 0 24 24" strokeWidth="2.2" {...icon}>
    <path d="M12 5v14M5 12h14" />
  </svg>
)

/**
 * 머리말 그림: 두부가 긴 영수증을 들고 읽는 모습. 영수증은 몸을 한 바퀴 감고 바닥에 끌리다 끝이 돌돌 말려 있다.
 * 옆에는 장 본 상자(양파·달걀)가 두부보다 작게 놓여 있다
 */
function TofuReading() {
  return (
    <svg viewBox="0 0 184 124" className="h-auto w-full" aria-hidden="true">
      <ellipse cx="96" cy="119" rx="82" ry="3.5" fill="rgba(0,0,0,0.09)" />
      {/* 몸 뒤로 지나가는 부분 (몸·다리에 가려진다) */}
      <ReceiptStrip d="M17 93 C 8 104, 44 107, 76 95" />
      {/* 두부 */}
      <path d="M20 50 l9 -10 h50 l-7 10 z" fill="#f1ece0" />
      <path d="M79 40 v48 l-7 9 v-47 z" fill="#e4dccb" />
      <rect x="20" y="50" width="52" height="47" rx="5" fill="#fbf8f1" stroke="#e4dccb" strokeWidth="2" />
      <path d="M34 97 v18 M58 97 v18" stroke="#1c1c1c" strokeWidth="3.5" strokeLinecap="round" />
      {/* 영수증을 내려다보는 눈과 오므린 입 */}
      <circle cx="38" cy="65" r="2.5" fill="#1c1c1c" />
      <circle cx="55" cy="65" r="2.5" fill="#1c1c1c" />
      <circle cx="46.5" cy="72" r="1.7" fill="none" stroke="#1c1c1c" strokeWidth="1.5" />
      {/* 손에서 몸 앞을 지나 옆으로 감기는 부분, 반대편에서 나와 바닥으로 끌리는 부분 */}
      <ReceiptStrip d="M46 80 C 36 84, 24 86, 15 95" />
      <ReceiptStrip d="M75 94 C 88 98, 80 112, 96 114 C 104 115, 110 113, 117 114" />
      {/* 바닥 끝에 돌돌 말린 부분 */}
      <circle cx="124" cy="108" r="9" fill="#ffffff" stroke="#d9cfb4" strokeWidth="1.5" />
      <path d="M124 108 m-4.5 0 a4.5 4.5 0 1 1 4.5 4.5 a2.5 2.5 0 1 1 -2.2 -3.2" fill="none" stroke="#c9b98c" strokeWidth="1.4" strokeLinecap="round" />
      {/* 영수증 위쪽을 잡은 두 팔 */}
      <path d="M21 69 q-7 9 22 10" stroke="#1c1c1c" strokeWidth="3.5" strokeLinecap="round" fill="none" />
      <path d="M71 69 q7 9 -21 10" stroke="#1c1c1c" strokeWidth="3.5" strokeLinecap="round" fill="none" />
      <GroceryBox />
    </svg>
  )
}

/** 장 본 상자: 안쪽 → 양파·달걀 → 앞면 순으로 그려 내용물이 상자에서 삐져나와 보이게 한다 */
function GroceryBox() {
  return (
    <g>
      {/* 열린 날개와 상자 안쪽 */}
      <path d="M142 95 l-6 -7 h8 z M180 95 l6 -7 h-8 z" fill="#e2c592" stroke="#c9a96e" strokeWidth="1.2" strokeLinejoin="round" />
      <rect x="142" y="93" width="38" height="5" fill="#c9a96e" />
      {/* 양파 */}
      <path d="M152 76 q2 -5 1 -9 M153 76 q4 -4 6 -6" stroke="#5f9b5a" strokeWidth="1.8" strokeLinecap="round" fill="none" />
      <path d="M153 76 c-8 1 -11 8 -9 14 c2 5 16 5 18 0 c2 -6 -1 -13 -9 -14 z" fill="#e7b46a" stroke="#c98f45" strokeWidth="1.2" />
      <path d="M153 78 q-4 6 -2 13 M154 78 q4 6 3 13" stroke="#c98f45" strokeWidth="0.9" fill="none" />
      {/* 달걀 두 알 */}
      <ellipse cx="168" cy="87" rx="5.2" ry="6.8" fill="#fffdf7" stroke="#e4dccb" strokeWidth="1.2" />
      <ellipse cx="175.5" cy="90" rx="4.8" ry="6.2" fill="#fbf3e4" stroke="#e4dccb" strokeWidth="1.2" />
      {/* 앞면 */}
      <rect x="141" y="95" width="40" height="22" rx="2" fill="#e9d0a0" stroke="#c9a96e" strokeWidth="1.2" />
      <path d="M153 101 h16" stroke="#c9a96e" strokeWidth="1.4" strokeLinecap="round" />
    </g>
  )
}

/** 영수증 띠 한 구간: 테두리 → 종이 → 글자 줄 */
function ReceiptStrip({ d }: { d: string }) {
  return (
    <>
      <path d={d} fill="none" stroke="#d9cfb4" strokeWidth="14" strokeLinejoin="round" />
      <path d={d} fill="none" stroke="#ffffff" strokeWidth="11" strokeLinejoin="round" />
      <path d={d} fill="none" stroke="#d8ca9f" strokeWidth="6" strokeDasharray="1.6 3.6" />
    </>
  )
}

/** 사진으로 담기 카드의 작은 영수증 그림 (아래가 톱니 모양) */
function MiniReceipt() {
  return (
    <svg width="34" height="42" viewBox="0 0 34 42" aria-hidden="true" className="shrink-0">
      <path d="M3 2h28v35l-3.5-3-3.5 3-3.5-3-3.5 3-3.5-3-3.5 3-3.5-3L3 37z" fill="#fff" stroke="#d9cfb4" strokeWidth="1.5" strokeLinejoin="round" />
      <path d="M9 10h16M9 16h12M9 22h14" stroke="#c9b98c" strokeWidth="2" strokeLinecap="round" />
      <path d="M9 29h7" stroke="#111" strokeWidth="2.4" strokeLinecap="round" />
    </svg>
  )
}
