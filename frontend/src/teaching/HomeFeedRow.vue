<script setup>
import { computed } from 'vue'

const dateFormatter = new Intl.DateTimeFormat('sv-SE', {
  timeZone: 'Asia/Shanghai',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit'
})

function formatDate(value) {
  const normalized = String(value).replace(' ', 'T')
  const date = new Date(/(?:Z|[+-]\d{2}:?\d{2})$/i.test(normalized) ? normalized : normalized + '+08:00')
  return Number.isNaN(date.getTime()) ? '' : dateFormatter.format(date)
}

const props = defineProps({
  title: String,
  category: String,
  detail: String,
  time: String,
  timeLabel: String,
  tone: { type: String, default: 'blue' },
  to: String,
  action: String,
  unread: Boolean
})
const displayDate = computed(() => props.time ? formatDate(props.time) : '')
defineEmits(['activate'])
</script>

<template>
  <div class="home-feed-row" :class="['tone-' + tone, { 'is-unread': unread }]">
    <div class="home-feed-content">
      <div class="home-feed-heading">
        <span class="home-feed-category">{{ category }}</span>
        <h3 class="home-feed-title" :title="title">{{ title }}</h3>
        <span v-if="unread" class="home-feed-unread">未读</span>
      </div>
      <p class="home-feed-detail" :title="detail">{{ detail }}</p>
      <div v-if="$slots.meta" class="home-feed-meta"><slot name="meta" /></div>
    </div>
    <div class="home-feed-date">
      <template v-if="displayDate">
        <span v-if="timeLabel">{{ timeLabel }}</span>
        <time :datetime="time">{{ displayDate }}</time>
      </template>
    </div>
    <RouterLink v-if="to" :to="to" class="home-feed-action">{{ action }}</RouterLink>
    <button v-else-if="action" type="button" class="home-feed-action" @click="$emit('activate')">{{ action }}</button>
  </div>
</template>

<style scoped>
.home-feed-row {
  display: grid;
  --feed-ink: #18559b;
  --feed-fill: #e3efff;
  --feed-outline: #b6d1f6;
  grid-template-columns: minmax(0, 1fr) 126px 96px;
  align-items: center;
  gap: 12px;
  flex: none;
  min-height: 94px;
  box-sizing: border-box;
  padding: 10px 12px;
  border-bottom: 1px solid #e6ebf2;
}
.tone-indigo { --feed-ink: #3c4696; --feed-fill: #e8eafe; --feed-outline: #c5c9f1; }
.tone-green { --feed-ink: #17643f; --feed-fill: #def1e6; --feed-outline: #a8d6ba; }
.tone-amber { --feed-ink: #805000; --feed-fill: #fff0cb; --feed-outline: #ecd299; }
.tone-purple { --feed-ink: #6435a0; --feed-fill: #efe4fc; --feed-outline: #d8bfef; }
.tone-red { --feed-ink: #a03039; --feed-fill: #fbe5e6; --feed-outline: #edbdc1; }
.home-feed-row.is-unread { background: #f2f6fc; }
.home-feed-content { min-width: 0; }
.home-feed-heading { display: flex; align-items: center; gap: 8px; margin-bottom: 4px; }
.home-feed-unread { flex: none; font-size: 11px; color: var(--feed-ink); }
.home-feed-date {
  display: grid;
  justify-items: end;
  gap: 2px;
  white-space: nowrap;
  font-size: 12px;
  color: #526479;
  font-variant-numeric: tabular-nums;
}
.home-feed-title,
.home-feed-detail {
  margin: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.home-feed-title { color: #203957; font-family: inherit; font-size: 15px; font-weight: 600; line-height: 22px; }
.home-feed-detail { color: #465971; font-size: 13px; line-height: 19px; }
.home-feed-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 4px 0;
  min-width: 0;
  color: #526479;
  font-size: 12px;
  line-height: 18px;
  overflow: hidden;
  white-space: nowrap;
}
.home-feed-category {
  flex: 0 0 64px;
  background: var(--feed-fill);
  color: var(--feed-ink);
  font-size: 12px;
  line-height: 20px;
  text-align: center;
  font-weight: 600;
}
.home-feed-action {
  grid-column: 3;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  box-sizing: border-box;
  width: 100%;
  height: 34px;
  border: 1px solid var(--feed-outline);
  border-radius: 0;
  background: var(--feed-fill);
  color: var(--feed-ink);
  text-decoration: none;
  font: 500 13px/1 system-ui, sans-serif;
  white-space: nowrap;
  cursor: pointer;
}
.home-feed-action:hover { border-color: currentColor; }
@media (max-width: 620px) {
  .home-feed-row { grid-template-columns: minmax(0, 1fr) 96px; gap: 6px 10px; }
  .home-feed-content { grid-column: 1 / -1; }
  .home-feed-date { grid-column: 1; }
  .home-feed-action { grid-column: 2; }
}
</style>

