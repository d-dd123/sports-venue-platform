<script setup lang="ts">
import type { Component } from 'vue';
import {
  ICON_SIZE_PX,
  ICON_STROKE_WIDTH,
  type AppIconSize,
  type AppIconStroke,
} from '@/domain/iconSystem';

withDefaults(
  defineProps<{
    icon: Component;
    size?: AppIconSize;
    stroke?: AppIconStroke;
    decorative?: boolean;
    label?: string;
  }>(),
  {
    size: 'sm',
    stroke: 'regular',
    decorative: true,
    label: undefined,
  },
);
</script>

<template>
  <component
    :is="icon"
    class="shrink-0"
    :size="ICON_SIZE_PX[size]"
    :stroke-width="ICON_STROKE_WIDTH[stroke]"
    :aria-hidden="decorative && !label ? true : undefined"
    :aria-label="label"
  />
</template>
