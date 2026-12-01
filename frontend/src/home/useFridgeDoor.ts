import { useCallback, useEffect, useRef, useState } from 'react'
import type { DoorPhase } from './tofuLines'

const reducedMotion = () => window.matchMedia?.('(prefers-reduced-motion: reduce)').matches ?? false

/** 두부가 걸어가서 문을 여는 순서. 목록은 'closed'가 아니면 바로 그린다 (움직임은 보기용) */
export function useFridgeDoor() {
  const [phase, setPhase] = useState<DoorPhase>('closed')
  const timers = useRef<number[]>([])

  const clear = useCallback(() => {
    timers.current.forEach((t) => window.clearTimeout(t))
    timers.current = []
  }, [])
  useEffect(() => clear, [clear])

  const open = useCallback(() => {
    clear()
    if (reducedMotion()) {
      setPhase('open')
      return
    }
    setPhase('walking')
    const steps: [number, DoorPhase][] = [
      [900, 'reaching'],
      [1300, 'opening'],
      [2200, 'open'],
    ]
    timers.current = steps.map(([ms, next]) => window.setTimeout(() => setPhase(next), ms))
  }, [clear])

  const close = useCallback(() => {
    clear()
    setPhase('closed')
  }, [clear])

  return { phase, isOpen: phase !== 'closed', open, close }
}
