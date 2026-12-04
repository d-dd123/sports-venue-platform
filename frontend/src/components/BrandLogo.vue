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
        <path
          d="M6.5 4.5H21.5L24.5 9.5V18.5L21.5 23.5H6.5L3.5 18.5V9.5L6.5 4.5Z"
          stroke="currentColor"
          stroke-width="2"
          stroke-linejoin="round"
        />
        <path
          d="M14 7.8L15.7 12.3L20.2 14L15.7 15.7L14 20.2L12.3 15.7L7.8 14L12.3 12.3L14 7.8Z"
          fill="currentColor"
        />
      </svg>
    </div>
    <div v-if="!collapsed" class="brand-text">
      <span class="brand-title">星动场</span>
      <span class="brand-subtitle">XINGDONG SPORTS</span>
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
  width: 34px;
  height: 34px;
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
  line-height: 1.15;
}

.brand-title {
  font-size: 16px;
  font-weight: 700;
  letter-spacing: 0.04em;
}

.brand-subtitle {
  font-size: 9.5px;
  font-family: var(--svp-font-mono);
  letter-spacing: 0.12em;
  opacity: 0.72;
}

.is-dark .brand-mark {
  background-color: var(--svp-primary);
  color: #ffffff;
}

.is-dark .brand-text {
  color: var(--svp-text-inverse);
}

.is-light .brand-mark {
  background-color: var(--svp-ink);
  color: var(--svp-primary);
}

.is-light .brand-text {
  color: var(--svp-ink);
}
</style>
