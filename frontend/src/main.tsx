import { useEffect, useState, type FormEvent } from 'react'
import { createRoot } from 'react-dom/client'
import '@fontsource-variable/nunito'
import './style.css'
import { message, restore, signIn } from './api'
import { Friends, Pencil, ThemeSwitch, type ThemeProps } from './Art'
import { Planner } from './Planner'

function Auth({ theme, onLogin, onDemo, unavailable }: {
  theme: ThemeProps; onLogin: () => void; onDemo: () => void; unavailable: boolean
}) {
  const [signup, setSignup] = useState(false)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (busy) return
    const fields = new FormData(event.currentTarget)
    const email = String(fields.get('email')).trim()
    const password = String(fields.get('password'))
    const name = String(fields.get('displayName') ?? '').trim()
    if (signup && !name) return setError('Введите имя.')
    if (signup && [...password].length < 15) return setError('В пароле должно быть хотя бы 15 символов.')
    setError('')
    setBusy(true)
    try {
      await signIn(email, password, signup ? name : undefined)
      onLogin()
    } catch (e) {
      setError(message(e))
      setBusy(false)
    }
  }

  return <main className="welcome">
    <ThemeSwitch {...theme} />
    <div className="auth paper">
      <div className="cover">
        <h1>Дедлайн<br />и наказание</h1>
        <Pencil dark={theme.dark} />
        <Friends dark={theme.dark} />
      </div>
      <div className="switch">
        {['Вход', 'Регистрация'].map((text, i) => <button key={text} disabled={busy}
          aria-pressed={signup === !!i} onClick={() => { setSignup(!!i); setError('') }}>{text}</button>)}
      </div>
      <form method="post" onSubmit={submit}>
        {signup && <label>Имя<input name="displayName" autoComplete="name" required /></label>}
        <label>Почта<input name="email" type="email" autoComplete="username" required placeholder="name@example.com" /></label>
        <label>Пароль<input key={String(signup)} name="password" type="password" required
          autoComplete={signup ? 'new-password' : 'current-password'} placeholder={signup ? 'Минимум 15 символов' : ''} /></label>
        {error && <p className="error" role="alert">{error}</p>}
        <button type="submit" className="primary" disabled={busy}>{busy ? 'Секунду…' : signup ? 'Создать аккаунт' : 'Войти'}</button>
      </form>
      {unavailable && !error && <p className="error" role="status">Сервер недоступен. <button onClick={() => location.reload()}>Повторить</button></p>}
      <button className="demo-link" disabled={busy} onClick={onDemo}>Попробовать без входа<small>Демо без сохранения изменений</small></button>
    </div>
  </main>
}

function App() {
  const [mode, setMode] = useState<'loading' | 'guest' | 'demo' | 'user' | 'offline'>(location.hash === '#demo' ? 'demo' : 'loading')
  const [dark, setDark] = useState(() => {
    try {
      const preference = localStorage.getItem('theme')
      if (preference) return preference === 'dark'
    } catch { /* Хранилище отключено */ }
    return matchMedia('(prefers-color-scheme: dark)').matches
  })
  const theme = { dark, toggle: () => {
    try { localStorage.setItem('theme', dark ? 'light' : 'dark') } catch { /* Действует до перезагрузки */ }
    setDark(!dark)
  } }
  useEffect(() => {
    document.documentElement.dataset.theme = dark ? 'dark' : 'light'
    document.querySelector('meta[name=theme-color]')?.setAttribute('content', dark ? '#321e21' : '#fff6e8')
  }, [dark])

  useEffect(() => {
    const reset = () => setMode(current => current === 'demo' ? current : 'guest')
    window.addEventListener('session-end', reset)
    if (mode === 'loading') {
      restore().then(ok => setMode(ok ? 'user' : 'guest')).catch(() => setMode('offline'))
    }
    return () => window.removeEventListener('session-end', reset)
  }, [mode])

  if (mode === 'loading') return <main className="welcome" role="status">Открываем ежедневник…</main>
  if (mode === 'guest' || mode === 'offline') return <Auth theme={theme} unavailable={mode === 'offline'}
    onLogin={() => setMode('user')} onDemo={() => {
      history.replaceState(null, '', '#demo')
      setMode('demo')
    }} />
  return <Planner theme={theme} demo={mode === 'demo'} leaveDemo={() => {
    history.replaceState(null, '', location.pathname)
    setMode('loading')
  }} />
}

createRoot(document.getElementById('root')!).render(<App />)
