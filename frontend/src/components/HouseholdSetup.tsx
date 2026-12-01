import { useState, type FormEvent } from 'react'
import { useCreateHousehold, useJoinHousehold } from '../api/queries'
import { Button, ErrorText, Field } from './ui'
import { inputClass } from './styles'
import { clearPendingInvite, getPendingInvite } from '../auth/pendingInvite'

export default function HouseholdSetup({ nickname }: { nickname: string }) {
  const [name, setName] = useState('우리 집')
  // 초대 링크로 들어왔으면 코드를 미리 채운다
  const [invited] = useState(() => getPendingInvite())
  const [code, setCode] = useState(invited ?? '')
  const create = useCreateHousehold()
  const join = useJoinHousehold()

  const onCreate = (e: FormEvent) => {
    e.preventDefault()
    create.mutate(name.trim())
  }
  const onJoin = (e: FormEvent) => {
    e.preventDefault()
    join.mutate(code.trim().toUpperCase(), { onSuccess: clearPendingInvite })
  }

  return (
    <div className="mx-auto max-w-lg space-y-8 px-4 py-10">
      <div>
        <h1 className="text-xl font-semibold">{nickname}님, 반가워요</h1>
        <p className="mt-1 text-sm text-slate-600">냉장고를 하나 만들어 시작하세요. 가족과 함께 쓰려면 초대 코드로 참여할 수 있어요.</p>
      </div>

      <form onSubmit={onCreate} className="space-y-3 rounded-xl bg-white p-4 shadow-sm ring-1 ring-slate-200">
        <h2 className="font-medium">새로 만들기</h2>
        <Field label="이름">
          <input className={inputClass} value={name} onChange={(e) => setName(e.target.value)} maxLength={50} required />
        </Field>
        <ErrorText error={create.error} />
        <Button type="submit" className="w-full" disabled={create.isPending || !name.trim()}>
          만들기
        </Button>
      </form>

      <form onSubmit={onJoin} className="space-y-3 rounded-xl bg-white p-4 shadow-sm ring-1 ring-slate-200">
        <h2 className="font-medium">초대 코드로 참여</h2>
        {invited && <p className="text-sm text-[#6b6b66]">초대 링크의 코드를 넣어 두었어요. 참여하기를 눌러 주세요.</p>}
        <Field label="초대 코드">
          <input
            className={`${inputClass} uppercase tracking-widest`}
            value={code}
            onChange={(e) => setCode(e.target.value)}
            maxLength={16}
            autoCapitalize="characters"
            required
          />
        </Field>
        <ErrorText error={join.error} />
        <Button type="submit" variant="secondary" className="w-full" disabled={join.isPending || !code.trim()}>
          참여하기
        </Button>
      </form>
    </div>
  )
}
