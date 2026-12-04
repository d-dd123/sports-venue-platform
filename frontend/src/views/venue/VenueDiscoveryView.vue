<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import { ArrowRight, Location, Phone, Refresh, Search } from '@element-plus/icons-vue';
import { venueApi } from '@/api/venue';
import { isApiRequestError } from '@/types/api';
import {
  SPORT_TYPE_LABEL_MAP,
  SPORT_TYPE_OPTIONS,
  type SportType,
  type VenueStatus,
  type VenueSummary,
} from '@/types/venue';
import { getVenueCoverImage } from '@/utils/sportMedia';

const route = useRoute();
const router = useRouter();

const loading = ref(false);
const venues = ref<VenueSummary[]>([]);
const total = ref(0);
const page = ref(1);
const pageSize = ref(12);

const filters = reactive<{
  sportType: SportType | '';
  city: string;
  district: string;
  keyword: string;
}>({
  sportType: '',
  city: '',
  district: '',
  keyword: '',
});

const venueStatusMeta: Partial<Record<VenueStatus, { label: string; isOpen: boolean }>> = {
  OPEN: { label: '营业中', isOpen: true },
  PAUSED: { label: '暂停营业', isOpen: false },
};

const hasActiveFilters = computed(() =>
  Boolean(
    filters.sportType ||
      filters.city.trim() ||
      filters.district.trim() ||
      filters.keyword.trim(),
  ),
);

function formatSportLabel(sport: SportType): string {
  return SPORT_TYPE_LABEL_MAP[sport] ?? sport;
}

function formatLocation(venue: VenueSummary): string {
  return [venue.city, venue.district].filter(Boolean).join(' · ') || venue.province;
}

function syncFiltersFromQuery(): void {
  const rawSport = typeof route.query.sportType === 'string' ? route.query.sportType.trim() : '';
  const validSport = SPORT_TYPE_OPTIONS.some((opt) => opt.value === rawSport)
    ? (rawSport as SportType)
    : '';
  const rawKeyword = typeof route.query.keyword === 'string' ? route.query.keyword.trim() : '';

  filters.sportType = validSport;
  filters.keyword = rawKeyword;
}

async function fetchVenues(): Promise<void> {
  loading.value = true;
  try {
    const result = await venueApi.listPublicVenues({
      page: page.value,
      pageSize: pageSize.value,
      sportType: filters.sportType,
      city: filters.city,
      district: filters.district,
      keyword: filters.keyword,
    });
    venues.value = result.items;
    total.value = result.total;
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '加载场馆列表失败');
  } finally {
    loading.value = false;
  }
}

function handleSelectSport(sportType: SportType | ''): void {
  if (filters.sportType === sportType) {
    return;
  }
  filters.sportType = sportType;
  page.value = 1;
  void fetchVenues();
}

function handleSearch(): void {
  page.value = 1;
  void fetchVenues();
}

function handleReset(): void {
  filters.sportType = '';
  filters.city = '';
  filters.district = '';
  filters.keyword = '';
  page.value = 1;
  void router.replace({ name: 'venues' });
  void fetchVenues();
}

function handlePageChange(nextPage: number): void {
  page.value = nextPage;
  void fetchVenues();
}

function handlePageSizeChange(nextSize: number): void {
  pageSize.value = nextSize;
  page.value = 1;
  void fetchVenues();
}

function goToDetail(venueId: string): void {
  void router.push({ name: 'venue-detail', params: { venueId } });
}

watch(
  () => [route.query.sportType, route.query.keyword],
  () => {
    syncFiltersFromQuery();
    page.value = 1;
    void fetchVenues();
  },
);

onMounted(() => {
  syncFiltersFromQuery();
  void fetchVenues();
});
</script>

<template>
  <div class="venue-discovery-page">
    <section class="svp-surface-card filter-card">
      <div class="filter-header">
        <div>
          <h1 class="page-heading">找场馆</h1>
          <p class="page-subheading">
            按运动项目、所在城区或场馆名称筛选，即刻查看空场时段并预约
          </p>
        </div>

        <el-button :loading="loading" :icon="Refresh" @click="fetchVenues">刷新</el-button>
      </div>

      <div class="sport-filter-pills">
        <button
          type="button"
          class="filter-pill"
          :class="{ 'is-active': filters.sportType === '' }"
          @click="handleSelectSport('')"
        >
          全部项目
        </button>
        <button
          v-for="opt in SPORT_TYPE_OPTIONS"
          :key="opt.value"
          type="button"
          class="filter-pill"
          :class="{ 'is-active': filters.sportType === opt.value }"
          @click="handleSelectSport(opt.value)"
        >
          {{ opt.label }}
        </button>
      </div>

      <div class="search-bar">
        <el-input
          v-model="filters.keyword"
          placeholder="搜索场馆名称"
          clearable
          :prefix-icon="Search"
          class="keyword-input"
          @keyup.enter="handleSearch"
          @clear="handleSearch"
        />
        <el-input
          v-model="filters.city"
          placeholder="城市（如：北京）"
          clearable
          class="region-input"
          @keyup.enter="handleSearch"
          @clear="handleSearch"
        />
        <el-input
          v-model="filters.district"
          placeholder="区县（如：朝阳）"
          clearable
          class="region-input"
          @keyup.enter="handleSearch"
          @clear="handleSearch"
        />
        <div class="search-actions">
          <el-button type="primary" :loading="loading" @click="handleSearch">搜索</el-button>
          <el-button v-if="hasActiveFilters" @click="handleReset">重置</el-button>
        </div>
      </div>
    </section>

    <section class="results-section">
      <div class="results-summary-bar">
        <span>
          共找到 <strong class="mono-text">{{ total }}</strong> 家运动场馆
        </span>
        <span class="order-hint">营业中场馆优先展示</span>
      </div>

      <div v-loading="loading" class="venues-list-wrap">
        <el-empty
          v-if="!loading && venues.length === 0"
          :description="hasActiveFilters ? '未找到符合条件的场馆，换个关键词试试' : '暂无可浏览的场馆'"
        >
          <el-button v-if="hasActiveFilters" @click="handleReset">查看全部场馆</el-button>
        </el-empty>

        <div v-else class="venues-grid">
          <article
            v-for="venue in venues"
            :key="venue.venueId"
            class="svp-surface-card venue-card"
            :class="{ 'is-paused': venue.venueStatus === 'PAUSED' }"
            role="button"
            tabindex="0"
            @click="goToDetail(venue.venueId)"
            @keydown.enter.prevent="goToDetail(venue.venueId)"
            @keydown.space.prevent="goToDetail(venue.venueId)"
          >
            <div class="venue-cover-wrap">
              <img
                :src="getVenueCoverImage(venue.sportTypes)"
                :alt="venue.venueName"
                class="venue-cover-img"
              />
              <span
                class="cover-status-badge"
                :class="venueStatusMeta[venue.venueStatus]?.isOpen ? 'is-open' : 'is-paused'"
              >
                {{ venueStatusMeta[venue.venueStatus]?.label ?? venue.venueStatus }}
              </span>
              <span class="cover-city-pill">
                <el-icon><Location /></el-icon>
                <span>{{ formatLocation(venue) }}</span>
              </span>
            </div>

            <div class="venue-card-body">
              <h2 class="venue-name">{{ venue.venueName }}</h2>

              <div class="venue-sports">
                <span
                  v-for="sport in venue.sportTypes"
                  :key="sport"
                  class="sport-chip"
                >
                  {{ formatSportLabel(sport) }}
                </span>
              </div>

              <div class="venue-meta-list">
                <div class="meta-line">
                  <el-icon><Location /></el-icon>
                  <span class="meta-ellipsis">{{ venue.address }}</span>
                </div>
                <div class="meta-line">
                  <el-icon><Phone /></el-icon>
                  <span class="mono-text">{{ venue.contactPhone }}</span>
                </div>
              </div>

              <p class="venue-desc">
                {{ venue.description || '点击进入查看场地分布、开放时间与实时可预约时段。' }}
              </p>

              <div class="venue-card-footer">
                <span class="footer-status-tip">
                  {{ venue.venueStatus === 'PAUSED' ? '暂停营业 · 仅可浏览' : '在线选场锁定' }}
                </span>
                <span class="detail-link">
                  <span>{{ venue.venueStatus === 'PAUSED' ? '查看场馆' : '选场预约' }}</span>
                  <el-icon><ArrowRight /></el-icon>
                </span>
              </div>
            </div>
          </article>
        </div>
      </div>

      <div v-if="total > 0" class="pagination-bar">
        <el-pagination
          :current-page="page"
          :page-size="pageSize"
          :page-sizes="[12, 20, 40]"
          :total="total"
          layout="total, sizes, prev, pager, next"
          background
          @current-change="handlePageChange"
          @size-change="handlePageSizeChange"
        />
      </div>
    </section>
  </div>
</template>

<style scoped>
.venue-discovery-page {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.filter-card {
  padding: 22px 26px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.filter-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.page-heading {
  margin: 0;
  font-size: 22px;
  font-weight: 700;
  color: var(--svp-ink);
}

.page-subheading {
  margin: 4px 0 0;
  font-size: 13.5px;
  color: var(--svp-text-muted);
}

.sport-filter-pills {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  padding-bottom: 14px;
  border-bottom: 1px solid var(--svp-border);
}

.filter-pill {
  border: 1px solid var(--svp-border);
  background: var(--svp-bg-subtle);
  color: var(--svp-text-secondary);
  border-radius: 999px;
  padding: 6px 15px;
  font-size: 13px;
  font-weight: 500;
  font-family: inherit;
  cursor: pointer;
  transition: all 0.15s ease;
}

.filter-pill:hover {
  border-color: var(--svp-primary);
  color: var(--svp-primary-hover);
}

.filter-pill.is-active {
  background: var(--svp-ink);
  border-color: var(--svp-ink);
  color: #ffffff;
  font-weight: 600;
}

.search-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  align-items: center;
}

.keyword-input {
  flex: 1 1 260px;
}

.region-input {
  width: 168px;
}

.search-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.results-section {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.results-summary-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 13px;
  color: var(--svp-text-secondary);
}

.order-hint {
  font-size: 12px;
  color: var(--svp-text-muted);
}

.venues-list-wrap {
  min-height: 240px;
}

.venues-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 18px;
}

.venue-card {
  overflow: hidden;
  display: flex;
  flex-direction: column;
  cursor: pointer;
  transition:
    border-color 0.16s ease,
    box-shadow 0.16s ease,
    transform 0.16s ease;
}

.venue-card.is-paused {
  opacity: 0.88;
}

.venue-card:hover,
.venue-card:focus-visible {
  outline: none;
  border-color: var(--svp-primary-border);
  box-shadow: var(--svp-shadow-md);
  transform: translateY(-3px);
}

.venue-cover-wrap {
  position: relative;
  aspect-ratio: 16 / 10;
  overflow: hidden;
  background-color: var(--svp-ink);
}

.venue-cover-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
  transition: transform 0.3s ease;
}

.venue-card:hover .venue-cover-img {
  transform: scale(1.03);
}

.cover-status-badge {
  position: absolute;
  top: 12px;
  right: 12px;
  padding: 3px 10px;
  border-radius: 999px;
  font-size: 11.5px;
  font-weight: 600;
  backdrop-filter: blur(8px);
}

.cover-status-badge.is-open {
  background: rgba(0, 181, 120, 0.92);
  color: #ffffff;
}

.cover-status-badge.is-paused {
  background: rgba(17, 19, 24, 0.72);
  color: #f1f5f9;
}

.cover-city-pill {
  position: absolute;
  left: 12px;
  bottom: 10px;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 3px 9px;
  border-radius: 999px;
  background: rgba(17, 19, 24, 0.68);
  backdrop-filter: blur(8px);
  color: #f8fafc;
  font-size: 11.5px;
}

.venue-card-body {
  padding: 18px 20px;
  display: flex;
  flex-direction: column;
  gap: 10px;
  flex: 1;
}

.venue-name {
  margin: 0;
  font-size: 17px;
  font-weight: 700;
  color: var(--svp-ink);
  line-height: 1.35;
}

.venue-sports {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.sport-chip {
  font-size: 11.5px;
  font-weight: 500;
  padding: 2px 8px;
  border-radius: var(--svp-radius-sm);
  background: var(--svp-bg-subtle);
  color: var(--svp-text-secondary);
}

.venue-meta-list {
  display: flex;
  flex-direction: column;
  gap: 5px;
  font-size: 12.5px;
  color: var(--svp-text-secondary);
}

.meta-line {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.meta-ellipsis {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.venue-desc {
  margin: 0;
  font-size: 12.5px;
  line-height: 1.55;
  color: var(--svp-text-muted);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  min-height: 38px;
}

.venue-card-footer {
  margin-top: auto;
  padding-top: 10px;
  border-top: 1px solid var(--svp-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-size: 12.5px;
}

.footer-status-tip {
  color: var(--svp-text-muted);
}

.detail-link {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  font-weight: 600;
  color: var(--svp-primary-hover);
}

.pagination-bar {
  display: flex;
  justify-content: flex-end;
  padding-top: 4px;
}

@media (max-width: 1024px) {
  .venues-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 640px) {
  .venues-grid {
    grid-template-columns: 1fr;
  }

  .region-input {
    width: 100%;
  }
}
</style>
