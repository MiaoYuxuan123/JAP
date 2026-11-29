export const isRecoveryPage = path => ['/verify-email', '/reset-password'].includes(path.replace(/\/$/, '').toLowerCase())

export function updatePagePrivacy(path) {
  let policy = document.querySelector('meta[name="referrer"]')
  if (!policy) { policy = document.createElement('meta'); policy.name = 'referrer'; document.head.append(policy) }
  policy.content = 'no-referrer'
  const fonts = document.querySelector('link[data-platform-fonts]')
  if (isRecoveryPage(path)) { fonts?.remove(); return }
  if (!fonts) {
    const link = document.createElement('link')
    link.rel = 'stylesheet'
    link.dataset.platformFonts = ''
    link.href = 'https://fonts.googleapis.com/css2?family=Noto+Serif+SC:wght@400;600;700;900&family=Noto+Sans+SC:wght@300;400;500;600;700&display=swap'
    document.head.append(link)
  }
}
