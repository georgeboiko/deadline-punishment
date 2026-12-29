import { Moon, Sun } from 'lucide-react'

export type ThemeProps = { dark: boolean; toggle: () => void }

export function ThemeSwitch({ dark, toggle }: ThemeProps) {
  const title = dark ? 'Светлая тема' : 'Тёмная тема'
  return <button type="button" className="theme icon" aria-label={title} title={title} onClick={toggle}>
    {dark ? <Sun /> : <Moon />}
  </button>
}

const nightArt = { day: 'night', happy: 'night-happy', thinking: 'night-thinking' }

export function Friends({ mood = 'day', dark }: { mood?: keyof typeof nightArt; dark: boolean }) {
  const art = dark ? nightArt[mood] : mood
  return <img className="friends" src={`/art/${art}.webp`} alt="" draggable="false" />
}

export function Pencil({ dark }: { dark: boolean }) {
  return <svg className="pencil" viewBox="0 0 202 65" fill="none" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    <g transform="rotate(31 43 34)" stroke="#542319" strokeWidth="2.3">
      <path d="M7 23 Q2 24 3 35 T9 45 L64 44 93 34 64 24Z" fill="#ffe5c0" />
      <path d="M7 23 Q2 24 3 35 T9 45 L67 44 Q63 40 68 39 Q61 34 67 31 Q62 27 66 24Z" fill="#e75447" />
      <path d="M19 24L19 44 14 44 14 24Z" fill="#fff1df" />
      <path d="M23 29H61" stroke="#ff9881" strokeWidth="2.8" />
      <path d="M22 39H61" stroke="#ac352e" strokeWidth="2" />
      <path d="M82 31L93 34 82 38Z" fill="#bd3731" />
    </g>
    {dark ? <g stroke="#ffce78" strokeWidth="3.6">
      <path d="M97 56h.3m26-16 2 13m-8-5 15-2m24-10h.2M177 12l4 24m-13-10 23-5" />
    </g> : <g stroke="#e34637">
      <path d="M91 56C151 59 176 7 155 10 Q146 11 141 23 C128 0 113 20 130 35 Q161 60 196 33" strokeWidth="3.4"/>
      <path d="M95 57C143 58 175 13 158 10 Q148 9 141 24 C128 3 115 20 131 34 Q163 58 196 32" strokeWidth="1.1"/>
    </g>}
  </svg>
}

export function Circle() {
  return <svg className="circle" viewBox="0 0 60 50" fill="none" aria-hidden="true" stroke="currentColor" strokeLinecap="round">
    <path d="M34 4C13 -2 -5 22 5 36S39 51 52 36 51 3 30 3" strokeWidth="2.8" />
    <path d="M28 6C-6 10 -8 48 28 47C64 46 68 12 39 5" strokeWidth="1.25" />
  </svg>
}
