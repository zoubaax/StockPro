import { useState } from 'react'
import { api, useQuery } from '../catalog/api'

const series = [
  { key: 'pickedLines', label: 'Picked lines', color: '#215eab' },
  { key: 'putaways', label: 'Putaways', color: '#087966' },
  { key: 'shipments', label: 'Shipments', color: '#9c421c' },
]
const number = new Intl.NumberFormat(undefined, { maximumFractionDigits: 2 })
const panel = 'rounded-xl border border-slate-200 bg-white p-5'
const field = 'mt-1 block w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900'
const button = 'inline-flex items-center gap-2 rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm font-semibold text-slate-800 no-underline hover:bg-slate-50'

function Activity({ report }) {
  const { activity, from, to } = report
  if (!activity.length) return <p className="m-0 text-sm text-slate-600">No activity recorded during this period.</p>

  const dayMs = 86_400_000
  const days = (Date.parse(to) - Date.parse(from)) / dayMs + 1
  const entries = Object.fromEntries(activity.map(row => [row.date, row]))
  const max = Math.max(1, ...activity.flatMap(row => series.map(item => row[item.key])))
  const step = 670 / days
  const width = Math.min(15, step / 4)
  return <>
    <ul className="m-0 mb-3 flex list-none flex-wrap gap-x-5 gap-y-2 p-0 text-sm text-slate-700">
      {series.map(item => <li key={item.key} className="flex items-center gap-2">
        <span className="size-2.5 rounded-sm" style={{ backgroundColor: item.color }} />{item.label}
      </li>)}
    </ul>
    <svg className="block w-full" viewBox="0 0 730 205" role="img" aria-label="Daily picked lines, putaways and shipments">
      {[0, max].map(tick => {
        const y = 170 - tick / max * 150
        return <g key={tick}><line x1="40" x2="710" y1={y} y2={y} stroke="#d7dfe7" />
          <text x="33" y={y + 4} textAnchor="end" fontSize="12" fill="#465667">{tick}</text></g>
      })}
      {Array.from({ length: days }, (_, index) => {
        const date = new Date(Date.parse(from) + index * dayMs).toISOString().slice(0, 10)
        const row = entries[date]
        if (!row) return null
        return <g key={date}>
          <title>{date} · {series.map(item => `${item.label}: ${row[item.key]}`).join(' · ')}</title>
          {series.map((item, offset) => {
            const height = row[item.key] / max * 150
            return <rect key={item.key} x={40 + (index + 0.5) * step + (offset - 1.5) * width}
              y={170 - height} width={width} height={height} fill={item.color} />
          })}
        </g>
      })}
      <text x="40" y="191" fontSize="12" fill="#465667">{from}</text>
      {from !== to && <text x="710" y="191" fontSize="12" textAnchor="end" fill="#465667">{to}</text>}
    </svg>
    <details className="mt-3 text-sm text-slate-700">
      <summary className="cursor-pointer font-medium">View daily values</summary>
      <div className="mt-3 overflow-x-auto">
        <table>
          <thead><tr><th scope="col">Date</th>{series.map(item => <th scope="col" key={item.key}>{item.label}</th>)}</tr></thead>
          <tbody>{activity.map(row => <tr key={row.date}><th scope="row">{row.date}</th>
            {series.map(item => <td key={item.key}>{row[item.key]}</td>)}</tr>)}</tbody>
        </table>
      </div>
    </details>
  </>
}

function Download({ format, query, children }) {
  return <a className={button} href={`${api}warehouse-reports/${format}?${query}`} download>
    <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" aria-hidden="true">
      <path d="M12 3v12m-4-4 4 4 4-4M4 16v4h16v-4" />
    </svg>
    {children}
  </a>
}

function ReportFilters({ options }) {
  const [query, setQuery] = useState(() => new URLSearchParams({ from: options.from, to: options.to }).toString())
  const { data, error } = useQuery(`warehouse-reports?${query}`)
  const selectors = [
    { key: 'warehouse', label: 'Warehouse', rows: options.warehouses, all: 'All accessible warehouses' },
    { key: 'client', label: 'Client', rows: options.clients, all: 'All clients' },
    { key: 'family', label: 'Article family', rows: options.families, all: 'All families' },
  ]

  function apply(event) {
    event.preventDefault()
    const params = new URLSearchParams()
    for (const [key, value] of new FormData(event.currentTarget)) {
      if (value) params.set(key, value)
    }
    setQuery(params.toString())
  }

  return <div className="grid gap-5">
    <form className={`${panel} grid grid-cols-1 items-end gap-4 sm:grid-cols-2 xl:grid-cols-3`} onSubmit={apply}>
      {selectors.map(item => <label key={item.key} className="text-sm font-medium text-slate-700">{item.label}
        <select name={item.key} className={field}>
          <option value="">{item.all}</option>
          {item.rows.map(row => <option key={row.id} value={row.id}>{row.label}</option>)}
        </select>
      </label>)}
      <label className="text-sm font-medium text-slate-700">From
        <input className={field} name="from" type="date" defaultValue={options.from} max={options.to} required />
      </label>
      <label className="text-sm font-medium text-slate-700">Through
        <input className={field} name="to" type="date" defaultValue={options.to} max={options.to} required />
      </label>
      <button className="justify-self-start rounded-lg bg-slate-900 px-4 py-2 text-sm font-semibold text-white hover:bg-slate-700" type="submit">
        Apply filters
      </button>
    </form>
    {error && <p role="alert" className="m-0 text-sm text-red-700">{error}</p>}
    {!data && !error && <p role="status" className="m-0 text-sm text-slate-600">Loading report…</p>}
    {data && <>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="m-0 text-sm text-slate-600">{data.from} to {data.to} · {data.warehouse} · {data.client} · {data.family}</p>
        <div className="flex flex-wrap gap-2">
          <Download format="pdf" query={query}>Export PDF</Download>
          <Download format="xlsx" query={query}>Export Excel</Download>
        </div>
      </div>
      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
        {data.metrics.map(metric => <section key={metric.label} className={panel}>
          <h2 className="m-0 text-sm font-semibold text-slate-700">{metric.label}</h2>
          <p className="my-2 text-2xl font-semibold tracking-tight text-slate-900" aria-label={metric.value == null ? 'Unavailable' : undefined}>
            {metric.value == null ? '—' : `${number.format(metric.value)} ${metric.unit}`}
          </p>
          <p className="m-0 text-sm text-slate-600">{metric.definition}</p>
        </section>)}
      </div>
      <section className={panel}>
        <h2 className="m-0 mb-3 text-lg font-semibold text-slate-900">Daily warehouse activity</h2>
        <Activity report={data} />
      </section>
    </>}
  </div>
}

export default function WarehouseReports() {
  const { data, error } = useQuery('warehouse-reports/options')
  return <section className="grid gap-5">
    <h1 className="m-0">Warehouse reports</h1>
    {data ? <ReportFilters options={data} /> : error
      ? <p role="alert">{error}</p> : <p role="status">Loading report filters…</p>}
  </section>
}
