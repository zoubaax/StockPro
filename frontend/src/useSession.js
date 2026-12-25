import { useEffect, useState } from 'react'
import { loadSession } from './session'

const failures = { 401: 'anonymous', 403: 'forbidden' }

export function useSession() {
  const [session, setSession] = useState({ status: 'loading' })
  const [revision, setRevision] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    loadSession(controller.signal).then(data => {
      if (!controller.signal.aborted) setSession({ status: 'ready', ...data })
    }).catch(error => {
      if (!controller.signal.aborted) setSession({ status: failures[error.status] ?? 'error' })
    })
    return () => controller.abort()
  }, [revision])

  useEffect(() => {
    function resume(event) {
      if (event.persisted || document.visibilityState === 'visible') setRevision(n => n + 1)
    }
    document.addEventListener('visibilitychange', resume)
    window.addEventListener('pageshow', resume)
    return () => {
      document.removeEventListener('visibilitychange', resume)
      window.removeEventListener('pageshow', resume)
    }
  }, [])

  function refresh() {
    setSession(previous => previous.status === 'ready'
      ? { ...previous, refreshing: true } : { status: 'loading' })
    setRevision(n => n + 1)
  }

  return { session, refresh }
}
