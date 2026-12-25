import { useState } from 'react'
import { useSession } from './useSession'
import { routes, signOut } from './session'
import { roles, metrics } from './roles'
import Depot from './Depot'
import Articles from './catalog/Articles'
import Receptions from './receiving/Receptions'
import Orders from './orders/Orders'
import Waves from './orders/Waves'
import Packing from './orders/Packing'
import Shipments from './orders/Shipments'
import Suppliers from './procurement/Suppliers'
import Locations from './catalog/Locations'
import './App.css'
import './workspace.css'

function Brand() {
  return <div className="brand">
    <svg viewBox="0 0 36 36" width="36" height="36" aria-hidden="true">
      <path fill="#ff713e" d="M18 1 35 10 18 19 1 10Z"/>
      <path fill="currentColor" d="M1 14 16 22V35L1 27ZM35 14 20 22V35L35 27Z"/>
    </svg>StockPro
  </div>
}

function SignOut() {
  const [busy, setBusy] = useState(false)
  async function logout() {
    setBusy(true)
    try { await signOut() }
    catch { window.location.assign(routes.logout) }
  }
  return <button className="secondary" disabled={busy} onClick={logout}>
    {busy ? 'Signing out…' : 'Sign out'}
  </button>
}

function Welcome({ status, refresh }) {
  const messages = {
    anonymous: new URLSearchParams(window.location.search).get('login') === 'expired'
      ? ['Sign in again', 'Your sign-in session expired. Start a new sign-in from this tab.']
      : ['Welcome back', 'Sign in with your organization’s account to open your StockPro dashboard.'],
    forbidden: ['Access unavailable', 'Your account needs a StockPro role and a linked user profile. Contact your administrator.'],
    error: ['Connection interrupted', 'We couldn’t reach your workspace. Check your connection and try again.'],
    loading: ['Opening StockPro…', 'Checking your session.'],
  }
  const [title, description] = messages[status]
  return <main className="welcome">
    <div className="intro">
      <div className="eyebrow">Warehouse management</div>
      <h1>{title}</h1>
      <p>{description}</p>
      {status === 'anonymous' && <>
        <a className="primary" href={routes.login}>Sign in with Keycloak <span aria-hidden="true">→</span></a>
        <small>Use your StockPro username and password on the next page.</small>
      </>}
      {status === 'error' && <button className="primary" onClick={refresh}>Try again</button>}
      {status === 'forbidden' && <SignOut />}
    </div>
    <div className="scene"><Depot /></div>
  </main>
}

function Overview({ session, refresh, access }) {
  const { overview, identity, refreshing } = session
  const role = roles[overview.role]
  if (!role) return <Welcome status="forbidden" refresh={refresh} />
  const counts = Object.keys(metrics).filter(key => Object.hasOwn(overview.counts, key))
  return <>
    <div className="hero">
      <div><div className="eyebrow">{role.name} dashboard</div>
        <h1>{role.title}</h1><p>{role.description}</p>
      </div>
      <Depot />
    </div>
    <div className="refresh-row">
      <button className="refresh" onClick={refresh} disabled={refreshing}>
        <span aria-hidden="true">↻</span> {refreshing ? 'Refreshing…' : 'Refresh'}
      </button>
    </div>
    {access ? <section className="panel">
      <h2>Account access</h2>
      <dl>
        <div><dt>StockPro account</dt><dd>#{identity.id}</dd></div>
        <div><dt>Assigned roles</dt><dd>{identity.roles.map(key => roles[key]?.name ?? key).join(', ')}</dd></div>
        <div><dt>Access scope</dt><dd>{role.scope}</dd></div>
        <div><dt>Sign-in provider</dt><dd>Keycloak</dd></div>
      </dl>
    </section> : <>
      {counts.length > 0 && <section className="metrics" aria-label="Current totals">
        {counts.map(key => <div className="panel" key={key}>
          <span>{metrics[key]}</span><strong>{overview.counts[key].toLocaleString()}</strong>
        </div>)}
      </section>}
      <div className="details">
        <section className="panel"><h2>Role responsibilities</h2>
          <ul>{role.areas.map(area => <li key={area}>{area}</li>)}</ul>
        </section>
        <section className="panel"><h2>{role.scope}</h2>
          {overview.role === 'ACHETEUR' ? <p>Open Suppliers to manage contacts and purchase prices.</p> : overview.assignments.length > 0
            ? <ul>{overview.assignments.map((name, i) => <li key={i}>{name}</li>)}</ul>
            : <p>{counts.length ? 'This overview includes all registered warehouses and clients.'
              : 'There are no operational records available for this role yet.'}</p>}
        </section>
      </div>
    </>}
  </>
}

const icons = {
  Overview: 'M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h7v7h-7z',
  Articles: 'M12 2 2 7v10l10 5 10-5V7L12 2Zm0 20V12L2 7m10 5 10-5M7 4.5l10 5',
  Receptions: 'M3 4h18v16H3z M12 4v10m-4-4 4 4 4-4M7 17h10',
  Shipments: 'M2 17V5h12v12H8 M14 9h4l4 5v3h-2 M14 17h2 M8 17a2 2 0 1 1-4 0 2 2 0 0 1 4 0 M20 17a2 2 0 1 1-4 0 2 2 0 0 1 4 0',
  Packing: 'M3 7l9-5 9 5v10l-9 5-9-5z M3 7l9 5 9-5 M12 12v10 M8 5l9 5',
  'Picking waves': 'M9 5h11v16H4V5h3m1-2h8v4H8z M8 12l2 2 5-5 M8 17h8',
  'Outbound orders': 'M3 4h18v16H3z M12 16V8m-4 4 4-4 4 4',
  Suppliers: 'M3 10v11h18V10M2 10l3-7h14l3 7M2 10h20M9 21v-7h6v7',
  Locations: 'M3 21V7l9-5 9 5v14H3Zm4 0V10h10v11M7 14h10M7 17h10',
  'My access': 'M12 12a5 5 0 1 0 0-10 5 5 0 0 0 0 10ZM3 22a9 8 0 0 1 18 0',
}

function Dashboard({ session, refresh }) {
  const role = session.overview.role
  const [page, setPage] = useState('Overview')
  const [open, setOpen] = useState(false)
  const pages = ['Overview']
  if (['ADMIN', 'CHEF_ENTREPOT', 'CLIENT'].includes(role)) pages.push('Articles')
  if (['ADMIN', 'CHEF_ENTREPOT'].includes(role)) pages.push('Locations')
  if (['ADMIN', 'CHEF_ENTREPOT', 'PREPARATEUR'].includes(role)) pages.push('Receptions')
  if (['CHEF_ENTREPOT', 'PREPARATEUR'].includes(role)) pages.push('Picking waves', 'Packing')
  if (role === 'CLIENT') pages.push('Outbound orders')
  if (['CHEF_ENTREPOT', 'CLIENT'].includes(role)) pages.push('Shipments')
  if (role === 'ACHETEUR') pages.push('Suppliers')
  pages.push('My access')

  function navigate(next) {
    setOpen(false)
    setPage(next)
    if (next === 'Overview') refresh()
  }

  return <div className="workspace">
    <button className="menu-toggle" aria-expanded={open} aria-controls="navigation"
      onClick={() => setOpen(!open)}>{open ? '× Close' : '☰ Menu'}</button>
    <aside id="navigation" className={open ? 'open' : ''}>
      <Brand />
      <nav aria-label="Workspace">{pages.map(name =>
        <button key={name} aria-current={page === name ? 'page' : undefined} onClick={() => navigate(name)}>
          <svg aria-hidden="true" viewBox="0 0 24 24"><path d={icons[name]} /></svg>{name}
        </button>)}</nav>
      <div className="account"><strong>{roles[role]?.name}</strong>
        <small>Account #{session.identity.id}</small>
        <SignOut />
      </div>
    </aside>
    {open && <button className="shade" aria-label="Dismiss menu" onClick={() => setOpen(false)} />}
    <main>
      {page === 'Articles' ? <Articles role={role} /> :
        page === 'Receptions' ? <Receptions role={role} /> :
        page === 'Shipments' ? <Shipments role={role} /> :
        page === 'Packing' ? <Packing role={role} /> :
        page === 'Picking waves' ? <Waves role={role} /> :
        page === 'Outbound orders' ? <Orders /> :
        page === 'Suppliers' ? <Suppliers /> :
        page === 'Locations' ? <Locations role={role} /> :
          <Overview session={session} refresh={refresh} access={page === 'My access'} />}
    </main>
  </div>
}

export default function App() {
  const { session, refresh } = useSession()
  if (session.status === 'ready') {
    return <Dashboard key={session.identity.id + session.overview.role} session={session} refresh={refresh} />
  }
  return <div className="shell">
    <header><Brand /><span className="header-note">Operations portal</span></header>
    <Welcome status={session.status} refresh={refresh} />
    <footer>StockPro <span>Warehouse management system</span></footer>
  </div>
}
