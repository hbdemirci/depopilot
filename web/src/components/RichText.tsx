import type { ReactNode } from 'react'

const BOLD = /\*\*([^*\n]+)\*\*/g

/**
 * Model yanıtındaki `**kalın**` işaretlerini `<strong>`'a çevirir. Başka Markdown ya da HTML yorumlanmaz:
 * metin React düğümü olarak kalır, satır sonlarını çağıran `whitespace-pre-wrap` ile korur.
 */
export function RichText({ text }: { text: string }) {
  const parts: ReactNode[] = []
  let last = 0
  for (const match of text.matchAll(BOLD)) {
    if (match.index > last) parts.push(text.slice(last, match.index))
    parts.push(<strong key={match.index}>{match[1]}</strong>)
    last = match.index + match[0].length
  }
  if (last < text.length) parts.push(text.slice(last))
  return <>{parts}</>
}
