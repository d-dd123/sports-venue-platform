<script setup lang="ts">
import { RefreshCw, RotateCcw, Search } from 'lucide-vue-next';
import {
  AppButton,
  AppEmptyState,
  AppErrorState,
  AppInput,
  AppPageHeader,
  AppPagination,
  AppSkeleton,
} from '@/components/ui';
import { VenueCard } from '@/components/v2';
import { useVenueDiscovery } from '@/composables/useVenueDiscovery';
import { SPORT_TYPE_OPTIONS } from '@/types/venue';

const {
  loading,
  errorMessage,
  venues,
  total,
  page,
  pageSize,
  filters,
  hasActiveFilters,
  fetchVenues,
  handleSelectSport,
  handleSearch,
  handleReset,
  handlePaginationChange,
} = useVenueDiscovery();
</script>

<template>
  <div class="space-y-6">
    <AppPageHeader
      title="找场馆"
      subtitle="按运动项目、所在城市与场馆名称组合检索，进入实时查看空场与分时价格"
      size="lg"
    >
      <template #actions>
        <AppButton variant="secondary" :loading="loading" @click="fetchVenues">
          <template #icon>
            <RefreshCw class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
          </template>
          刷新
        </AppButton>
      </template>
    </AppPageHeader>

    <!-- Clean 1px Bordered Multi-Dimensional Filter Surface -->
    <section
      class="rounded-card border border-border-subtle bg-surface p-5 space-y-4"
      aria-label="场馆筛选条件"
    >
      <!-- Sport Category Pills -->
      <div class="flex flex-wrap items-center gap-2 pb-4 border-b border-border-subtle">
        <button
          type="button"
          :aria-pressed="filters.sportType === ''"
          :class="[
            'inline-flex h-8 items-center rounded-control border px-3 text-xs font-medium transition-colors duration-120',
            filters.sportType === ''
              ? 'border-brand bg-brand text-white'
              : 'border-border-default bg-surface text-ink-secondary hover:border-border-strong hover:bg-surface-hover hover:text-ink',
          ]"
          @click="handleSelectSport('')"
        >
          全部项目
        </button>
        <button
          v-for="opt in SPORT_TYPE_OPTIONS"
          :key="opt.value"
          type="button"
          :aria-pressed="filters.sportType === opt.value"
          :class="[
            'inline-flex h-8 items-center rounded-control border px-3 text-xs font-medium transition-colors duration-120',
            filters.sportType === opt.value
              ? 'border-brand bg-brand text-white'
              : 'border-border-default bg-surface text-ink-secondary hover:border-border-strong hover:bg-surface-hover hover:text-ink',
          ]"
          @click="handleSelectSport(opt.value)"
        >
          {{ opt.label }}
        </button>
      </div>

      <!-- Keyword + City + District Search Row -->
      <form class="flex items-center gap-3" @submit.prevent="handleSearch">
        <div class="flex-1 min-w-[260px]">
          <AppInput
            v-model="filters.keyword"
            placeholder="搜索场馆名称"
            clearable
            @enter="handleSearch"
            @clear="handleSearch"
          >
            <template #prefix>
              <Search class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
            </template>
          </AppInput>
        </div>

        <div class="w-44 shrink-0">
          <AppInput
            v-model="filters.city"
            placeholder="城市（如：上海）"
            clearable
            @enter="handleSearch"
            @clear="handleSearch"
          />
        </div>

        <div class="w-44 shrink-0">
          <AppInput
            v-model="filters.district"
            placeholder="区县（如：浦东新区）"
            clearable
            @enter="handleSearch"
            @clear="handleSearch"
          />
        </div>

        <div class="flex items-center gap-2 shrink-0">
          <AppButton type="submit" variant="primary" :loading="loading">
            查询
          </AppButton>
          <AppButton v-if="hasActiveFilters" variant="ghost" @click="handleReset">
            <template #icon>
              <RotateCcw class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
            </template>
            重置
          </AppButton>
        </div>
      </form>
    </section>

    <!-- Results Meta Summary -->
    <div class="flex items-center justify-between text-[13px] text-ink-secondary">
      <span>
        共找到 <strong class="font-semibold text-ink num-tabular">{{ total }}</strong> 家运动场馆
      </span>
      <span class="text-xs text-ink-muted">营业中场馆优先展示</span>
    </div>

    <!-- Loading Skeleton (6 cards) -->
    <div v-if="loading" class="grid grid-cols-3 gap-6">
      <div
        v-for="idx in 6"
        :key="idx"
        class="overflow-hidden rounded-card border border-border-subtle bg-surface"
      >
        <AppSkeleton height="210px" rounded="sm" />
        <div class="space-y-3 p-4">
          <AppSkeleton width="70%" height="18px" />
          <AppSkeleton width="88%" height="14px" />
          <div class="flex gap-2">
            <AppSkeleton width="52px" height="22px" />
            <AppSkeleton width="52px" height="22px" />
          </div>
          <AppSkeleton width="100%" height="34px" />
        </div>
      </div>
    </div>

    <!-- Error State -->
    <AppErrorState
      v-else-if="errorMessage"
      variant="card"
      title="加载场馆列表失败"
      :description="errorMessage"
      retry-text="重新加载"
      @retry="fetchVenues"
    />

    <!-- Empty State -->
    <AppEmptyState
      v-else-if="venues.length === 0"
      :title="hasActiveFilters ? '未找到符合筛选条件的场馆' : '暂无可浏览的场馆'"
      :description="
        hasActiveFilters
          ? '尝试放宽城市、区县或运动项目条件，查看全部开放场馆。'
          : '当前暂无已上架营业的场馆，请稍后刷新查看。'
      "
    >
      <template v-if="hasActiveFilters" #actions>
        <AppButton variant="primary" @click="handleReset">查看全部场馆</AppButton>
      </template>
    </AppEmptyState>

    <!-- Venue Cards Grid (3 cols, PC Desktop) -->
    <div v-else class="grid grid-cols-3 gap-6">
      <VenueCard
        v-for="venue in venues"
        :key="venue.venueId"
        :venue="venue"
      />
    </div>

    <!-- Pagination Bar -->
    <div
      v-if="total > 0 && !errorMessage"
      class="rounded-card border border-border-subtle bg-surface px-5 py-3"
    >
      <AppPagination
        :page="page"
        :page-size="pageSize"
        :total="total"
        :page-size-options="[12, 24, 48]"
        @change="handlePaginationChange"
      />
    </div>
  </div>
</template>
