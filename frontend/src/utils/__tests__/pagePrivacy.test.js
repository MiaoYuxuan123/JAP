import { afterEach, describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { JSDOM, ResourceLoader } from 'jsdom'
import { updatePagePrivacy } from '../pagePrivacy'

afterEach(() => vi.unstubAllGlobals())
describe('recovery document resource loading', () => {
  it.each(['/verify-email', '/reset-password', '/VeRiFy-EmAiL', '/RESET-PASSWORD'])('loads the initial HTML at %s without requesting a third-party resource', path => {
    const fetched = []
    class CaptureResources extends ResourceLoader {
      fetch(url) { fetched.push(url); return null }
    }
    // Parse the actual entry HTML with a resource loader, before any component mounts.
    // Router tests separately exercise the real app startup/route hooks.
    const html = readFileSync('index.html', 'utf8')
    const dom = new JSDOM(html, { url: `https://platform.example${path}#token=${'A'.repeat(43)}`, resources: new CaptureResources(), runScripts: 'dangerously' })
    vi.stubGlobal('document', dom.window.document)
    expect(document.querySelector('meta[name="referrer"]').content).toBe('no-referrer')
    updatePagePrivacy(path)
    expect(fetched.filter(url => !url.startsWith('https://platform.example/'))).toEqual([])
    expect(document.querySelector('link[data-platform-fonts]')).toBeNull()
    dom.window.close()
  })
  it('retains existing login font styling while dropping the remote stylesheet on recovery navigation', () => {
    updatePagePrivacy('/login')
    expect(document.querySelector('link[data-platform-fonts]').href).toContain('fonts.googleapis.com')
    updatePagePrivacy('/verify-email')
    expect(document.querySelector('link[data-platform-fonts]')).toBeNull()
  })
})
