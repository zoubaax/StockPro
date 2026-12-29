import { useEffect, useState } from 'react'
import { request, useQuery } from '../catalog/api'

const button = 'inline-flex items-center gap-2 rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50 focus-visible:outline-2 focus-visible:outline-orange-500 disabled:opacity-50'
export default function Notifications({ revision, onRead }) {
  const [page, setPage] = useState(0)
  const [busy, setBusy] = useState(null)
  const [error, setError] = useState('')
  const query = useQuery(`notifications?page=${page}&size=25`)
  useEffect(() => { query.reload() }, [revision])
  useEffect(() => { const timer = setInterval(query.reload, 30000); return () => clearInterval(timer) }, [])
  async function read(id) {
    setBusy(id); setError('')
    try { await request(`notifications/${encodeURIComponent(id)}/read`, { method: 'PATCH' }); onRead() }
    catch (failure) { setError(failure.message) }
    finally { setBusy(null) }
  }
  return <section className="space-y-6">
    <div className="flex flex-wrap items-center justify-between gap-4">
      <div><h1 className="text-3xl font-semibold text-slate-900">Notifications</h1><p className="mt-2 text-sm text-slate-500">Warehouse alerts and parcel updates for your account.</p></div>
      <button className={button} onClick={query.reload}><svg aria-hidden="true" className="h-4 w-4 fill-none stroke-current" viewBox="0 0 24 24"><path d="M20 7v5h-5M20 12a8 8 0 1 0-2 5"/></svg>Refresh</button>
    </div>
    {(error || query.error) && <p role="alert">{error || query.error}</p>}
    {!query.data && !query.error && <p role="status">Loading notifications…</p>}
    {query.data && <div className="overflow-hidden rounded-xl border border-slate-200 bg-white">
      {!query.data.length ? <div className="p-10 text-center"><h2 className="font-semibold text-slate-800">No notifications here yet</h2><p className="mt-2 text-sm text-slate-500">New alerts appear automatically. Updates can take a few seconds.</p></div> :
        <ul className="list-none divide-y divide-slate-100 p-0">{query.data.map(item => <li key={item.id} className={`flex flex-wrap items-start justify-between gap-4 p-5 ${item.readAt ? '' : 'bg-orange-50/40'}`}>
          <div className="min-w-0 flex-1"><div className="flex items-center gap-2"><h2 className="text-base font-semibold text-slate-900">{item.title}</h2>{!item.readAt && <span className="rounded-full bg-orange-100 px-2 py-0.5 text-xs font-medium text-orange-800">Unread</span>}</div>
            <p className="mt-2 whitespace-pre-wrap break-words text-sm text-slate-600">{item.message}</p><time className="mt-3 block text-xs text-slate-500" dateTime={item.createdAt}>{new Date(item.createdAt).toLocaleString()}</time></div>
          {!item.readAt && <button className={button} disabled={busy===item.id} onClick={() => read(item.id)}><svg aria-hidden="true" className="h-4 w-4 fill-none stroke-current stroke-2" viewBox="0 0 24 24"><path d="m5 12 4 4L19 6"/></svg>{busy===item.id ? 'Saving…' : 'Mark as read'}</button>}
        </li>)}</ul>}
    </div>}
    <div className="flex items-center justify-between"><button className={button} disabled={!page} onClick={() => setPage(page-1)}>Previous</button><span className="text-sm text-slate-500">Page {page+1}</span><button className={button} disabled={!query.data || query.data.length<25} onClick={() => setPage(page+1)}>Next</button></div>
  </section>
}
