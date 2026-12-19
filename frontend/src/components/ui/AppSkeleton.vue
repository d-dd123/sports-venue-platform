<script setup lang="ts">
withDefaults(
  defineProps<{
    height?: string;
    width?: string;
    rounded?: 'sm' | 'md' | 'lg' | 'full';
  }>(),
  {
    height: '16px',
    width: '100%',
    rounded: 'md',
  },
);

const radiusMap = {
  sm: '4px',
  md: 'var(--radius-control)',
  lg: 'var(--radius-card)',
  full: '9999px',
};
</script>

<template>
  <div
    class="ui-v2-skeleton shrink-0"
    :style="{ height, width, borderRadius: radiusMap[rounded] }"
    aria-hidden="true"
  />
</template>
