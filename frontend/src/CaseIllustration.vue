<script setup>
defineProps({ variant: { type: String, default: 'case' } })
</script>
<template>
  <svg v-if="variant === 'case'" class="hero-art" viewBox="0 0 190 190" xmlns="http://www.w3.org/2000/svg" role="img" aria-label="案例文书与天平插画">
    <defs><linearGradient id="caseTile" x1="0" y1="0" x2="1" y2="1"><stop stop-color="#d8eaff"/><stop offset="1" stop-color="#eaf4ff"/></linearGradient><filter id="artShadow"><feDropShadow dx="0" dy="7" stdDeviation="6" flood-color="#3777ad" flood-opacity=".16"/></filter></defs>
    <rect x="7" y="7" width="170" height="170" rx="42" fill="url(#caseTile)"/>
    <g filter="url(#artShadow)"><path d="M38 36c1-9 8-14 17-14h64l19 20v103c0 8-5 12-13 12H51c-11 0-17-6-16-16L38 36Z" fill="#f8fcff" stroke="#79add0" stroke-width="5"/><path d="M119 22v20h19" fill="#d4e9fb" stroke="#79add0" stroke-width="5" stroke-linejoin="round"/><path d="M57 62h49M57 79h61M57 96h56M57 113h39" stroke="#a4c7dd" stroke-width="7" stroke-linecap="round"/></g>
    <g transform="translate(95 105)" fill="none" stroke="#438cbd" stroke-width="4" stroke-linecap="round" stroke-linejoin="round" filter="url(#artShadow)"><path d="M43 0v56M14 13h59M14 13 3 45m11-32 11 32m48-32L62 45m11-32 11 32"/><path d="M1 45h26c-3 10-8 14-13 14S4 55 1 45Zm58 0h28c-3 10-8 14-14 14s-11-4-14-14Z" fill="#edf7ff"/><path d="M26 63h35"/></g>
  </svg>
  <svg v-else class="hero-art" viewBox="0 0 190 190" xmlns="http://www.w3.org/2000/svg" role="img" aria-label="批阅文书插画">
    <defs><linearGradient id="reviewTile" x1="0" y1="0" x2="1" y2="1"><stop stop-color="#dcecff"/><stop offset="1" stop-color="#eaf5ff"/></linearGradient><filter id="reviewShadow"><feDropShadow dx="0" dy="6" stdDeviation="5" flood-color="#346c9e" flood-opacity=".18"/></filter></defs>
    <rect x="7" y="7" width="170" height="170" rx="37" fill="url(#reviewTile)"/>
    <g transform="rotate(-5 81 94)" filter="url(#reviewShadow)"><rect x="34" y="33" width="105" height="125" rx="8" fill="#90bed7"/><rect x="40" y="28" width="105" height="125" rx="8" fill="#fbfeff" stroke="#83afcd" stroke-width="3"/><path d="M60 56h55M60 75h66M60 93h58" stroke="#a4cada" stroke-width="7" stroke-linecap="round"/><path d="m65 125 11-8 10 7 16-12" stroke="#e98338" stroke-width="4" stroke-linecap="round" stroke-linejoin="round"/></g>
    <g transform="rotate(36 146 121)" filter="url(#reviewShadow)"><rect x="139" y="95" width="14" height="54" rx="6" fill="#186a91"/><rect x="139" y="95" width="14" height="9" rx="4" fill="#4198ba"/><path d="M139 144h14l-7 15Z" fill="#22516c"/></g>
  </svg>
</template>
