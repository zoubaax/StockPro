// All requests share the deployed application origin and its HttpOnly session.
export const routes = { login: './login', logout: './logout', me: './api/v1/me' }

async function readJson(path, signal) {
  const response = await fetch(path, {
    signal, credentials: 'same-origin', cache: 'no-store', redirect: 'error',
    headers: { Accept: 'application/json' },
  })
  if (!response.ok) throw Object.assign(new Error('Session request failed'), { status: response.status })
  return response.json()
}

export async function loadSession(signal) {
  const identity = await readJson(routes.me, signal)
  const overview = await readJson(routes.me + '/dashboard', signal)
  if (!identity.roles.includes(overview.role) || overview.userId !== identity.id) {
    throw new Error('Session changed during refresh')
  }
  return { identity, overview }
}

export async function signOut() {
  const { csrf } = await readJson(routes.logout)
  // A top-level form POST lets the browser follow the provider's logout redirect.
  const form = document.createElement('form')
  form.method = 'post'
  form.action = routes.logout
  const token = document.createElement('input')
  token.type = 'hidden'
  token.name = 'csrf'
  token.value = csrf
  form.append(token)
  document.body.append(form)
  form.submit()
}
