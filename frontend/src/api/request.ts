/**
 * API 请求封装：API_BASE 与后端控制器前缀 /api/plugin/dnf_tw 对齐。
 * token 优先取 Wujie 注入的 props.auth.token，其次同源 localStorage。
 */
export interface ApiResponse<T> {
  code: number
  message: string
  data: T
  timestamp: number
}

export const API_BASE = '/api/plugin/dnf_tw'

export function authHeaders(): Record<string, string> {
  const token = getAuthToken()
  const headers: Record<string, string> = { 'Content-Type': 'application/json' }
  if (token) headers['Authorization'] = `Bearer ${token}`
  return headers
}

export async function parseResult<T>(response: Response): Promise<T> {
  if (!response.ok) throw new Error(`HTTP error! status: ${response.status}`)
  const result: ApiResponse<T> = await response.json()
  if (result.code !== 200) throw new Error(result.message || 'Request failed')
  return result.data
}

function getAuthToken(): string | null {
  try {
    const wujieProps = (window as any)?.$wujie?.props
    const wujieToken = wujieProps?.auth?.token || wujieProps?.token
    if (typeof wujieToken === 'string' && wujieToken) {
      return wujieToken
    }
  } catch { /* ignore */ }
  try {
    const ls = localStorage.getItem('token')
    if (ls) return ls
  } catch { /* ignore */ }
  return null
}

async function request<T>(url: string, options?: RequestInit): Promise<T> {
  const token = getAuthToken()
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    ...(options?.headers as Record<string, string> | undefined)
  }
  if (token && !headers['Authorization']) {
    headers['Authorization'] = `Bearer ${token}`
  }

  const response = await fetch(`${API_BASE}${url}`, { headers, ...options })
  if (!response.ok) {
    throw new Error(`HTTP error! status: ${response.status}`)
  }

  const result: ApiResponse<T> = await response.json()
  if (result.code !== 200) {
    throw new Error(result.message || 'Request failed')
  }
  return result.data
}

export function get<T>(url: string, params?: Record<string, any>): Promise<T> {
  const queryString = params
    ? '?' + new URLSearchParams(
        Object.entries(params).reduce((acc, [key, value]) => {
          if (value !== undefined && value !== null && value !== '') {
            acc[key] = String(value)
          }
          return acc
        }, {} as Record<string, string>)
      ).toString()
    : ''
  return request<T>(`${url}${queryString}`)
}

export function post<T>(url: string, data?: any): Promise<T> {
  return request<T>(url, {
    method: 'POST',
    body: data ? JSON.stringify(data) : undefined
  })
}

export function put<T>(url: string, data?: any): Promise<T> {
  return request<T>(url, {
    method: 'PUT',
    body: data ? JSON.stringify(data) : undefined
  })
}

export function del<T>(url: string): Promise<T> {
  return request<T>(url, { method: 'DELETE' })
}

export default { get, post, put, del }
