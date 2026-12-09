import type { ReactNode } from 'react'
import { TofuFace } from '../home/Tofu'

/** 대화 화면(메뉴 추천 받기, 오늘 뭐 해먹지?)의 말풍선 */
export function UserBubble({ text }: { text: string }) {
  return (
    <div className="flex justify-end">
      <p className="max-w-[80%] rounded-2xl rounded-br-md bg-[#111111] px-4 py-2.5 text-white">{text}</p>
    </div>
  )
}

export function TofuBubble({ children, label }: { children: ReactNode; label?: string }) {
  return (
    <div className="flex items-start gap-2">
      <span className="shrink-0" aria-hidden="true">
        <TofuFace size={32} />
      </span>
      <div className="min-w-0 max-w-[85%] space-y-3 rounded-2xl rounded-tl-md bg-white px-4 py-3 ring-1 ring-[#eeeeeb]" aria-label={label}>
        {children}
      </div>
    </div>
  )
}
