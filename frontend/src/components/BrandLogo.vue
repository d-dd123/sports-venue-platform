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
      <svg viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
        <rect
          x="2.5"
          y="4.5"
          width="19"
          height="15"
          rx="2.5"
          stroke="currentColor"
          stroke-width="1.8"
        />
        <line x1="12" y1="4.5" x2="12" y2="19.5" stroke="currentColor" stroke-width="1.8" />
        <circle cx="12" cy="12" r="3" stroke="currentColor" stroke-width="1.8" />
        <path d="M2.5 9.2H5.5V14.8H2.5" stroke="currentColor" stroke-width="1.6" />
        <path d="M21.5 9.2H18.5V14.8H21.5" stroke="currentColor" stroke-width="1.6" />
      </svg>
    </div>
    <div v-if="!collapsed" class="brand-text">
      <span class="brand-title">星动场</span>
    </div>
  </div>
</template>

<style scoped>
.brand-logo {
  display: inline-flex;
  align-items: center;
  gap: 12px;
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
  width: 18px;
  height: 18px;
}

.brand-text {
  display: flex;
  align-items: center;
  line-height: 1;
}

.brand-title {
  font-size: 16px;
  font-weight: 700;
  letter-spacing: 0.02em;
}

.is-dark .brand-mark {
  background-color: var(--svp-primary);
  color: var(--svp-text-inverse);
}

.is-dark .brand-text {
  color: var(--svp-text-inverse);
}

.is-light .brand-mark {
  background-color: var(--svp-ink);
  color: var(--svp-text-inverse);
}

.is-light .brand-text {
  color: var(--svp-ink);
}
</style>
