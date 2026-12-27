<script setup>
import { ArrowLeft } from 'lucide-vue-next'
defineProps({ backLabel:String, badge:String, title:String, deadline:String, submitLabel:String, disabled:Boolean })
defineEmits(['back','submit'])
</script>
<template>
  <header class="wb-header">
    <div class="wb-header-row">
      <div class="wb-header-left">
        <button type="button" class="wb-back-btn" @click="$emit('back')">
          <ArrowLeft :size="15" /> {{ backLabel }}
        </button>
        <span class="mf-wb-badge">{{ badge }}</span>
        <div class="wb-title-block">
          <h1 :title="title">{{ title }}</h1>
          <span v-if="deadline" class="wb-deadline-chip">截止 {{ deadline }}</span>
        </div>
      </div>
      <slot name="mode" />
      <div class="wb-actions">
        <slot />
        <button type="button" class="wb-submit-btn" :disabled="disabled" @click="$emit('submit')">
          {{ submitLabel }}
        </button>
      </div>
    </div>
    <slot name="notice" />
  </header>
</template>
<style scoped>
.wb-header {
  flex: none;
  background: #fff;
  border-bottom: 1px solid #dadce0;
}
.wb-header-row {
  min-height: 60px;
  padding: 10px 20px;
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
}
.wb-header-left {
  flex: 1 1 300px;
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 240px;
}
.wb-back-btn {
  flex: none;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 36px;
  padding: 0 16px;
  border: 1px solid #dadce0;
  border-radius: var(--g-radius-control);
  background: #fff;
  color: #1a73e8;
  font-size: 13.5px;
  font-weight: 500;
  white-space: nowrap;
  cursor: pointer;
  transition: background 0.15s ease, color 0.15s ease;
}
.wb-back-btn:hover {
  background: #f8f9fa;
  color: #174ea6;
}
.wb-title-block {
  flex: 1;
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}
.wb-title-block h1 {
  margin: 0;
  font-family: var(--font-body);
  font-size: 16px;
  font-weight: 600;
  color: #202124;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 100%;
}

.wb-actions {
  margin-left: auto;
  flex: 0 1 auto;
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
  flex-wrap: wrap;
}
.wb-submit-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 36px;
  padding: 0 20px;
  border: 0;
  border-radius: var(--g-radius-control);
  background: #1a73e8;
  color: #fff;
  font-size: 13.5px;
  font-weight: 500;
  white-space: nowrap;
  flex-shrink: 0;
  cursor: pointer;
  transition: background 0.15s ease;
}
.wb-submit-btn:hover:not(:disabled) {
  background: #1765cc;
}
.wb-submit-btn:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

@media (max-width: 1280px) {
  .wb-header-row {
    gap: 10px 14px;
    padding: 10px 16px;
  }
  .wb-header-left {
    flex: 1 1 100%;
    min-width: 0;
  }
  .wb-actions {
    flex: 1 1 auto;
    width: 100%;
    margin-left: 0;
    padding-top: 8px;
    border-top: 1px solid #f1f3f4;
    justify-content: flex-end;
  }
}

@media (max-width: 1100px) {
  .wb-header-row {
    flex-wrap: wrap;
  }
  .wb-actions {
    margin-left: 0;
  }
}

@media (max-width: 640px) {
  .wb-header-row {
    padding: 10px 12px;
    gap: 8px;
  }
  .wb-header-left {
    flex-wrap: wrap;
    gap: 8px;
  }
  .wb-title-block {
    flex: 1 1 100%;
    flex-wrap: wrap;
    gap: 6px;
  }
  .wb-title-block h1 {
    white-space: normal;
    line-height: 1.35;
  }
  .wb-actions {
    justify-content: flex-start;
    gap: 6px;
  }
  .wb-submit-btn,
  .wb-back-btn {
    height: 32px;
    padding: 0 12px;
    font-size: 12.5px;
  }
  .wb-submit-btn {
    margin-left: auto;
  }
}

.wb-deadline-chip {
  font-size: 11.5px;
  font-weight: 500;
  padding: 2px 8px;
  border-radius: 999px;
  background: #e8f0fe;
  color: #174ea6;
  white-space: nowrap;
  flex-shrink: 0;
}
</style>
