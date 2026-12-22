<script setup>
import { computed } from 'vue'

const props = defineProps({
  seed: { type: String, default: 'user' },
  avatar: { type: String, default: '' },
  size: { type: Number, default: 32 }
})

const customImageSrc = computed(() => {
  const value = String(props.avatar || '').trim()
  if (/^data:image\/(png|jpeg|jpg|webp|gif);base64,/i.test(value)) return value
  if (/^(https?:\/\/|\/)/.test(value)) return value
  return ''
})

const idx = computed(() => {
  const presetMatch = String(props.avatar || '').trim().match(/^preset:([0-5])$/)
  if (presetMatch) return Number(presetMatch[1])
  const s = props.seed || 'user'
  let hash = 0
  for (let i = 0; i < s.length; i++) {
    hash = (hash * 31 + s.charCodeAt(i)) >>> 0
  }
  return hash % 6
})
</script>

<template>
  <span
    :style="{
      width: size + 'px',
      height: size + 'px',
      borderRadius: '999px',
      overflow: 'hidden',
      display: 'inline-block',
      flexShrink: 0
    }"
  >
    <img
      v-if="customImageSrc"
      :src="customImageSrc"
      alt=""
      style="width: 100%; height: 100%; object-fit: cover; display: block;"
    />
    <!-- 0: Blossom -->
    <svg v-else-if="idx === 0" viewBox="0 0 64 64" style="width: 100%; height: 100%; display: block;">
      <circle cx="32" cy="32" r="32" fill="#d2f3fc" />
      <path d="M0 50 Q20 38 40 48 T64 46 L64 64 L0 64 Z" fill="#1e8e3e" opacity="0.85" />
      <path d="M8 42 Q28 24 54 14" stroke="#5c4033" stroke-width="3" fill="none" stroke-linecap="round" />
      <circle cx="22" cy="30" r="5" fill="#ff8a80" />
      <circle cx="36" cy="22" r="5.5" fill="#ffab91" />
      <circle cx="48" cy="17" r="4.5" fill="#ff8a80" />
    </svg>
    <!-- 1: Mountain -->
    <svg v-else-if="idx === 1" viewBox="0 0 64 64" style="width: 100%; height: 100%; display: block;">
      <circle cx="32" cy="32" r="32" fill="#cde8f6" />
      <circle cx="48" cy="16" r="6" fill="#fdd663" />
      <polygon points="4,54 26,20 46,54" fill="#34a853" />
      <polygon points="24,54 44,24 62,54" fill="#1e8e3e" />
      <polygon points="26,20 20,30 32,30" fill="#ffffff" opacity="0.9" />
    </svg>
    <!-- 2: City Sunset -->
    <svg v-else-if="idx === 2" viewBox="0 0 64 64" style="width: 100%; height: 100%; display: block;">
      <circle cx="32" cy="32" r="32" fill="#fde293" />
      <circle cx="32" cy="26" r="12" fill="#f9ab00" />
      <rect x="10" y="30" width="12" height="28" fill="#1a73e8" />
      <rect x="24" y="22" width="14" height="36" fill="#174ea6" />
      <rect x="40" y="34" width="14" height="24" fill="#1967d2" />
      <path d="M0 52 Q16 48 32 52 T64 52 L64 64 L0 64 Z" fill="#aecbfa" />
    </svg>
    <!-- 3: Starry Night -->
    <svg v-else-if="idx === 3" viewBox="0 0 64 64" style="width: 100%; height: 100%; display: block;">
      <circle cx="32" cy="32" r="32" fill="#1a237e" />
      <circle cx="46" cy="18" r="7" fill="#fdd663" />
      <circle cx="18" cy="16" r="2" fill="#ffffff" />
      <circle cx="28" cy="24" r="1.5" fill="#ffffff" />
      <circle cx="14" cy="32" r="1.5" fill="#ffffff" />
      <path d="M0 50 Q24 40 44 48 T64 46 L64 64 L0 64 Z" fill="#3949ab" />
    </svg>
    <!-- 4: Ocean Sail -->
    <svg v-else-if="idx === 4" viewBox="0 0 64 64" style="width: 100%; height: 100%; display: block;">
      <circle cx="32" cy="32" r="32" fill="#e8f0fe" />
      <circle cx="18" cy="18" r="6" fill="#f9ab00" />
      <polygon points="32,14 32,42 48,42" fill="#1a73e8" />
      <polygon points="30,20 30,42 18,42" fill="#669df6" />
      <path d="M0 46 Q16 42 32 46 T64 46 L64 64 L0 64 Z" fill="#4285f4" />
    </svg>
    <!-- 5: Forest Aurora -->
    <svg v-else viewBox="0 0 64 64" style="width: 100%; height: 100%; display: block;">
      <circle cx="32" cy="32" r="32" fill="#0d652d" />
      <path d="M0 24 Q24 12 44 22 T64 16 L64 34 Q40 40 20 30 T0 36 Z" fill="#81c995" opacity="0.55" />
      <polygon points="10,56 22,28 34,56" fill="#137333" />
      <polygon points="32,56 44,24 56,56" fill="#1e8e3e" />
    </svg>
  </span>
</template>
