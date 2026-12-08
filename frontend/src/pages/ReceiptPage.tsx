import { useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useLocation, useNavigate, useParams } from 'react-router'
import { categoryLabels, unitLabels } from '../api/labels'
import { useConfirmReceipt, useReceipt, useRetryReceipt } from '../api/queries'
import type { Receipt } from '../api/types'
import { SubPage } from '../components/Layout'
import { Button, ErrorText } from '../components/ui'
import Tofu from '../home/Tofu'
import { loadIngredients } from '../items/commonItems'
import { receiptDrafts, type ReceiptHandoff } from '../items/receiptDrafts'

/** 인식 실패 사유(고정 코드)를 사용자 문구로. 모르는 코드는 일반 문구 */
const failureMessages: Record<string, string> = {
  NO_ITEMS: '영수증에서 품목을 찾지 못했어요. 밝은 곳에서 영수증 전체가 나오게 다시 찍어 주세요.',
  BUDGET_EXCEEDED: '이번 달 사진 인식 사용량을 다 썼어요. 재료를 직접 담아 주세요.',
  AI_REFUSED: '이 사진은 읽을 수 없었어요. 영수증만 나오게 다시 찍어 주세요.',
  IMAGE_MISSING: '사진이 지워져서 다시 읽을 수 없어요. 사진을 다시 올려 주세요.',
}
const NOT_RETRYABLE = ['IMAGE_MISSING']

const won = (value: number) => `${value.toLocaleString('ko-KR')}원`

export default function ReceiptPage() {
  const id = Number(useParams().id)
  const duplicate = (useLocation().state as { duplicate?: boolean } | null)?.duplicate === true
  const receipt = useReceipt(id)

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

function ReceiptBody({ receipt }: { receipt: Receipt }) {
  if (receipt.status === 'UPLOADED' || receipt.status === 'PARSING') {
    return (
      <div className="flex flex-col items-center py-10 text-center" role="status">
        <Tofu size={120} />
        <p className="mt-4 text-lg font-bold">두부가 영수증을 읽고 있어요</p>
        <p className="mt-1 text-sm text-[#6b6b66]">잠시만 기다려 주세요. 이 화면을 나가도 계속 읽어요.</p>
      </div>
    )
  }
  if (receipt.status === 'FAILED') return <Failed receipt={receipt} />

  return <ParsedReceipt receipt={receipt} />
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
          <ToAddItems receipt={receipt} selected={selected} count={count} />
        )}
        <Link to="/items/add" className="block py-2 text-center text-sm font-semibold underline">
          재료 직접 담기
        </Link>
      </div>
    </div>
  )
}

/**
 * 읽은 재료를 재료 담기 화면의 담은 목록으로 넘긴다. 그 화면에서 보관 위치·양·유통기한을 고치고 한 번에 담는다.
 * 보관 위치를 이름으로 찾으려고 공공데이터 재료 목록을 먼저 불러온다 (못 불러오면 분류로 정한다)
 */
function ToAddItems({ receipt, selected, count }: { receipt: Receipt; selected: ReadonlySet<number>; count: number }) {
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const [loading, setLoading] = useState(false)
  // 공공데이터 목록을 불러오는 동안 버튼을 막는다. 불러오고 나면 화면이 바뀐다
  const go = async () => {
    setLoading(true)
    const ingredients = await queryClient
      .fetchQuery({ queryKey: ['ingredients'], queryFn: loadIngredients, staleTime: Infinity })
      .catch(() => [])
    const handoff: ReceiptHandoff = {
      receiptId: receipt.id,
      version: receipt.version,
      storeName: receipt.storeName,
      drafts: receiptDrafts(receipt, ingredients, selected),
    }
    navigate('/items/add', { state: { receipt: handoff } })
  }
  return (
    <>
      <Button className="w-full" onClick={go} disabled={loading}>
        재료 {count}개 냉장고에 넣기
      </Button>
      <p className="text-center text-xs text-[#8a8a85]">다음 화면에서 보관 위치·양·유통기한을 고친 뒤 담아요.</p>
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
