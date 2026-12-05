/**
 * 使用系统“另存为”对话框保存文件（支持时），否则回退为浏览器下载。
 * @returns {Promise<string>} 实际保存的文件名
 */
export async function saveBlobAs(blob, suggestedName, options = {}) {
  const {
    extension = '.zip',
    description = 'ZIP 压缩包',
    mimeType = 'application/zip',
    usePicker = true
  } = options
  const ext = extension.startsWith('.') ? extension : `.${extension}`
  const baseName = suggestedName || `download${ext}`
  const name = String(baseName).toLowerCase().endsWith(ext.toLowerCase())
    ? baseName
    : `${baseName}${ext}`

  if (usePicker && typeof window.showSaveFilePicker === 'function') {
    const handle = await window.showSaveFilePicker({
      suggestedName: name,
      types: [
        {
          description,
          accept: { [mimeType]: [ext] }
        }
      ]
    })
    const writable = await handle.createWritable()
    await writable.write(blob)
    await writable.close()
    return handle.name || name
  }

  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = name
  link.style.display = 'none'
  document.body.appendChild(link)
  link.click()
  link.remove()
  URL.revokeObjectURL(url)
  return name
}
