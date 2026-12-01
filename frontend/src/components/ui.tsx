import type { ButtonHTMLAttributes, ReactNode } from 'react'
import { errorMessage } from './errors'

export function Button({
  variant = 'primary',
  className = '',
  ...props
}: ButtonHTMLAttributes<HTMLButtonElement> & { variant?: 'primary' | 'secondary' | 'danger' }) {
  const styles = {
    primary: 'bg-[#111111] text-white hover:bg-black disabled:bg-[#111111]/40',
    secondary: 'bg-white text-[#111111] ring-1 ring-[#dcdcd8] hover:bg-[#f4f4f2]',
    danger: 'bg-white text-red-700 ring-1 ring-red-300 hover:bg-red-50',
  }[variant]
  return (
    <button
      className={`min-h-11 shrink-0 whitespace-nowrap rounded-xl px-4 text-sm font-semibold transition disabled:cursor-not-allowed ${styles} ${className}`}
      {...props}
    />
  )
}

export function Field({ label, hint, children }: { label: string; hint?: string; children: ReactNode }) {
  return (
    <label className="block">
      <span className="mb-1 block text-sm font-medium text-slate-700">{label}</span>
      {children}
      {hint && <span className="mt-1 block text-xs text-slate-500">{hint}</span>}
    </label>
  )
}

export function ErrorText({ error }: { error: unknown }) {
  if (!error) return null
  return (
    <p role="alert" className="rounded-lg bg-red-50 px-3 py-2 text-sm text-red-700">
      {errorMessage(error)}
    </p>
  )
}

export function FullScreenMessage({ text }: { text: string }) {
  return <div className="flex min-h-dvh items-center justify-center text-slate-500">{text}</div>
}
