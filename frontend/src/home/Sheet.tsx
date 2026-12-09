import { useEffect, type ReactNode } from 'react'
import { createPortal } from 'react-dom'

/**
 * 화면 아래에서 올라오는 창. 바깥을 누르거나 Esc로 닫는다.
 * body에 바로 그린다. 냉장고 칸처럼 z-index·transform이 있는 요소 안에서 열려도 아래 버튼 줄에 가리지 않게
 */
export default function Sheet({
  title,
  subtitle,
  icon,
  onClose,
  children,
  footer,
  header,
  tone = 'white',
}: {
  title: string
  /** 제목 줄 대신 보여 줄 머리말 (닫기 버튼은 그대로). title은 화면 읽기용 이름으로 쓴다 */
  header?: ReactNode
  subtitle?: string
  icon?: ReactNode
  onClose: () => void
  children: ReactNode
  footer?: ReactNode
  tone?: 'white' | 'gray'
}) {
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && onClose()
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [onClose])

  return createPortal(
    <div className="fixed inset-0 z-30 flex items-end justify-center bg-black/25" onClick={onClose}>
      <div
        role="dialog"
        aria-modal="true"
        aria-label={title}
        className={`sheet-enter flex max-h-[85dvh] w-full max-w-lg flex-col rounded-t-3xl pb-[env(safe-area-inset-bottom)] ${
          tone === 'gray' ? 'bg-[#f4f4f2]' : 'bg-white'
        }`}
        onClick={(e) => e.stopPropagation()}
      >
        <div className="flex items-center gap-2.5 px-[18px] pb-3 pt-[18px]">
          {header ?? (
            <>
              {icon}
              <div className="min-w-0 flex-1">
                <h2 className="text-lg font-extrabold">{title}</h2>
                {subtitle && <p className="text-xs text-[#8a8a85]">{subtitle}</p>}
              </div>
            </>
          )}
          <button
            type="button"
            onClick={onClose}
            aria-label="닫기"
            className={`flex size-10 items-center justify-center rounded-xl ${tone === 'gray' ? 'bg-white' : 'bg-[#f4f4f2]'}`}
          >
            <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" aria-hidden="true">
              <path d="M6 6l12 12M18 6L6 18" />
            </svg>
          </button>
        </div>
        <div className="flex-1 overflow-y-auto px-4 pb-6">{children}</div>
        {footer}
      </div>
    </div>,
    document.body,
  )
}

/** 아직 만들지 않은 기능의 창: 무엇을 하게 될지만 알려 준다 */
export function ComingSoon({ lines }: { lines: string[] }) {
  return (
    <div className="space-y-3 rounded-2xl bg-[#f4f4f2] p-5">
      <p className="font-bold">준비 중이에요</p>
      <ul className="space-y-1.5 text-sm text-[#6b6b66]">
        {lines.map((l) => (
          <li key={l}>· {l}</li>
        ))}
      </ul>
    </div>
  )
}
