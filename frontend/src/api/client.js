import axios from 'axios'
import { ElMessage } from 'element-plus'
import { clearSession, getToken } from '../utils/authStorage'
import { isRecoveryPage } from '../utils/pagePrivacy'

const client = axios.create({
    baseURL: '/api',
    timeout: 10000
})

const isRecoveryRequest = config => config?.method === 'post'
    && ['/auth/email/verify', '/auth/password/forgot', '/auth/password/reset'].includes(config.url)

// This page owns a token/id/role/lifecycle guard. Keep other endpoint behavior intact.
const isObsoleteMailSettingsRequest = config => ['/admin/mail-settings', '/admin/mail-settings/test'].includes(config?.url)
    && typeof config?._mailSettingsCurrent === 'function' && !config._mailSettingsCurrent()

function clearAuthAndRedirect(config) {
    // A delayed request from an earlier account must not invalidate the current one.
    // Recovery stays usable even when an already-inflight heartbeat rejects an old JWT.
    if (!config?._sessionToken || config._sessionToken !== getToken() || isRecoveryPage(window.location.pathname)) return
    clearSession()
    if (window.location.pathname !== '/login') {
        ElMessage.warning('登录已过期，请重新登录')
        window.location.assign('/login')
    }
}

client.interceptors.request.use((config) => {
    const anonymous = isRecoveryRequest(config)
    const token = anonymous ? '' : getToken()
    config._sessionToken = token
    if (token) config.headers.Authorization = `Bearer ${token}`
    return config
})

client.interceptors.response.use(
    (response) => {
        if (isObsoleteMailSettingsRequest(response.config)) return Promise.reject(new Error('邮件配置请求已失效'))
        const body = response.data
        if (body && typeof body.code === 'number' && body.code !== 200) {
            if (body.code === 401) {
                clearAuthAndRedirect(response.config)
                return Promise.reject(new Error(body.message || '未授权'))
            }
            // Public recovery forms own error display and ignore superseded link responses.
            if (!isRecoveryRequest(response.config) && !response.config?._silentError) ElMessage.error(body.message || '请求失败')
            return Promise.reject(new Error(body.message || '请求失败'))
        }
        return body?.data ?? body
    },
    (error) => {
        if (isObsoleteMailSettingsRequest(error.config)) return Promise.reject(error)
        const status = error.response?.status
        if (status === 401) {
            clearAuthAndRedirect(error.config)
            return Promise.reject(error)
        }
        const message = error.response?.data?.message || error.message || '网络异常'
        if (!isRecoveryRequest(error.config) && !error.config?._silentError) ElMessage.error(message)
        return Promise.reject(error)
    }
)

export default client
