import type { SearchLink } from '../api/types'

/** 참고할 블로그 글 목록 (새 탭으로 연다) */
export function SearchLinks({ links }: { links: SearchLink[] }) {
  return (
    <ul aria-label="검색 결과" className="space-y-1.5">
      {links.map((link) => (
        <li key={link.url}>
          <a href={link.url} target="_blank" rel="noreferrer" className="block truncate text-sm font-semibold text-[#2b5fd9] underline">
            {link.title}
          </a>
        </li>
      ))}
    </ul>
  )
}
