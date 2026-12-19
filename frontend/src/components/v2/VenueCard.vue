<script setup lang="ts">
import { computed } from 'vue';
import { ChevronRight, MapPin, Phone } from 'lucide-vue-next';
import { StatusBadge } from '@/components/ui';
import VenueMediaFrame from '@/components/v2/VenueMediaFrame.vue';
import { VENUE_STATUS_SPEC } from '@/domain/statusRegistry';
import { SPORT_TYPE_LABEL_MAP, type VenueSummary } from '@/types/venue';
import { formatVenueRegion } from '@/utils/formatters';

const props = defineProps<{
  venue: VenueSummary;
}>();

const primarySport = computed(() => props.venue.sportTypes[0] ?? null);
const regionText = computed(() =>
  formatVenueRegion(props.venue.province, props.venue.city, props.venue.district),
);
const fullAddressText = computed(() =>
  [regionText.value, props.venue.address].filter(Boolean).join(' · '),
);
const visibleSports = computed(() => props.venue.sportTypes.slice(0, 4));
const overflowSports = computed(() => props.venue.sportTypes.slice(4));
const overflowTooltip = computed(() =>
  overflowSports.value.map((sport) => SPORT_TYPE_LABEL_MAP[sport] ?? sport).join('、'),
);
const statusSpec = computed(
  () => VENUE_STATUS_SPEC[props.venue.venueStatus] ?? VENUE_STATUS_SPEC.OPEN,
);
const isPaused = computed(() => props.venue.venueStatus === 'PAUSED');
</script>

<template>
  <router-link
    :to="{ name: 'venue-detail', params: { venueId: venue.venueId } }"
    :class="[
      'group flex flex-col overflow-hidden rounded-card border border-border-subtle bg-surface transition-all duration-150',
      'hover:border-border-strong focus-visible:outline-offset-2',
      isPaused ? 'opacity-90' : '',
    ]"
    :style="{ '--tw-shadow': 'var(--shadow-none)' }"
  >
    <!-- 16:10 Architectural Media Frame with max 1 top-right StatusBadge -->
    <VenueMediaFrame
      :cover-url="venue.coverUrl"
      :venue-id="venue.venueId"
      :sport-type="primarySport"
      :alt="venue.venueName"
      aspect="16/10"
      rounded="none"
      class="border-0 border-b border-border-subtle"
    >
      <template #badge>
        <StatusBadge :spec="statusSpec" />
      </template>
    </VenueMediaFrame>

    <!-- Structured Factual Card Body -->
    <div class="flex flex-1 flex-col gap-2.5 p-4">
      <div class="space-y-1">
        <h3
          class="text-[15px] font-semibold leading-[1.45] text-ink truncate group-hover:text-brand transition-colors duration-120"
          :title="venue.venueName"
        >
          {{ venue.venueName }}
        </h3>
        <div
          class="flex items-center gap-1.5 text-[13px] text-ink-secondary"
          :title="fullAddressText"
        >
          <MapPin class="h-3.5 w-3.5 shrink-0 text-ink-muted" :stroke-width="1.5" aria-hidden="true" />
          <span class="truncate">{{ fullAddressText }}</span>
        </div>
      </div>

      <!-- Sport Tags (all visible up to 4 + overflow count tooltip) -->
      <div class="flex flex-wrap items-center gap-1.5">
        <span
          v-for="sport in visibleSports"
          :key="sport"
          class="inline-flex h-[22px] items-center rounded-badge border border-border-subtle bg-surface-subtle px-2 text-xs font-medium text-ink-secondary"
        >
          {{ SPORT_TYPE_LABEL_MAP[sport] ?? sport }}
        </span>
        <span
          v-if="overflowSports.length > 0"
          :title="overflowTooltip"
          class="inline-flex h-[22px] items-center rounded-badge border border-border-subtle bg-surface-subtle px-2 text-xs font-medium text-ink-muted num-tabular"
        >
          +{{ overflowSports.length }}
        </span>
      </div>

      <!-- Description (2-line clamp) -->
      <p class="min-h-[38px] text-xs leading-[1.6] text-ink-muted line-clamp-2">
        {{ venue.description || '点击查看场地分布、营业排期与实时可约时段。' }}
      </p>

      <!-- Footer: Contact Phone (required field) + Crisp Action Link -->
      <div class="mt-auto flex items-center justify-between gap-2 border-t border-border-subtle pt-3 text-xs">
        <span class="inline-flex items-center gap-1.5 text-ink-secondary num-tabular truncate">
          <Phone class="h-3.5 w-3.5 shrink-0 text-ink-muted" :stroke-width="1.5" aria-hidden="true" />
          <span class="truncate">{{ venue.contactPhone || '详见场馆页' }}</span>
        </span>
        <span class="inline-flex shrink-0 items-center gap-0.5 font-semibold text-brand">
          <span>{{ isPaused ? '查看档期' : '选场预约' }}</span>
          <ChevronRight class="h-3.5 w-3.5" :stroke-width="1.75" aria-hidden="true" />
        </span>
      </div>
    </div>
  </router-link>
</template>
