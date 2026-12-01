import { TofuFace } from '../home/Tofu'

/** 글자 로고: 둥근 글씨(Jua) "냉큼 먹자" + 두부 얼굴. 읽는 이름은 글자만 */
export default function Wordmark({ size = 26 }: { size?: number }) {
  return (
    <span className="inline-flex items-center gap-1.5">
      <span className="font-jua leading-none tracking-[-0.02em]" style={{ fontSize: size }}>
        냉큼 먹자
      </span>
      <TofuFace size={Math.round(size * 1.05)} />
    </span>
  )
}
