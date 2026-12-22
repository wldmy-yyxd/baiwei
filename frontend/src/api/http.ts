import axios from 'axios'
import { ElMessage } from 'element-plus'

const http = axios.create({ baseURL: '/api', timeout: 20000 })
http.interceptors.request.use(cfg => {
  const token = localStorage.getItem('bw_token')
  if (token) cfg.headers.Authorization = `Bearer ${token}`
  return cfg
})
http.interceptors.response.use(
  res => {
    const body = res.data
    if (body && typeof body === 'object' && 'code' in body) {
      if (body.code === 0) return body.data
      const err: any = new Error(body.message || '请求失败')
      err.code = body.code; err.data = body.data
      if (body.code === 401) handle401()
      else if (!res.config?.headers?.['X-Silent']) ElMessage.error(err.message)
      return Promise.reject(err)
    }
    return body
  },
  err => {
    const body = err.response?.data
    const msg = body?.message || err.message || '网络异常，请稍后重试'
    const e: any = new Error(msg); e.code = err.response?.status; e.data = body?.data
    if (err.response?.status === 401) handle401()
    else ElMessage.error(msg)
    return Promise.reject(e)
  }
)
function handle401() {
  localStorage.removeItem('bw_token'); localStorage.removeItem('bw_user')
  if (!location.pathname.startsWith('/login')) location.href = '/login?redirect=' + encodeURIComponent(location.pathname + location.search + location.hash)
}
export default http
