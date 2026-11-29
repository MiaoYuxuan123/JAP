const TOKEN_KEY = 'jap_token'
const USER_KEY = 'jap_user'
const CREDENTIALS_KEY = 'jap_remembered_credentials'

function readUserFrom(storage) {
  try {
    return JSON.parse(storage.getItem(USER_KEY) || 'null')
  } catch {
    return null
  }
}

export function getToken() {
  return localStorage.getItem(TOKEN_KEY) || sessionStorage.getItem(TOKEN_KEY) || ''
}

export function hasPersistentSession() {
  return Boolean(localStorage.getItem(TOKEN_KEY))
}

export function getStoredUser() {
  return readUserFrom(localStorage) || readUserFrom(sessionStorage)
}

export function persistSession(token, user, rememberMe) {
  clearSession()
  const storage = rememberMe ? localStorage : sessionStorage
  storage.setItem(TOKEN_KEY, token)
  storage.setItem(USER_KEY, JSON.stringify(user))
}

export function clearSession() {
  localStorage.removeItem(TOKEN_KEY)
  localStorage.removeItem(USER_KEY)
  sessionStorage.removeItem(TOKEN_KEY)
  sessionStorage.removeItem(USER_KEY)
}

export function loadRememberedCredentials() {
  try {
    const raw = localStorage.getItem(CREDENTIALS_KEY)
    if (!raw) return null
    const data = JSON.parse(raw)
    if (!data || typeof data.username !== 'string') return null
    return {
      username: data.username,
      password: typeof data.password === 'string' ? data.password : ''
    }
  } catch {
    return null
  }
}

export function saveRememberedCredentials(username, password) {
  localStorage.setItem(CREDENTIALS_KEY, JSON.stringify({ username, password }))
}

export function clearRememberedCredentials() {
  localStorage.removeItem(CREDENTIALS_KEY)
}
