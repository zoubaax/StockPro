import Notifications from './notifications/Notifications'
import { useEffect, useState } from 'react'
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
import PurchaseOrders from './procurement/PurchaseOrders'
import Replenishment from './procurement/Replenishment'
import AuditLog from './admin/AuditLog'
import Administration from './admin/Administration'
import Delegations from './admin/Delegations'
import InventoryIntake from './inventory/InventoryIntake'
import AnomalyReview from './inventory/AnomalyReview'
import InventoryAlerts from './inventory/InventoryAlerts'
import Billing from './billing/Billing'
import WarehouseReports from './reports/WarehouseReports'
import DashboardChart from './DashboardChart'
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
        <a className="primary" href={routes.login} onClick={() => sessionStorage.setItem('stockpro.returnPage', window.location.pathname)}>Sign in with Keycloak <span aria-hidden="true">→</span></a>
        <small>Use your StockPro username and password on the next page.</small>
      </>}
      {status === 'error' && <button className="primary" onClick={refresh}>Try again</button>}
      {status === 'forbidden' && <SignOut />}
    </div>
    <div className="scene"><Depot /></div>
  </main>
}

const metricNotes = {
  users: 'Profiles linked to StockPro', clients: 'Registered organizations', warehouses: 'Across the platform',
  assigned: 'Available in your scope', zones: 'Across assigned warehouses', locations: 'Across assigned warehouses',
  articles: 'Active in your organization', units: 'Physical inventory', reserved: 'Held for outbound orders', orders: 'Submitted by your organization',
}
const metricMarks = { users: 'U', clients: 'C', warehouses: 'W', assigned: 'A', zones: 'Z', locations: 'L', articles: 'A', units: 'U', reserved: 'R', orders: 'O' }
const pageNotes = {
  Articles: 'Search stock, lots and documents', Locations: 'Review warehouse layout', Receptions: 'Inspect arrivals and putaway',
  'Picking waves': 'Coordinate warehouse picks', Packing: 'Review parcels and packing checks', Shipments: 'Track departures and delivery documents',
  'Outbound orders': 'Manage reservations and orders', Suppliers: 'Manage supplier catalogues', 'Purchase orders': 'Place orders and track deliveries',
  Replenishment: 'Review low stock and supplier proposals',
  'Audit log': 'Search and export administrative activity',
  'Warehouse reports': 'Review warehouse performance and export reports',
  Administration: 'Manage users, roles, clients and warehouses',
  Delegations: 'Grant temporary warehouse access',
  Inventory: 'Queue cycle counts and stock anomalies',
  'Anomaly review': 'Track issue decisions and resolution history',
  'Inventory alerts': 'Monitor count variances and cold storage',
  Billing: 'Manage invoices, payments and customs quotes',
}

function Overview({ session, refresh, access, pages, navigate }) {
  const { overview, identity, refreshing } = session
  const role = roles[overview.role]
  if (!role) return <Welcome status="forbidden" refresh={refresh} />
  const counts = Object.keys(metrics).filter(key => Object.hasOwn(overview.counts, key))
  const shortcuts = pages.filter(name => !['Overview', 'My access'].includes(name))
  const activityAvailable = overview.role === 'ADMIN' || overview.role === 'ACHETEUR' ||
    (overview.role === 'CLIENT' && identity.clientId != null) ||
    (['CHEF_ENTREPOT', 'PREPARATEUR'].includes(overview.role) && identity.warehouseIds?.length > 0)
  const scopeTitle = overview.role === 'CLIENT' ? 'Organization' :
    ['CHEF_ENTREPOT', 'PREPARATEUR'].includes(overview.role) ? 'Assigned warehouses' : 'Workspace scope'
  return <>
    <div className="overview-heading">
      <div><div className="eyebrow">Operations overview</div>
        <h1>{role.title}</h1><p>{role.description}</p>
      </div>
      <button className="overview-refresh" onClick={refresh} disabled={refreshing}>
        <span aria-hidden="true">↻</span>{refreshing ? 'Refreshing…' : 'Refresh overview'}
      </button>
    </div>
    {access ? <section className="panel">
      <div className="section-heading"><div><span className="section-kicker">Security</span><h2>Account access</h2></div></div>
      <dl>
        <div><dt>StockPro account</dt><dd>#{identity.id}</dd></div>
        <div><dt>Assigned roles</dt><dd>{identity.roles.map(key => roles[key]?.name ?? key).join(', ')}</dd></div>
        <div><dt>Access scope</dt><dd>{role.scope}</dd></div>
        <div><dt>Sign-in provider</dt><dd>Keycloak</dd></div>
      </dl>
    </section> : <>
      <section className="dashboard-stats" aria-label="Current totals">
        {counts.length > 0 ? counts.map(key => <article className="stat-card" key={key}>
          <div className="stat-card-top"><span>{metrics[key]}</span><span className="stat-mark" aria-hidden="true">{metricMarks[key]}</span></div>
          <strong>{overview.counts[key].toLocaleString()}</strong><small>{metricNotes[key]}</small>
        </article>) : <>
          <article className="stat-card"><div className="stat-card-top"><span>Access scope</span><span className="stat-mark">S</span></div>
            <strong className="stat-text">{role.scope}</strong><small>Based on your assigned StockPro role</small></article>
          <article className="stat-card"><div className="stat-card-top"><span>Available modules</span><span className="stat-mark">M</span></div>
            <strong>{shortcuts.length}</strong><small>Tools available in this workspace</small></article>
        </>}
      </section>
      {activityAvailable && <DashboardChart role={overview.role} />}
      <div className="overview-grid">
        <section className="panel scope-panel">
          <div className="section-heading"><div><span className="section-kicker">Access scope</span><h2>{scopeTitle}</h2></div>
            <span className="scope-badge">{role.scope}</span></div>
          {overview.assignments.length > 0 ? <ul className="assignment-list">
            {overview.assignments.map((name, index) => <li key={name}>
              <span className="assignment-index">{String(index + 1).padStart(2, '0')}</span><span>{name}</span>
              <span className="assignment-state"><i /> Active</span>
            </li>)}
          </ul> : <div className="scope-summary"><span className="scope-icon" aria-hidden="true">↗</span>
            <div><strong>{overview.role === 'ADMIN' ? 'Platform-wide view' : 'Role-based workspace'}</strong>
              <p>{overview.role === 'ADMIN' ? 'Your overview includes all registered clients and warehouses.'
                : 'Your access is limited to the responsibilities assigned to your role.'}</p></div>
          </div>}
        </section>
        <section className="panel shortcuts-panel">
          <div className="section-heading"><div><span className="section-kicker">Workspace</span><h2>Quick access</h2></div>
            <span className="shortcut-count">{shortcuts.length} modules</span></div>
          {shortcuts.length ? <div className="shortcut-list">{shortcuts.map(name =>
            <button className="shortcut-card" key={name} onClick={() => navigate(name)}>
              <span className="shortcut-icon"><svg aria-hidden="true" viewBox="0 0 24 24"><path d={icons[name]} /></svg></span>
              <span className="shortcut-copy"><strong>{name}</strong><small>{pageNotes[name]}</small></span>
              <span className="shortcut-arrow" aria-hidden="true">↗</span>
            </button>)}</div> : <p>No modules are currently assigned to this role.</p>}
        </section>
      </div>
    </>}
  </>
}

const icons = {
  Notifications: 'M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9M9 21h6',
  Overview: 'M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h7v7h-7z',
  Articles: 'M12 2 2 7v10l10 5 10-5V7L12 2Zm0 20V12L2 7m10 5 10-5M7 4.5l10 5',
  Receptions: 'M3 4h18v16H3z M12 4v10m-4-4 4 4 4-4M7 17h10',
  Shipments: 'M2 17V5h12v12H8 M14 9h4l4 5v3h-2 M14 17h2 M8 17a2 2 0 1 1-4 0 2 2 0 0 1 4 0 M20 17a2 2 0 1 1-4 0 2 2 0 0 1 4 0',
  Packing: 'M3 7l9-5 9 5v10l-9 5-9-5z M3 7l9 5 9-5 M12 12v10 M8 5l9 5',
  'Picking waves': 'M9 5h11v16H4V5h3m1-2h8v4H8z M8 12l2 2 5-5 M8 17h8',
  'Outbound orders': 'M3 4h18v16H3z M12 16V8m-4 4 4-4 4 4',
  Suppliers: 'M3 10v11h18V10M2 10l3-7h14l3 7M2 10h20M9 21v-7h6v7',
  'Purchase orders': 'M4 3h16v18H4z M8 8h8 M8 12h8 M8 16h5',
  Replenishment: 'M12 3v18 M3 12h18 M5 5l14 14 M19 5 5 19',
  'Audit log': 'M4 4h16v16H4z M8 8h8 M8 12h8 M8 16h5',
  'Warehouse reports': 'M4 4v16h16 M8 16v-4 M12 16V8 M16 16V5',
  Administration: 'M16 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2 M10 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8 M20 8v6 M17 11h6',
  Delegations: 'M16 3h5v5 M4 20 21 3 M8 3H3v5m18 8v5h-5 M3 8l5 5',
  Inventory: 'M3 4h18v16H3z M7 8h4v4H7z M14 8h3 M14 12h3 M7 16h10',
  'Anomaly review': 'M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18ZM12 7v6m0 4h.01',
  'Inventory alerts': 'M12 3v10m0 4h.01 M5.1 20h13.8L12 4 5.1 20Z',
  Billing: 'M4 3h16v18H4z M8 8h8 M8 12h8 M8 16h5',
  Locations: 'M3 21V7l9-5 9 5v14H3Zm4 0V10h10v11M7 14h10M7 17h10',
  'My access': 'M12 12a5 5 0 1 0 0-10 5 5 0 0 0 0 10ZM3 22a9 8 0 0 1 18 0',
}

function Dashboard({ session, refresh }) {
  const [unread, setUnread] = useState(0)
  const [revision, setRevision] = useState(0)
  useEffect(() => {
    let socket, retry, stopped = false
    const url = new URL('./notifications/live', window.location.href)
    url.protocol = url.protocol === 'https:' ? 'wss:' : 'ws:'
    async function connect() {
      try {
        const response = await fetch('./api/v1/notifications?size=1', { cache: 'no-store' })
        if (stopped || response.status === 401) return
        if (!response.ok) throw new Error()
        socket = new WebSocket(url)
        socket.onopen = socket.onmessage = () => setRevision(value => value + 1)
        socket.onclose = () => { if (!stopped) retry = setTimeout(connect, 5000) }
      } catch {
        if (!stopped) retry = setTimeout(connect, 5000)
      }
    }
    connect()
    return () => { stopped = true; clearTimeout(retry); socket?.close() }
  }, [])
  useEffect(() => {
    const controller = new AbortController()
    fetch('./api/v1/notifications?size=100', { signal: controller.signal, cache: 'no-store' })
      .then(response => response.ok ? response.json() : [])
      .then(rows => setUnread(rows.filter(item => !item.readAt).length))
      .catch(() => {})
    return () => controller.abort()
  }, [revision])
  const role = session.overview.role
  const [path, setPath] = useState(window.location.pathname)
  const [open, setOpen] = useState(false)
  const pages = ['Overview']
  if (['ADMIN', 'CHEF_ENTREPOT', 'CLIENT'].includes(role)) pages.push('Articles')
  if (['ADMIN', 'CHEF_ENTREPOT'].includes(role)) pages.push('Locations', 'Warehouse reports')
  if (role === 'CHEF_ENTREPOT') pages.push('Delegations')
  if (['ADMIN', 'CHEF_ENTREPOT', 'PREPARATEUR'].includes(role)) pages.push('Inventory')
  if (['ADMIN', 'CHEF_ENTREPOT', 'PREPARATEUR'].includes(role)) pages.push('Inventory alerts')
  if (['ADMIN', 'CLIENT', 'COMPTABLE', 'TRANSITAIRE'].includes(role)) pages.push('Billing')
  if (['ADMIN', 'CHEF_ENTREPOT'].includes(role)) pages.push('Anomaly review')
  if (['ADMIN', 'CHEF_ENTREPOT', 'PREPARATEUR'].includes(role)) pages.push('Receptions')
  if (['CHEF_ENTREPOT', 'PREPARATEUR'].includes(role)) pages.push('Picking waves', 'Packing')
  if (role === 'CLIENT') pages.push('Outbound orders')
  if (['CHEF_ENTREPOT', 'CLIENT'].includes(role)) pages.push('Shipments')
  if (role === 'ACHETEUR') pages.push('Suppliers', 'Purchase orders', 'Replenishment')
  if (role === 'ADMIN') pages.push('Administration', 'Audit log')
  pages.push('Notifications', 'My access')

  const urlFor = name => new URL(name === 'Overview' ? './' : name.toLowerCase().replaceAll(' ', '-'), window.location.href).pathname
  const page = pages.find(name => urlFor(name) === path) ?? 'Overview'

  useEffect(() => {
    function restore() {
      setOpen(false)
      setPath(window.location.pathname)
    }
    window.addEventListener('popstate', restore)
    return () => window.removeEventListener('popstate', restore)
  }, [])

  useEffect(() => {
    const pending = sessionStorage.getItem('stockpro.returnPage')
    sessionStorage.removeItem('stockpro.returnPage')
    const target = pages.find(name => urlFor(name) === pending)
    if (target && page === 'Overview') {
      window.history.replaceState(null, '', pending)
      setPath(pending)
    } else if (path !== urlFor(page)) {
      window.history.replaceState(null, '', urlFor(page))
      setPath(urlFor(page))
    }
  }, [path, role])

  function navigate(next) {
    setOpen(false)
    const target = urlFor(next)
    if (target !== path) window.history.pushState(null, '', target)
    setPath(target)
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
          {name === 'Notifications' && unread > 0 && <span className="ml-auto rounded-full bg-orange-100 px-2 py-0.5 text-xs text-orange-800">{unread}</span>}
        </button>)}</nav>
      {['ADMIN', 'CHEF_ENTREPOT', 'PREPARATEUR'].includes(role) &&
        <a className="mb-4 rounded-lg px-3 py-2 text-sm font-semibold text-slate-700 hover:bg-slate-100"
          href="./internal/receiving">Warehouse portal</a>}
      <div className="account"><strong>{roles[role]?.name}</strong>
        <small>Account #{session.identity.id}</small>
        <SignOut />
      </div>
    </aside>
    {open && <button className="shade" aria-label="Dismiss menu" onClick={() => setOpen(false)} />}
    <main>
      <div className="workspace-topbar">
        <div className="breadcrumb"><span>StockPro</span><span aria-hidden="true">/</span><strong>{page}</strong></div>
        <div className="topbar-account"><span className="session-indicator" />Signed in <span className="topbar-divider" />
          <strong>#{session.identity.id}</strong></div>
      </div>
      {page === 'Notifications' ? <Notifications revision={revision} onRead={() => setRevision(value => value + 1)} /> : page === 'Articles' ? <Articles role={role} /> :
        page === 'Receptions' ? <Receptions role={role} /> :
        page === 'Shipments' ? <Shipments role={role} /> :
        page === 'Packing' ? <Packing role={role} /> :
        page === 'Picking waves' ? <Waves role={role} /> :
        page === 'Outbound orders' ? <Orders /> :
        page === 'Suppliers' ? <Suppliers /> :
        page === 'Purchase orders' ? <PurchaseOrders /> :
        page === 'Replenishment' ? <Replenishment /> :
        page === 'Audit log' ? <AuditLog /> :
        page === 'Administration' ? <Administration /> :
        page === 'Delegations' ? <Delegations /> :
        page === 'Inventory' ? <InventoryIntake /> :
        page === 'Anomaly review' ? <AnomalyReview /> :
        page === 'Inventory alerts' ? <InventoryAlerts role={role} /> :
        page === 'Billing' ? <Billing role={role} /> :
        page === 'Warehouse reports' ? <WarehouseReports /> :
        page === 'Locations' ? <Locations role={role} /> :
          <Overview session={session} refresh={refresh} access={page === 'My access'} pages={pages} navigate={navigate} />}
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
