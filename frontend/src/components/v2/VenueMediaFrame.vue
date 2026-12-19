<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { Building2, Dumbbell, Waves } from 'lucide-vue-next';
import { resolveVenueCoverPhoto } from '@/domain/venueMedia';
import { SPORT_TYPE_LABEL_MAP, type SportType } from '@/types/venue';

const props = withDefaults(
  defineProps<{
    coverUrl?: string | null;
    venueId?: string | null;
    sportType?: SportType | null;
    alt?: string;
    aspect?: '16/9' | '16/10' | '4/3';
    rounded?: 'card' | 'control' | 'none';
  }>(),
  {
    coverUrl: null,
    venueId: null,
    sportType: null,
    alt: '运动场馆实景',
    aspect: '16/9',
    rounded: 'card',
  },
);

const imageLoaded = ref(false);
const imageError = ref(false);

const photoSrc = computed<string | null>(() =>
  resolveVenueCoverPhoto({
    coverUrl: props.coverUrl,
    sportType: props.sportType,
    venueId: props.venueId,
  }),
);

const sportLabel = computed(() =>
  props.sportType ? (SPORT_TYPE_LABEL_MAP[props.sportType] ?? props.sportType) : '综合运动空间',
);

const aspectClass = computed(() => {
  if (props.aspect === '16/10') return 'aspect-[16/10]';
  if (props.aspect === '4/3') return 'aspect-[4/3]';
  return 'aspect-video';
});

const roundedClass = computed(() => {
  if (props.rounded === 'none') return '';
  if (props.rounded === 'control') return 'rounded-control';
  return 'rounded-card';
});

watch(photoSrc, () => {
  imageLoaded.value = false;
  imageError.value = false;
});
</script>

<template>
  <div
    :class="[
      'relative w-full overflow-hidden border border-border-subtle bg-surface-muted',
      aspectClass,
      roundedClass,
    ]"
  >
    <!-- L1: High-resolution architectural photography -->
    <template v-if="photoSrc && !imageError">
      <div
        v-if="!imageLoaded"
        class="ui-v2-skeleton absolute inset-0"
        aria-hidden="true"
      />
      <img
        :src="photoSrc"
        :alt="alt"
        class="h-full w-full object-cover object-center transition-opacity duration-200"
        :class="imageLoaded ? 'opacity-100' : 'opacity-0'"
        @load="imageLoaded = true"
        @error="imageError = true"
      />
    </template>

    <!-- L2: Architectural Court Blueprint Graceful Fallback (Zero cartoon SVGs, zero broken img) -->
    <div
      v-else
      class="relative flex h-full w-full flex-col justify-between p-5 select-none bg-surface-muted"
      role="img"
      :aria-label="`${alt}（${sportLabel}空间示意图）`"
    >
      <svg
        class="pointer-events-none absolute inset-0 h-full w-full text-ink/[0.08]"
        viewBox="0 0 640 360"
        fill="none"
        preserveAspectRatio="xMidYMid slice"
        aria-hidden="true"
      >
        <!-- Outer architectural court perimeter -->
        <rect x="44" y="34" width="552" height="292" stroke="currentColor" stroke-width="1.5" />
        <line x1="320" y1="34" x2="320" y2="326" stroke="currentColor" stroke-width="1.5" />
        <!-- Sport-specific architectural linework -->
        <template v-if="sportType === 'FOOTBALL'">
          <circle cx="320" cy="180" r="56" stroke="currentColor" stroke-width="1.5" />
          <rect x="44" y="106" width="84" height="148" stroke="currentColor" stroke-width="1.5" />
          <rect x="512" y="106" width="84" height="148" stroke="currentColor" stroke-width="1.5" />
        </template>
        <template v-else-if="sportType === 'TENNIS' || sportType === 'TABLE_TENNIS'">
          <line x1="44" y1="74" x2="596" y2="74" stroke="currentColor" stroke-width="1.25" />
          <line x1="44" y1="286" x2="596" y2="286" stroke="currentColor" stroke-width="1.25" />
          <line x1="176" y1="74" x2="176" y2="286" stroke="currentColor" stroke-width="1.25" />
          <line x1="464" y1="74" x2="464" y2="286" stroke="currentColor" stroke-width="1.25" />
          <line x1="176" y1="180" x2="464" y2="180" stroke="currentColor" stroke-width="1.25" />
        </template>
        <template v-else-if="sportType === 'SWIMMING'">
          <line x1="44" y1="92" x2="596" y2="92" stroke="currentColor" stroke-width="1.25" stroke-dasharray="6 6" />
          <line x1="44" y1="150" x2="596" y2="150" stroke="currentColor" stroke-width="1.25" stroke-dasharray="6 6" />
          <line x1="44" y1="208" x2="596" y2="208" stroke="currentColor" stroke-width="1.25" stroke-dasharray="6 6" />
          <line x1="44" y1="266" x2="596" y2="266" stroke="currentColor" stroke-width="1.25" stroke-dasharray="6 6" />
        </template>
        <template v-else>
          <circle cx="320" cy="180" r="44" stroke="currentColor" stroke-width="1.5" />
          <line x1="160" y1="34" x2="160" y2="326" stroke="currentColor" stroke-width="1.25" stroke-dasharray="4 6" />
          <line x1="480" y1="34" x2="480" y2="326" stroke="currentColor" stroke-width="1.25" stroke-dasharray="4 6" />
        </template>
      </svg>

      <div class="relative z-10 flex justify-start">
        <span
          v-if="!$slots.badge"
          class="inline-flex items-center gap-1.5 rounded-badge border border-border-default bg-surface/90 px-2.5 py-1 text-xs font-medium text-ink-secondary"
        >
          <Waves v-if="sportType === 'SWIMMING'" class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
          <Dumbbell v-else-if="sportType === 'FITNESS'" class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
          <Building2 v-else class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
          <span>{{ sportLabel }}</span>
        </span>
      </div>

      <div class="relative z-10 flex items-end justify-between gap-2">
        <div>
          <div class="text-xs font-medium text-ink-muted">标准室内外运动场地</div>
          <div class="text-sm font-semibold text-ink mt-0.5">{{ sportLabel }}空间</div>
        </div>
        <span class="text-[11px] font-medium text-ink-muted num-tabular">实景图待补充</span>
      </div>
    </div>

    <!-- Optional top-right status slot (max 1 high-contrast badge) -->
    <div v-if="$slots.badge" class="absolute top-3 right-3 z-20">
      <slot name="badge" />
    </div>
  </div>
</template>
