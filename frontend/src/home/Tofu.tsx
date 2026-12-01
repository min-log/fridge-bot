import type { DoorPhase } from './tofuLines'

/** 냉큼 먹자 캐릭터 두부. 걷기·팔 뻗기는 CSS 클래스로 움직인다 (index.css) */
export default function Tofu({ phase, size = 140, className }: { phase?: DoorPhase; size?: number; className?: string }) {
  const walking = phase === 'walking'
  const reaching = phase === 'reaching' || phase === 'opening'
  return (
    <svg
      className={className ?? (walking ? 'tofu tofu-walk' : 'tofu tofu-idle')}
      width={size}
      height={(size * 180) / 140}
      viewBox="0 0 140 180"
      aria-hidden="true"
    >
      <ellipse cx="62" cy="174" rx="40" ry="5" fill="rgba(0,0,0,0.12)" />
      <path d="M24 84 l12 -14 h70 l-10 14 z" fill="#f1ece0" />
      <path d="M106 70 v70 l-10 12 v-68 z" fill="#e4dccb" />
      <rect x="24" y="84" width="72" height="68" rx="6" fill="#fbf8f1" stroke="#e4dccb" strokeWidth="2" />
      <path d="M26 112 q-14 10 -10 26" stroke="#1c1c1c" strokeWidth="4" strokeLinecap="round" fill="none" />
      <path
        className="tofu-arm"
        style={{ transform: reaching ? 'rotate(-60deg)' : 'rotate(0deg)' }}
        d="M100 108 q16 8 14 26"
        stroke="#1c1c1c"
        strokeWidth="4"
        strokeLinecap="round"
        fill="none"
      />
      <path className="tofu-leg tofu-leg-a" d="M46 152 v16" stroke="#1c1c1c" strokeWidth="4" strokeLinecap="round" />
      <path className="tofu-leg tofu-leg-b" d="M76 152 v16" stroke="#1c1c1c" strokeWidth="4" strokeLinecap="round" />
      <g className="tofu-eye">
        <circle cx="48" cy="114" r="4" fill="#1c1c1c" />
        <circle cx="72" cy="114" r="4" fill="#1c1c1c" />
      </g>
      <path d="M54 126 q6 5 12 0" stroke="#1c1c1c" strokeWidth="3" strokeLinecap="round" fill="none" />
    </svg>
  )
}

/** 대화창 머리 등에 쓰는 작은 두부 얼굴 */
export function TofuFace({ size = 34 }: { size?: number }) {
  return (
    <svg width={size} height={size} viewBox="20 64 92 96" aria-hidden="true">
      <rect x="24" y="84" width="72" height="68" rx="6" fill="#fbf8f1" stroke="#e4dccb" strokeWidth="3" />
      <path d="M24 84 l12 -14 h70 l-10 14 z" fill="#f1ece0" />
      <path d="M106 70 v70 l-10 12 v-68 z" fill="#e4dccb" />
      <circle cx="48" cy="114" r="5" fill="#1c1c1c" />
      <circle cx="72" cy="114" r="5" fill="#1c1c1c" />
      <path d="M54 128 q6 5 12 0" stroke="#1c1c1c" strokeWidth="3.5" strokeLinecap="round" fill="none" />
    </svg>
  )
}
