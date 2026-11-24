<script setup lang="ts">
withDefaults(
  defineProps<{
    theme?: 'dark' | 'light';
    collapsed?: boolean;
  }>(),
  {
    theme: 'light',
    collapsed: false,
  },
);
</script>

<template>
  <div class="brand-logo" :class="[`is-${theme}`, { 'is-collapsed': collapsed }]">
    <div class="brand-mark" aria-hidden="true">
      <svg viewBox="0 0 28 28" fill="none" xmlns="http://www.w3.org/2000/svg">
        <rect x="2.5" y="4.5" width="23" height="19" rx="3" stroke="currentColor" stroke-width="2" />
        <line x1="14" y1="4.5" x2="14" y2="23.5" stroke="currentColor" stroke-width="1.6" />
        <circle cx="14" cy="14" r="3.5" stroke="currentColor" stroke-width="1.6" />
        <path d="M2.5 10.5H6.5V17.5H2.5" stroke="currentColor" stroke-width="1.5" />
        <path d="M25.5 10.5H21.5V17.5H25.5" stroke="currentColor" stroke-width="1.5" />
      </svg>
    </div>
    <div v-if="!collapsed" class="brand-text">
      <span class="brand-title">运动场馆平台</span>
      <span class="brand-subtitle">Venue Operations</span>
    </div>
  </div>
</template>

<style scoped>
.brand-logo {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  user-select: none;
}

.brand-mark {
  width: 32px;
  height: 32px;
  border-radius: var(--svp-radius-md);
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.brand-mark svg {
  width: 20px;
  height: 20px;
}

.brand-text {
  display: flex;
  flex-direction: column;
  line-height: 1.2;
}

.brand-title {
  font-size: 14px;
  font-weight: 600;
  letter-spacing: 0.01em;
}

.brand-subtitle {
  font-size: 11px;
  font-family: var(--svp-font-mono);
  opacity: 0.72;
}

.is-dark .brand-mark {
  background-color: rgba(255, 255, 255, 0.1);
  color: #ffffff;
  border: 1px solid rgba(255, 255, 255, 0.14);
}

.is-dark .brand-text {
  color: var(--svp-text-inverse);
}

.is-light .brand-mark {
  background-color: var(--svp-primary-soft);
  color: var(--svp-primary);
  border: 1px solid var(--svp-primary-border);
}

.is-light .brand-text {
  color: var(--svp-text-primary);
}
</style>
