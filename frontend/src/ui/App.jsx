import React, { useEffect, useMemo, useState } from 'react'

const AUTH_BASE = 'http://localhost:8081'
const MEMBER_BASE = 'http://localhost:8082'

function getToken() {
  return localStorage.getItem('accessToken')
}

function setToken(token) {
  localStorage.setItem('accessToken', token)
}

function clearToken() {
  localStorage.removeItem('accessToken')
}

export default function App() {
  const [email, setEmail] = useState('demo@example.com')
  const [password, setPassword] = useState('password')
  const [loginError, setLoginError] = useState('')
  const [me, setMe] = useState(null)
  const [loadingMe, setLoadingMe] = useState(false)
  const [saveStatus, setSaveStatus] = useState('')

  const token = useMemo(() => getToken(), [])

  async function login(e) {
    e.preventDefault()
    setLoginError('')
    setSaveStatus('')
    try {
      const res = await fetch(`${AUTH_BASE}/api/auth/login`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ email, password }),
      })
      if (!res.ok) {
        const text = await res.text()
        throw new Error(text || 'ログインに失敗しました')
      }
      const data = await res.json()
      setToken(data.accessToken)
      await loadMe()
    } catch (err) {
      setLoginError(err.message)
    }
  }

  async function loadMe() {
    setLoadingMe(true)
    setSaveStatus('')
    try {
      const t = getToken()
      if (!t) {
        setMe(null)
        return
      }
      const res = await fetch(`${MEMBER_BASE}/api/me`, {
        headers: { Authorization: `Bearer ${t}` },
      })
      if (!res.ok) {
        if (res.status === 401 || res.status === 403) {
          clearToken()
          setMe(null)
          return
        }
        throw new Error(await res.text())
      }
      setMe(await res.json())
    } finally {
      setLoadingMe(false)
    }
  }

  async function saveMe(e) {
    e.preventDefault()
    setSaveStatus('')
    const t = getToken()
    if (!t || !me) return
    const res = await fetch(`${MEMBER_BASE}/api/me`, {
      method: 'PUT',
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${t}`,
      },
      body: JSON.stringify({
        displayName: me.displayName,
        favoriteArtist: me.favoriteArtist || '',
      }),
    })
    if (!res.ok) throw new Error(await res.text())
    setMe(await res.json())
    setSaveStatus('保存しました')
  }

  function logout() {
    clearToken()
    setMe(null)
    setSaveStatus('')
    setLoginError('')
  }

  useEffect(() => {
    loadMe()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  return (
    <div className="page">
      <header className="header">
        <div className="brand">
          <div className="logo" />
          <div>
            <div className="title">推し活チケット</div>
            <div className="subtitle">ログイン / 会員管理（初期）</div>
          </div>
        </div>
        <div className="actions">
          {me ? (
            <button className="btn ghost" onClick={logout}>
              ログアウト
            </button>
          ) : null}
        </div>
      </header>

      <main className="main">
        {!me ? (
          <section className="card">
            <h2>ログイン</h2>
            <p className="muted">
              開発用デモ: <b>demo@example.com</b> / <b>password</b>
            </p>
            <form onSubmit={login} className="form">
              <label>
                <span>メール</span>
                <input
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="you@example.com"
                  autoComplete="email"
                />
              </label>
              <label>
                <span>パスワード</span>
                <input
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  type="password"
                  autoComplete="current-password"
                />
              </label>
              {loginError ? <div className="error">{loginError}</div> : null}
              <button className="btn primary" type="submit">
                ログイン
              </button>
            </form>
          </section>
        ) : (
          <section className="card">
            <div className="row">
              <h2>会員情報</h2>
              <button className="btn ghost" onClick={loadMe} disabled={loadingMe}>
                再読み込み
              </button>
            </div>
            <div className="kv">
              <div>
                <div className="k">ユーザーID</div>
                <div className="v mono">{me.userId}</div>
              </div>
              <div>
                <div className="k">作成日時</div>
                <div className="v mono">{new Date(me.createdAt).toLocaleString()}</div>
              </div>
            </div>

            <form onSubmit={saveMe} className="form">
              <label>
                <span>表示名</span>
                <input
                  value={me.displayName}
                  onChange={(e) => setMe({ ...me, displayName: e.target.value })}
                />
              </label>
              <label>
                <span>推し（アーティスト）</span>
                <input
                  value={me.favoriteArtist || ''}
                  onChange={(e) => setMe({ ...me, favoriteArtist: e.target.value })}
                  placeholder="例: My Oshi"
                />
              </label>
              {saveStatus ? <div className="ok">{saveStatus}</div> : null}
              <button className="btn primary" type="submit">
                保存
              </button>
            </form>
          </section>
        )}
      </main>

      <footer className="footer">
        <div className="muted">
          Auth: <span className="mono">{AUTH_BASE}</span> / Member:{' '}
          <span className="mono">{MEMBER_BASE}</span>
        </div>
      </footer>
    </div>
  )
}

