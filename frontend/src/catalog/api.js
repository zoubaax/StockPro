import { useEffect, useState } from 'react'

export const api = './api/v1/'
export async function request(path, { method = 'GET', body, signal } = {}) {
  const multipart = body instanceof FormData
  const headers = { Accept: 'application/json' }
  if (method !== 'GET') headers['X-StockPro-Request'] = '1'
  if (!multipart && body !== undefined) headers['Content-Type'] = 'application/json'
  const response = await fetch(multipart ? path : api + path, {
    method, headers, signal, cache: 'no-store', credentials: 'same-origin', redirect: 'error',
    body: multipart ? body : JSON.stringify(body),
  })
  if (response.status === 401) window.location.reload()
  if (!response.ok) {
    const error = await response.json().catch(() => null)
    const fallback = { 400: 'Check your input.', 403: 'Access denied.', 413: 'File too large.' }
    throw Object.assign(new Error(error?.message || fallback[response.status] || 'Request failed. Try again.'), { code: error?.code })
  }
  return response.status === 204 ? null : response.json()
}

export function useQuery(path) {
  const [revision, setRevision] = useState(0)
  const [result, setResult] = useState({})
  useEffect(() => {
    if (!path) return
    const controller = new AbortController()
    request(path, { signal: controller.signal })
      .then(data => setResult({ path, revision, data }))
      .catch(error => {
        if (!controller.signal.aborted) setResult({ path, revision, error: error.message })
      })
    return () => controller.abort()
  }, [path, revision])
  const current = result.path === path && result.revision === revision ? result : {}
  return { ...current, reload: () => setRevision(r => r + 1) }
}
