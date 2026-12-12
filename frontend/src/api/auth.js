import { http } from './http'

export async function login(loginId, password) {
  const { data } = await http.post('/auth/login', { loginId, password }, { skipAuthRedirect: true })
  return data.data
}

export async function logout() {
  await http.post('/auth/logout', null, { skipAuthRedirect: true })
}

export async function fetchMe() {
  const { data } = await http.get('/auth/me', { skipAuthRedirect: true })
  return data.data
}
