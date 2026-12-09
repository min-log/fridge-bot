import { useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef, useState } from 'react'
import { Link, useLocation, useNavigate, useParams } from 'react-router'
import { sendOnLeave } from '../api/client'
import { categoryLabels, unitLabels } from '../api/labels'
import { useConfirmReceipt, useReceipt, useRetryReceipt } from '../api/queries'
import type { ConfirmItem, Receipt } from '../api/types'
import { SubPage } from '../components/Layout'
import { Button, ErrorText } from '../components/ui'
import Tofu from '../home/Tofu'
import { loadIngredients } from '../items/commonItems'
import { addedQuantities } from '../items/itemChanges'
import { receiptDrafts } from '../items/receiptDrafts'

/** 인식 실패 사유(고정 코드)를 사용자 문구로. 모르는 코드는 일반 문구 */
const failureMessages: Record<string, string> = {
  NO_ITEMS: '영수증에서 품목을 찾지 못했어요. 밝은 곳에서 영수증 전체가 나오게 다시 찍어 주세요.',
  BUDGET_EXCEEDED: '이번 달 사진 인식 사용량을 다 썼어요. 재료를 직접 담아 주세요.',
  AI_REFUSED: '이 사진은 읽을 수 없었어요. 영수증만 나오게 다시 찍어 주세요.',
  IMAGE_MISSING: '사진이 지워져서 다시 읽을 수 없어요. 사진을 다시 올려 주세요.',
  CANCELLED: '읽는 중에 화면을 나가서 멈췄어요. 다시 읽기를 눌러 주세요.',
}
const NOT_RETRYABLE = ['IMAGE_MISSING']

const won = (value: number) => `${value.toLocaleString('ko-KR')}원`

export default function ReceiptPage() {
  const id = Number(useParams().id)
  const duplicate = (useLocation().state as { duplicate?: boolean } | null)?.duplicate === true
  const receipt = useReceipt(id)
  const status = receipt.data?.status
  useCancelOnLeave(id, status === 'UPLOADED' || status === 'PARSING')

  return (
    <SubPage title="사진으로 담기">
      {duplicate && (
        <p className="mb-3 rounded-xl bg-[#f4f4f2] px-3 py-2 text-sm text-[#4a4a46]">이미 올린 영수증이에요. 그때 읽은 결과를 보여 드려요.</p>
      )}
      {receipt.isPending && <p className="py-6 text-sm text-[#8a8a85]">불러오는 중…</p>}
      <ErrorText error={receipt.error} />
      {receipt.data && <ReceiptBody receipt={receipt.data} />}
    </SubPage>
  )
}

/** 같은 영수증 화면으로 곧바로 다시 들어오면(StrictMode의 다시 그리기 포함) 멈추기를 취소한다 */
const pendingCancels = new Map<number, number>()

/**
 * 읽는 중에 화면을 나가면 읽기를 멈춘다 (POST /cancel). 다른 화면으로 가도, 탭을 닫거나 새로 고쳐도 멈춘다.
 * 읽기가 끝난 뒤에 나가면 보내지 않는다
 */
function useCancelOnLeave(id: number, reading: boolean) {
  const queryClient = useQueryClient()
  const readingRef = useRef(reading)
  useEffect(() => {
    readingRef.current = reading
  }, [reading])

  useEffect(() => {
    window.clearTimeout(pendingCancels.get(id))
    pendingCancels.delete(id)
    const cancel = () => {
      if (!readingRef.current) return
      readingRef.current = false
      sendOnLeave('POST', `/api/receipts/${id}/cancel`)
      // 다시 들어오면 멈춘 상태를 새로 읽게 캐시를 버린다
      queryClient.removeQueries({ queryKey: ['receipt', id] })
    }
    window.addEventListener('pagehide', cancel)
    return () => {
      window.removeEventListener('pagehide', cancel)
      pendingCancels.set(id, window.setTimeout(cancel, 0))
    }
  }, [id, queryClient])
}

function ReceiptBody({ receipt }: { receipt: Receipt }) {
  if (receipt.status === 'UPLOADED' || receipt.status === 'PARSING') {
    return (
      <div className="flex flex-col items-center py-10 text-center" role="status">
        <Tofu size={120} />
        <p className="mt-4 text-lg font-bold">두부가 영수증을 읽고 있어요</p>
        <ReadingProgress since={receipt.createdAt} />
        <p className="mt-3 text-sm text-[#6b6b66]">다 읽을 때까지 이 화면에 있어 주세요. 나가면 읽기를 멈춰요.</p>
      </div>
    )
  }
  if (receipt.status === 'FAILED') return <Failed receipt={receipt} />

  return <ParsedReceipt receipt={receipt} />
}

/** 보통 읽는 데 걸리는 시간(초). 로컬 qwen2.5vl:3b가 43~55초였다 (docs/결과.md) */
const TYPICAL_SECONDS = 45

/**
 * 읽는 중임을 보여 주는 진행 막대. AI는 진행률을 알려 주지 않으므로 올린 뒤 지난 시간으로 어림한다.
 * 보통 시간에 약 80%가 되고, 결과가 오기 전에는 95%를 넘지 않는다 (다 찼는데 안 끝나 보이지 않게)
 */
function ReadingProgress({ since }: { since: string }) {
  const start = Date.parse(since)
  const [now, setNow] = useState(() => Date.now())
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(timer)
  }, [])
  // 서버와 기기 시계가 어긋나 음수가 되면 0초로 본다
  const seconds = Math.max(0, Math.floor((now - start) / 1000)) || 0
  const percent = Math.min(95, Math.round(100 * (1 - Math.exp((-1.6 * seconds) / TYPICAL_SECONDS))))
  const hint = seconds < TYPICAL_SECONDS ? '보통 1분 안에 끝나요' : '조금 더 걸리고 있어요'
  return (
    <div className="mt-5 w-full max-w-xs">
      <div
        className="h-2 overflow-hidden rounded-full bg-[#e6e6e1]"
        role="progressbar"
        aria-label="영수증 읽는 중"
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={percent}
      >
        <div className="h-full rounded-full bg-[#1a1a18] transition-[width] duration-1000 ease-linear" style={{ width: `${Math.max(percent, 3)}%` }} />
      </div>
      <p className="mt-2 text-xs text-[#8a8a85]">
        {seconds}초째 읽는 중 · {hint}
      </p>
    </div>
  )
}

/**
 * 읽은 품목마다 체크로 냉장고에 넣을지 고른다. 처음에는 모두 체크되어 있다.
 * AI가 먹는 것이 아니라고 본 품목(excluded)은 표시만 하고 고르는 건 사람이 한다. 작은 모델은 식재료도 자주 빼서다 (ADR 0023)
 */
function ParsedReceipt({ receipt }: { receipt: Receipt }) {
  const [selected, setSelected] = useState<ReadonlySet<number>>(() => new Set(receipt.items.map((i) => i.id)))
  const confirmed = receipt.status === 'CONFIRMED'
  const toggle = (id: number) =>
    setSelected((prev) => {
      const next = new Set(prev)
      if (next.has(id)) next.delete(id)
      else next.add(id)
      return next
    })
  const count = receipt.items.filter((i) => selected.has(i.id)).length
  return (
    <div>
      <div className="rounded-2xl bg-[#f4f4f2] p-4">
        <p className="font-bold">{receipt.storeName ?? '가게 이름 없음'}</p>
        <p className="text-sm text-[#6b6b66]">
          {receipt.purchasedOn ?? '구매일 모름'} · 품목 {receipt.items.length}개
          {receipt.totalAmount !== null && ` · 합계 ${won(receipt.totalAmount)}`}
        </p>
      </div>
      {receipt.totalMismatch && (
        <p role="alert" className="mt-3 rounded-xl bg-[#fff4e0] px-3 py-2 text-sm text-[#8a5300]">
          품목 금액 합({won(receipt.itemsTotal)})이 합계와 달라요. 빠지거나 잘못 읽은 품목이 있는지 확인해 주세요.
        </p>
      )}
      {!confirmed && <p className="mt-3 text-xs text-[#8a8a85]">냉장고에 넣지 않을 품목은 체크를 풀어 주세요.</p>}
      <ul className="mt-2" aria-label="읽은 품목">
        {receipt.items.map((item) => {
          const checked = selected.has(item.id)
          const row = (
            <>
              <span className="min-w-0 flex-1">
                <span className="block truncate font-semibold">
                  {item.name}
                  {item.excluded && <span className="ml-1.5 text-xs font-medium text-[#8a8a85]">식품 아닐 수 있음</span>}
                </span>
                <span className="block truncate text-xs text-[#8a8a85]">
                  {item.rawName} · {categoryLabels[item.category]}
                </span>
              </span>
              <span className="shrink-0 text-right text-sm">
                <span className="block">
                  {item.quantity}
                  {unitLabels[item.unit]}
                </span>
                <span className="block text-xs text-[#8a8a85]">{won(item.amount)}</span>
              </span>
            </>
          )
          return (
            <li key={item.id} className="border-b border-[#eeeeeb]">
              {confirmed ? (
                <div className="flex min-h-16 items-center gap-3">{row}</div>
              ) : (
                <label className={`flex min-h-16 cursor-pointer items-center gap-3 ${checked ? '' : 'opacity-50'}`}>
                  {row}
                  <input
                    type="checkbox"
                    className="size-5 shrink-0 accent-[#111]"
                    checked={checked}
                    onChange={() => toggle(item.id)}
                    aria-label={`${item.name} 냉장고에 넣기`}
                  />
                </label>
              )}
            </li>
          )
        })}
      </ul>
      <div className="mt-6 space-y-2">
        {receipt.status === 'CONFIRMED' ? (
          <p role="status" className="rounded-xl bg-[#f4f4f2] px-3 py-3 text-center text-sm font-semibold">
            냉장고에 넣고 지출로 기록한 영수증이에요
          </p>
        ) : count === 0 ? (
          <SpendingOnly receipt={receipt} />
        ) : (
          <ConfirmToFridge receipt={receipt} selected={selected} count={count} />
        )}
        <Link to="/items/add" className="block py-2 text-center text-sm font-semibold underline">
          재료 직접 담기
        </Link>
      </div>
    </div>
  )
}

/**
 * 체크한 품목을 바로 냉장고에 넣고 영수증을 지출로 확정한다. 구매일은 서버가 영수증 날짜로 정한다.
 * 보관 위치는 이름이 같은 재료에서, 유통기한은 서버가 추정한다. 고칠 것은 다음 화면(담은 재료)이나 냉장고에서 고친다.
 * 보관 위치를 이름으로 찾으려고 공공데이터 재료 목록을 먼저 불러온다 (못 불러오면 분류로 정한다)
 */
function ConfirmToFridge({ receipt, selected, count }: { receipt: Receipt; selected: ReadonlySet<number>; count: number }) {
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const confirm = useConfirmReceipt()
  const [loading, setLoading] = useState(false)
  const go = async () => {
    setLoading(true)
    const ingredients = await queryClient
      .fetchQuery({ queryKey: ['ingredients'], queryFn: loadIngredients, staleTime: Infinity })
      .catch(() => [])
    const requests: ConfirmItem[] = receiptDrafts(receipt, ingredients, selected).map(({ name, category, unit, location, quantity }) => ({
      name,
      category,
      unit,
      location,
      quantity,
    }))
    confirm.mutate(
      { id: receipt.id, version: receipt.version, items: requests },
      {
        // 뒤로 가기로 확정 전 영수증 화면에 돌아오지 않게 기록을 바꾼다 (다시 보내도 서버가 두 번 담지 않는다)
        onSuccess: (confirmed) =>
          navigate('/items/added', { replace: true, state: { items: confirmed.items, added: addedQuantities(confirmed.items, requests) } }),
        onSettled: () => setLoading(false),
      },
    )
  }
  return (
    <>
      <Button className="w-full" onClick={go} disabled={loading || confirm.isPending}>
        {loading || confirm.isPending ? '넣는 중…' : `재료 ${count}개 냉장고에 넣기`}
      </Button>
      <ErrorText error={confirm.error} />
      <p className="text-center text-xs text-[#8a8a85]">넣은 뒤에 보관 위치·양·유통기한을 고칠 수 있어요.</p>
    </>
  )
}

/** 냉장고에 넣을 품목을 하나도 고르지 않으면(생활용품만 산 영수증 등) 지출로만 확정한다 */
function SpendingOnly({ receipt }: { receipt: Receipt }) {
  const confirm = useConfirmReceipt()
  return (
    <>
      <Button className="w-full" onClick={() => confirm.mutate({ id: receipt.id, version: receipt.version, items: [] })} disabled={confirm.isPending}>
        지출로만 기록하기
      </Button>
      <ErrorText error={confirm.error} />
      <p className="text-center text-xs text-[#8a8a85]">냉장고에 넣을 품목을 고르지 않았어요. 지출로만 기록할 수 있어요.</p>
    </>
  )
}

function Failed({ receipt }: { receipt: Receipt }) {
  const retry = useRetryReceipt(receipt.id)
  const reason = receipt.failureReason ?? ''
  return (
    <div className="py-6 text-center">
      <p className="text-lg font-bold">영수증을 읽지 못했어요</p>
      <p className="mt-2 text-sm text-[#6b6b66]">{failureMessages[reason] ?? '읽다가 문제가 생겼어요. 다시 시도해 주세요.'}</p>
      <div className="mt-6 space-y-2">
        {!NOT_RETRYABLE.includes(reason) && reason !== 'BUDGET_EXCEEDED' && (
          <Button className="w-full" onClick={() => retry.mutate()} disabled={retry.isPending}>
            다시 읽기
          </Button>
        )}
        <ErrorText error={retry.error} />
        <Link to="/items/add" className="block py-2 text-sm font-semibold underline">
          재료 직접 담기
        </Link>
      </div>
    </div>
  )
}
