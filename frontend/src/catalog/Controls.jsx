import { useEffect, useRef, useState } from 'react'

export function Modal({ title, close, children }) {
  const dialog = useRef(null)
  useEffect(() => {
    const element = dialog.current
    element.showModal()
    return () => element.close()
  }, [])
  return <dialog ref={dialog} onCancel={close} aria-label={title}>
    <div className="heading"><h2>{title}</h2><button type="button" onClick={close} aria-label="Close">×</button></div>
    {children}
  </dialog>
}

export function SaveForm({ submit, label = 'Save', children }) {
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  async function save(event) {
    event.preventDefault()
    setBusy(true)
    setError('')
    try { await submit(new FormData(event.currentTarget)) }
    catch (e) { setError(e.message) }
    finally { setBusy(false) }
  }
  return <form onSubmit={save} className="editor">
    {children}
    {error && <p role="alert">{error}</p>}
    <button className="action" disabled={busy}>{busy ? 'Saving…' : label}</button>
  </form>
}

export function Field({ label, name, value, optional, type = 'text', ...props }) {
  return <label>{label}<input type={type} name={name} defaultValue={value ?? ''} required={!optional}
    min={type === 'number' ? 1 : undefined} {...props} /></label>
}

export function Pager({ page, more, change }) {
  if (!page && !more) return null
  return <div className="pager">
    <button type="button" disabled={!page} onClick={() => change(page - 1)}>← Previous</button>
    <small>Page {page + 1}</small>
    <button type="button" disabled={!more} onClick={() => change(page + 1)}>Next →</button>
  </div>
}

export function Status({ query }) {
  if (query.error) return <p role="alert">{query.error} <button type="button" onClick={query.reload}>Retry</button></p>
  if (!query.data) return <p role="status">Loading…</p>
  return null
}
