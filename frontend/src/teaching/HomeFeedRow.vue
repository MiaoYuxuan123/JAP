<script setup>
defineProps({
  title: String,
  category: String,
  detail: String,
  time: String,
  to: String,
  action: String,
  unread: Boolean
})
defineEmits(['activate'])
</script>

<template>
  <div class="home-feed-row" :class="{ 'is-unread': unread }">
    <div class="home-feed-content">
      <h3 class="home-feed-title" :title="title">{{ title }}</h3>
      <div class="home-feed-meta">
        <span class="home-feed-category">{{ category }}</span>
        <slot name="meta" />
        <time v-if="time">{{ time }}</time>
        <span v-if="unread" class="home-feed-unread">未读</span>
      </div>
      <p class="home-feed-detail" :title="detail">{{ detail }}</p>
    </div>
    <RouterLink v-if="to" :to="to" class="home-feed-action">{{ action }}</RouterLink>
    <button v-else-if="action" type="button" class="home-feed-action" @click="$emit('activate')">{{ action }}</button>
  </div>
</template>

<style scoped>
.home-feed-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 96px;
  align-items: center;
  gap: 12px;
  flex: none;
  min-height: 94px;
  box-sizing: border-box;
  padding: 10px 12px;
  border-bottom: 1px solid #e6ebf2;
}
.home-feed-row.is-unread { background: #f2f6fc; }
.home-feed-content { min-width: 0; }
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
  background: #edf3fe;
  color: #17559b;
  text-align: center;
  font-weight: 600;
}
.home-feed-meta time, .home-feed-unread { flex: none; }
.home-feed-action {
  grid-column: 2;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  box-sizing: border-box;
  width: 100%;
  height: 34px;
  border: 1px solid #cdd9ea;
  border-radius: 0;
  background: #fff;
  color: #0856bd;
  text-decoration: none;
  font: 500 13px/1 system-ui, sans-serif;
  white-space: nowrap;
  cursor: pointer;
}
.home-feed-action:hover { background: #edf3fe; }
</style>

