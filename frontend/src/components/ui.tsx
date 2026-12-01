import type { ButtonHTMLAttributes, ReactNode } from 'react'
import { errorMessage } from './errors'

export function Button({
  variant = 'primary',
  className = '',
  ...props
}: ButtonHTMLAttributes<HTMLButtonElement> & { variant?: 'primary' | 'secondary' | 'danger' }) {
  const styles = {
    primary: 'bg-teal-700 text-white hover:bg-teal-800 disabled:bg-teal-700/50',
    secondary: 'bg-white text-slate-700 ring-1 ring-slate-300 hover:bg-slate-100',
    danger: 'bg-white text-red-700 ring-1 ring-red-300 hover:bg-red-50',
  }[variant]
  return (
    <button
      className={`min-h-11 shrink-0 whitespace-nowrap rounded-lg px-4 text-sm font-medium transition disabled:cursor-not-allowed ${styles} ${className}`}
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
