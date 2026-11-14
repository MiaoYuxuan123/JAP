<script setup>
defineProps({ name: { type: String, required: true }, size: { type: Number, default: 24 } })
</script>
<template>
  <svg :width="size" :height="size" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
    <template v-if="name === 'home'"><path d="m2.7 10.7 9.3-8 9.3 8"/><path d="M4.7 9.4V21h14.6V9.4M9.6 21v-7h4.8v7"/></template>
    <template v-else-if="name === 'book'"><path d="M12 20.7c-2.2-1.9-4.7-2.8-9-2.5V4.1c4.3-.3 6.8.6 9 2.5 2.2-1.9 4.7-2.8 9-2.5v16.1c-4.3-.3-6.8.6-9 2.5Z"/><path d="M12 6.6v14.1"/></template>
    <template v-else-if="name === 'document'"><path d="M5 2.7h10l4 4V21H5Z"/><path d="M15 2.7v4h4M8.5 11h7M8.5 14.7h7M8.5 18.4H14"/></template>
    <template v-else-if="name === 'pencil'"><path d="m4 16.7 11.9-11.9a2.1 2.1 0 0 1 3 3L7 19.7 3.3 20.7Z"/><path d="m13.7 7 3.3 3.3M3 21h18"/></template>
    <template v-else-if="name === 'cart'"><circle cx="9" cy="20" r="1"/><circle cx="19" cy="20" r="1"/><path d="M2 3h2.3l2.6 12.8h13l2-9.7H5"/></template>
    <template v-else-if="name === 'books'"><path d="M4 5.5 15.8 2l3.2 2-12 3.6L4 5.5Zm0 0V10l3 2 12-3.6V4M4 12.7l3 2L19 11M4 12.7v4.5l3 2L19 15.6v-4.5M7 12v2.7M7 19.2v-4.5"/></template>
    <template v-else-if="name === 'chat'"><path d="M4 4.5h16v12H9l-5 3v-15Z"/><path d="M8 10.5h.1M12 10.5h.1M16 10.5h.1"/></template>
    <template v-else-if="name === 'clock'"><circle cx="12" cy="12" r="9"/><path d="M12 7v5l3.5 2"/></template>
    <template v-else-if="name === 'group'"><circle cx="9" cy="8" r="3"/><path d="M2.5 19c.4-3.3 2.5-5 6.5-5s6.1 1.7 6.5 5H2.5ZM16 5.5a3 3 0 0 1 0 5.7M17 14c2.4.3 3.9 2 4.3 5H18"/></template>
    <template v-else-if="name === 'target'"><circle cx="12" cy="12" r="9"/><circle cx="12" cy="12" r="5"/><circle cx="12" cy="12" r="1"/></template>
    <template v-else-if="name === 'layers'"><path d="m12 2.5 9 5-9 5-9-5 9-5ZM3 12l9 5 9-5M3 16.5l9 5 9-5"/></template>
    <template v-else-if="name === 'warning'"><path d="m12 3 10 18H2L12 3Z"/><path d="M12 9v5M12 17.5h.1"/></template>
    <template v-else-if="name === 'check'"><circle cx="12" cy="12" r="9"/><path d="m7.5 12.3 3 3 6-6.2"/></template>
    <template v-else-if="name === 'chart'"><path d="M4 20V14M9.3 20V9M14.7 20V12M20 20V4"/></template>
    <template v-else-if="name === 'user'"><circle cx="12" cy="7.5" r="4"/><path d="M3.5 21c.7-5 3.5-7 8.5-7s7.8 2 8.5 7"/></template>
    <template v-else-if="name === 'scale'"><path d="M12 2v18M5 7h14M5 7 2.5 14h5L5 7Zm14 0-2.5 7h5L19 7ZM7 21h10"/></template>
  </svg>
</template>
