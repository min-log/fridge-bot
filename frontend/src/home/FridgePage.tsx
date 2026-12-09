import { useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef, useState, type CSSProperties, type ReactNode } from 'react'
import { Link, useNavigate } from 'react-router'
import { entries, locationLabels } from '../api/labels'
import { useItems, useMe, useTodayRecommendations } from '../api/queries'
import type { InventoryItem, Recommendation, StorageLocation } from '../api/types'
import { ErrorText } from '../components/ui'
import { resetFridgeChat } from '../chat/fridgeChat'
import { resetMenuChat } from '../menus/menuChat'
import Wordmark from '../components/Wordmark'
import ItemRow from './ItemRow'
import { itemLook } from './itemLook'
import SettingsSheet from './SettingsSheet'
import Tofu from './Tofu'
import { tofuBubble, URGENT_DAYS, type DoorPhase } from './tofuLines'
import { useFridgeDoor } from './useFridgeDoor'

type Panel = 'settings' | null

// 하단 버튼 영역 높이와 바닥 높이. 냉장고·두부·목록 위치를 모두 여기에 맞춘다
const BAR = '92px'
const FLOOR = `calc(${BAR} + 40px)`
// 목록은 처음에 화면 2/3쯤, 손잡이를 끝까지 올리면 전체 화면
const LIST_HEIGHT = '64dvh'
const FULL_HEIGHT = '100dvh'
// 손잡이를 이만큼(px) 넘게 끌면 크기를 바꾼다. 그보다 짧으면 누른 것으로 본다
const DRAG_SNAP = 40
const PEEK_DELAY_MS = 120
// 목록 높이가 바뀌는 시간 (transition duration-200과 맞춘다)
const SHRINK_MS = 200

export default function FridgePage() {
  const me = useMe()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const items = useItems()
  const door = useFridgeDoor()
  const [panel, setPanel] = useState<Panel>(null)
  const [tab, setTab] = useState<StorageLocation>('FRIDGE')
  const [expanded, setExpanded] = useState(false)
  const [drag, setDrag] = useState<{ startY: number; dy: number } | null>(null)
  // 두부는 목록 뒤에 있다. 목록이 올라오면 가려졌다가, 다 올라오면 목록 뒤에서 쏙 올라온다
  const [peek, setPeek] = useState<Peek | null>(null)
  const peekTimer = useRef<number | undefined>(undefined)
  useEffect(() => () => window.clearTimeout(peekTimer.current), [])
  const listHeight = expanded ? FULL_HEIGHT : LIST_HEIGHT
  const endDrag = () => {
    if (!drag) return
    const { dy } = drag
    setDrag(null)
    if (Math.abs(dy) < 6) expand(!expanded)
    else if (dy < -DRAG_SNAP) expand(true)
    else if (dy > DRAG_SNAP) expand(false)
  }
  // 전체 화면으로 올리면 두부는 사라진다. 다시 내리면 목록이 줄어든 뒤 목록 뒤에서 다시 쏙 올라온다
  const expand = (next: boolean) => {
    setExpanded(next)
    window.clearTimeout(peekTimer.current)
    if (next) setPeek('gone')
    else if (peek === 'gone') {
      setPeek('behind')
      peekTimer.current = window.setTimeout(() => setPeek((p) => (p === 'behind' ? 'up' : p)), SHRINK_MS + PEEK_DELAY_MS)
    }
  }
  const all = items.data ?? []
  const today = useTodayRecommendations().data ?? []
  const urgentCount = all.filter((i) => i.daysLeft <= URGENT_DAYS).length
  const close = () => setPanel(null)

  return (
    <div className="relative mx-auto h-dvh max-w-lg overflow-hidden bg-[#f3f3f1]">
      <div className="absolute inset-x-0 bottom-0 bg-[#e9e9e6] shadow-[0_-1px_0_#dcdcd8]" style={{ height: FLOOR }} />

      <Fridge items={all.filter((i) => i.location === 'FRIDGE')} open={door.phase === 'opening' || door.phase === 'open'} onOpen={door.open} />

      <header className="absolute inset-x-0 top-0 z-10 grid grid-cols-[1fr_auto] items-center gap-x-3 px-5 pt-[max(24px,env(safe-area-inset-top))]">
        <h1>
          <Wordmark size={26} />
        </h1>
        <p className="col-span-2 row-start-2 mt-1.5 truncate text-[13px] text-[#6b6b66]">
          {me.data?.household?.name} · 재료 {all.length}개
          {urgentCount > 0 && <span className="font-bold text-[#d93a3f]"> · 임박 {urgentCount}개</span>}
        </p>
        <nav className="flex gap-1.5" aria-label="바로가기">
          <IconButton label="재료 담기" onClick={() => navigate('/items/add')} icon={<PlusIcon />} />
          <IconButton label="찜한 레시피" onClick={() => navigate('/recipes/saved')} icon={<HeartIcon />} />
          <IconButton label="장보기 목록" onClick={() => navigate('/shopping')} icon={<CartIcon />} />
          <IconButton label="설정" onClick={() => setPanel('settings')} icon={<GearIcon />} />
        </nav>
        {!door.isOpen && today.length > 0 && <TodayPicks items={today} />}
      </header>

      {peek !== 'gone' && (
        <TofuWithBubble items={all} phase={door.phase} peek={door.isOpen ? (peek ?? 'hidden') : undefined} onTap={door.isOpen ? undefined : door.open} />
      )}
      {/* 목록 위에서 뛰는 두부의 그림자. 두부는 목록 뒤에 있어 그림자만 목록 위에 따로 그린다 (두부가 뜨면 작아진다) */}
      {door.isOpen && peek === 'up' && !expanded && !drag && (
        <span
          className="tofu-jump-shadow absolute z-[11] h-[7px] w-[54px] rounded-[50%] bg-black/20 blur-[1.5px]"
          style={{ left: 25, bottom: `calc(${LIST_HEIGHT} - 9px)` }}
          aria-hidden="true"
        />
      )}

      {door.isOpen && (
        <section
          aria-label="냉장고 목록"
          className={`sheet-enter-late absolute inset-x-0 bottom-0 z-10 flex flex-col bg-white shadow-[0_-1px_0_#e6e6e3,0_-20px_40px_-20px_rgba(0,0,0,0.2)] ${
            drag ? '' : 'transition-[height,border-radius] duration-200 ease-out'
          } ${expanded && !drag ? 'rounded-none pt-[env(safe-area-inset-top)]' : 'rounded-t-3xl'}`}
          style={{ height: drag ? `min(${FULL_HEIGHT}, calc(${listHeight} - ${drag.dy}px))` : listHeight }}
          onAnimationEnd={(e) => {
            if (e.target !== e.currentTarget) return
            // 가려진 채로 목록 끝 바로 아래로 옮긴 뒤, 위로 올라온다
            setPeek((p) => (p === 'gone' ? p : 'behind'))
            peekTimer.current = window.setTimeout(() => setPeek((p) => (p === 'gone' ? p : 'up')), PEEK_DELAY_MS)
          }}
        >
          {/* 손잡이: 끌어 올리면 전체 화면, 내리면 원래 크기. 눌러도 바뀐다 */}
          <button
            type="button"
            aria-label={expanded ? '목록 작게 보기' : '목록 크게 보기'}
            aria-expanded={expanded}
            onPointerDown={(e) => {
              e.currentTarget.setPointerCapture?.(e.pointerId)
              setDrag({ startY: e.clientY, dy: 0 })
            }}
            onPointerMove={(e) => drag && setDrag({ ...drag, dy: e.clientY - drag.startY })}
            onPointerUp={endDrag}
            onPointerCancel={() => setDrag(null)}
            // 키보드로 누를 때만 (포인터는 위에서 처리한다)
            onClick={(e) => e.detail === 0 && expand(!expanded)}
            className="flex h-7 w-full shrink-0 cursor-grab touch-none justify-center pt-2.5"
          >
            <span className="h-1 w-9 rounded-full bg-[#dcdcd8]" />
          </button>
          <div className="flex gap-[18px] border-b border-[#eeeeeb] px-[22px] pt-1" role="tablist" aria-label="보관 위치">
            {entries(locationLabels).map(([value, label]) => (
              <button
                key={value}
                type="button"
                role="tab"
                aria-selected={tab === value}
                onClick={() => setTab(value)}
                className={`pb-2.5 text-[15px] font-bold ${tab === value ? 'text-[#111111] shadow-[inset_0_-2px_0_#111111]' : 'text-[#a3a39e]'}`}
              >
                {label} {all.filter((i) => i.location === value).length}
              </button>
            ))}
            <span className="ml-auto self-center pb-2.5 text-xs text-[#8a8a85]">임박순</span>
          </div>
          <div className="flex-1 overflow-y-auto px-[22px]" style={{ paddingBottom: BAR }}>
            {items.isPending && <p className="py-6 text-sm text-[#8a8a85]">불러오는 중…</p>}
            <div className="pt-3">
              <ErrorText error={items.error} />
            </div>
            {items.data?.length === 0 && (
              <div className="py-8 text-center">
                <p className="text-[#6b6b66]">보관 중인 재료가 없어요.</p>
                <Link to="/items/add" className="mt-2 inline-block font-semibold underline">
                  재료 담기
                </Link>
              </div>
            )}
            {/* 서버가 유통기한이 가까운 순서로 준다 */}
            {all
              .filter((i) => i.location === tab)
              .map((item) => (
                <ItemRow key={item.id} item={item} />
              ))}
          </div>
        </section>
      )}

      <div className="absolute inset-x-4 z-20 flex gap-2.5" style={{ bottom: 'calc(18px + env(safe-area-inset-bottom))' }}>
        <button
          type="button"
          onClick={() => {
            setExpanded(false)
            window.clearTimeout(peekTimer.current)
            setPeek(null)
            if (door.isOpen) door.close()
            else door.open()
          }}
          className="flex h-14 flex-1 items-center justify-center gap-2 rounded-2xl bg-white text-[15px] font-bold ring-1 ring-[#dcdcd8]"
        >
          <FridgeIcon />
          {door.isOpen ? '냉장고 닫기' : '냉장고 열기'}
        </button>
        {door.isOpen ? (
          <button
            type="button"
            onClick={() => {
              resetFridgeChat(queryClient)
              navigate('/chat', { state: { start: 'fridge' } })
            }}
            className="flex h-14 flex-[1.25] items-center justify-center gap-2 rounded-2xl bg-[#111111] text-[15px] font-bold text-white"
          >
            <ChatIcon />
            오늘 뭐 해먹지?
          </button>
        ) : (
          <button
            type="button"
            onClick={() => {
              resetMenuChat(queryClient)
              navigate('/menus')
            }}
            className="flex h-14 flex-[1.25] items-center justify-center gap-2 rounded-2xl bg-[#111111] text-[15px] font-bold text-white"
          >
            <SparkleIcon />
            메뉴 추천 받기
          </button>
        )}
      </div>

      {panel === 'settings' && <SettingsSheet onClose={close} />}
    </div>
  )
}

/** 오늘 냉장고 재료로 받은 추천. 그날만 이름만 짧게 보이고, 누르면 레시피 (뒤로 가면 냉장고) */
function TodayPicks({ items }: { items: Recommendation[] }) {
  return (
    <section aria-label="오늘의 추천" className="col-span-2 row-start-3 mt-3 min-w-0">
      <p className="text-xs font-semibold text-[#8a8a85]">오늘의 추천</p>
      <ul className="-mx-5 mt-1.5 flex gap-1.5 overflow-x-auto px-5 pb-1 [scrollbar-width:none]">
        {items.map((item) => (
          <li key={item.recipeId} className="shrink-0">
            <Link
              to={`/recipes/${item.recipeId}`}
              aria-label={`${item.title} (${item.ingredientCount}개 중 ${item.ownedCount}개 있어요)`}
              className="block rounded-full bg-white px-3.5 py-1.5 text-sm font-semibold ring-1 ring-[#dcdcd8]"
            >
              {item.title}
            </Link>
          </li>
        ))}
      </ul>
    </section>
  )
}

/** 뒤에 서 있는 냉장고. 문을 누르면 두부가 걸어가 연다 */
function Fridge({ items, open, onOpen }: { items: InventoryItem[]; open: boolean; onOpen: () => void }) {
  const shelves = [items.slice(0, 3), items.slice(3, 6), items.slice(6, 9)]
  return (
    <div
      className="absolute aspect-[196/452] [perspective:1200px]"
      style={{ left: '41%', bottom: FLOOR, height: 'min(452px, calc(100dvh - 300px))' }}
      aria-hidden="true"
    >
      <div className="absolute -bottom-2.5 left-1.5 -right-8 h-[22px] rounded-[50%] bg-black/15 blur-md" />
      <div className="absolute -right-3 top-1.5 bottom-1.5 w-3.5 rounded-r-[10px] bg-gradient-to-b from-[#d9d9d5] to-[#bfbfba]" />
      <div className="fridge-panel absolute inset-0 rounded-[18px] shadow-[inset_0_0_0_1px_rgba(0,0,0,0.05)]" />
      <div className="fridge-grille absolute inset-x-2.5 bottom-0 h-4 rounded-b-xl" />

      <div className="fridge-panel absolute inset-x-0 top-0 h-[27%] rounded-t-[18px] rounded-b-[4px] shadow-[inset_0_-1px_0_#d6d6d2,0_2px_0_#e2e2df]">
        <span className="fridge-handle absolute left-3.5 top-[25%] h-1/2 w-[5px] rounded" />
        <span className="fridge-gloss absolute left-10 right-5 top-3.5 h-[25%] rounded-[10px]" />
      </div>

      <div
        className={`absolute inset-x-0 top-[28.3%] bottom-4 flex flex-col justify-between rounded-b-xl rounded-t px-3.5 pb-3 pt-5 transition-colors duration-500 ${
          open ? 'bg-gradient-to-b from-[#fffdf6] to-[#f1f6f8]' : 'bg-[#e2e2df]'
        }`}
        style={{ boxShadow: `inset 0 0 0 6px #ececea, inset 0 40px 60px ${open ? 'rgba(255,240,200,0.85)' : 'transparent'}` }}
      >
        {shelves.map((row, i) => (
          <div key={i} className="flex min-h-[26%] items-end justify-around overflow-hidden border-b-[3px] border-[#a0bec8]/50">
            {row.map((item) => {
              const look = itemLook(item.category)
              return (
                <span
                  key={item.id}
                  style={{ width: look.w, height: look.h, borderRadius: look.radius, background: look.color }}
                  className="shadow-[inset_-4px_0_6px_rgba(0,0,0,0.08)]"
                />
              )
            })}
          </div>
        ))}
      </div>

      <button
        type="button"
        tabIndex={-1}
        onClick={onOpen}
        disabled={open}
        className="fridge-panel fridge-door absolute inset-x-0 top-[28.3%] bottom-4 rounded-b-xl rounded-t shadow-[inset_0_1px_0_#ffffff,inset_0_0_0_1px_rgba(0,0,0,0.05),-5px_0_0_-2px_#dcdcd8]"
        style={{ transform: open ? 'rotateY(100deg)' : 'rotateY(0deg)', pointerEvents: open ? 'none' : 'auto' }}
      >
        <span className="fridge-handle absolute left-3.5 top-6 h-[45%] w-[5px] rounded" />
        <span className="fridge-gloss absolute left-10 right-5 top-4 h-[20%] rounded-xl" />
      </button>
    </div>
  )
}

/** 목록이 열린 동안 두부 자리: 목록에 가려짐 → 목록 끝 바로 아래(가려진 채) → 목록 뒤에서 올라옴 */
type Peek = 'hidden' | 'behind' | 'up' | 'gone'

/**
 * peek이 있으면(목록이 열림) 두부를 목록보다 뒤에 그려, 목록이 올라오면 가려진다.
 * 위쪽 공간이 좁아 이때는 두부를 작게 그리고, 올라온 뒤에만 말풍선을 보인다
 */
function TofuWithBubble({ items, phase, onTap, peek }: { items: InventoryItem[]; phase: DoorPhase; onTap?: () => void; peek?: Peek }) {
  const bubble = tofuBubble(items, phase)
  const small = peek === 'behind' || peek === 'up'
  const position: CSSProperties =
    peek === 'up'
      ? { left: 12, bottom: `calc(${LIST_HEIGHT} - 6px)` }
      : peek === 'behind'
        ? { left: 12, bottom: `calc(${LIST_HEIGHT} - 124px)` }
        : phase === 'closed'
          ? { left: 4, bottom: `calc(${FLOOR} - 6px)` }
          : { left: 'calc(41% - 110px)', bottom: `calc(${FLOOR} - 6px)` }
  const transition =
    peek === 'behind' ? 'none' : 'left 0.9s linear, bottom 0.45s cubic-bezier(0.3,1.3,0.5,1), width 0.3s, height 0.3s'

  return (
    <div
      className={`absolute ${peek ? 'z-[5]' : 'z-[15]'} ${small ? 'h-[116px] w-[90px]' : 'h-[180px] w-[140px]'}`}
      style={{ ...position, transition }}
    >
      {(peek === undefined || peek === 'up') && (
        <div
          className="absolute bottom-[calc(100%+10px)] left-1.5 w-max max-w-[230px] rounded-[14px] bg-[#111111] px-3.5 py-2.5 text-[13px] font-semibold leading-normal text-white"
          role="status"
        >
          {bubble.kind === 'urgent' ? (
            <>
              <span className="block text-xs font-medium text-[#a3a39e]">곧 먹어야 해요</span>
              <span className="mt-1 flex flex-wrap gap-x-2.5 gap-y-1">
                {bubble.items.map((i) => (
                  <span key={i.id} className="whitespace-nowrap">
                    <span>{i.name}</span> <span className={i.danger ? 'text-[#ff7a7e]' : 'text-[#ffc46b]'}>{i.badge}</span>
                  </span>
                ))}
              </span>
            </>
          ) : (
            <span>{bubble.text}</span>
          )}
          <span className="absolute -bottom-[5px] left-[30px] size-2.5 rotate-45 bg-[#111111]" />
        </div>
      )}
      <button type="button" tabIndex={-1} aria-hidden="true" onClick={onTap} className="absolute inset-0 cursor-pointer">
        {small ? <Tofu phase={phase} size={90} className={peek === 'up' ? 'tofu tofu-jump' : 'tofu'} /> : <Tofu phase={phase} />}
      </button>
    </div>
  )
}

function IconButton({ label, icon, onClick }: { label: string; icon: ReactNode; onClick: () => void }) {
  return (
    <button
      type="button"
      aria-label={label}
      onClick={onClick}
      className="flex size-10 items-center justify-center rounded-[14px] bg-white ring-1 ring-[#dcdcd8]"
    >
      {icon}
    </button>
  )
}

const svg = { width: 21, height: 21, viewBox: '0 0 24 24', fill: 'none', stroke: 'currentColor', strokeWidth: 1.9, strokeLinecap: 'round', strokeLinejoin: 'round', 'aria-hidden': true } as const

const PlusIcon = () => (
  <svg {...svg} strokeWidth={2.1}>
    <path d="M12 5v14M5 12h14" />
  </svg>
)
const HeartIcon = () => (
  <svg {...svg}>
    <path d="M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z" />
  </svg>
)
const CartIcon = () => (
  <svg {...svg}>
    <path d="M3 4h2l2.4 11.2a2 2 0 0 0 2 1.6h7.7a2 2 0 0 0 2-1.5L21 8H6" />
    <circle cx="10" cy="20" r="1.3" />
    <circle cx="17" cy="20" r="1.3" />
  </svg>
)
const GearIcon = () => (
  <svg {...svg}>
    <circle cx="12" cy="12" r="3" />
    <path d="M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z" />
  </svg>
)
const FridgeIcon = () => (
  <svg {...svg} width={20} height={20}>
    <rect x="5" y="2.5" width="14" height="19" rx="2.5" />
    <path d="M5 9.5h14M8.5 5.5v2M8.5 12.5v4" />
  </svg>
)
const SparkleIcon = () => (
  <svg {...svg} width={20} height={20} strokeWidth={2}>
    <path d="M12 3l1.8 4.7L18.5 9.5l-4.7 1.8L12 16l-1.8-4.7L5.5 9.5l4.7-1.8z" />
    <path d="M19 15l.8 2.2L22 18l-2.2.8L19 21l-.8-2.2L16 18l2.2-.8z" />
  </svg>
)
const ChatIcon = () => (
  <svg {...svg} width={20} height={20} strokeWidth={2}>
    <path d="M4 5h16v11H9l-5 4z" />
  </svg>
)
