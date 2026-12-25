import { onScopeDispose, ref, shallowRef } from 'vue'
import client from '../api/client'

export function useTaskGuide() {
  const config = shallowRef(null)
  const legacy = ref(false)
  const error = ref('')
  const busy = ref(false)
  const attachment = ref(null)
  let request

  function close() {
    request?.abort()
    if (attachment.value?.url) URL.revokeObjectURL(attachment.value.url)
    request = null
    config.value = attachment.value = null
    legacy.value = busy.value = false
    error.value = ''
  }
  onScopeDispose(close)

  async function open({ kind, id }) {
    close()
    const base = { research: '/tasks', teaching: '/teaching/assignments', preview: '/configs/versions' }[kind]
    if (!base || !Number.isSafeInteger(Number(id)) || Number(id) < 1) return
    const path = base + '/' + Number(id) + (kind === 'preview' ? '' : '/guide')
    request = new AbortController()
    const options = { signal: request.signal, _silentError: true }
    busy.value = true
    try {
      const response = await client.get(path, options)
      if (options.signal.aborted) return
      legacy.value = response.source === 'legacy'
      if (legacy.value) return
      config.value = kind === 'preview' ? response : response.configSnapshot || response.config
      if (!config.value) throw new Error('未找到指南')
      const name = config.value.attachmentName
      if (name) {
        const blob = await client.get(path + '/attachment', { ...options, responseType: 'blob' })
        if (options.signal.aborted) return
        const pdf = /\.pdf$/i.test(name)
        const text = /\.txt$/i.test(name) ? await blob.text() : null
        if (options.signal.aborted) return
        const url = URL.createObjectURL(blob.slice(0, blob.size, pdf ? 'application/pdf' : 'application/octet-stream'))
        attachment.value = { name, pdf, text, url }
      }
    } catch (e) {
      if (!options.signal.aborted) error.value = config.value ? '指南附件加载失败' : '标注指南加载失败'
    } finally {
      if (!options.signal.aborted) busy.value = false
    }
  }
  return { open, close, config, legacy, busy, error, attachment }
}
