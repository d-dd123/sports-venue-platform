<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import { ArrowRight, Location, Phone, Refresh, Search, Shop } from '@element-plus/icons-vue';
import { venueApi } from '@/api/venue';
import { isApiRequestError } from '@/types/api';
import {
  SPORT_TYPE_LABEL_MAP,
  SPORT_TYPE_OPTIONS,
  type SportType,
  type VenueStatus,
  type VenueSummary,
} from '@/types/venue';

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

const venueStatusMeta: Partial<
  Record<VenueStatus, { label: string; type: 'success' | 'warning' | 'info' }>
> = {
  OPEN: { label: '营业中', type: 'success' },
  PAUSED: { label: '暂停营业', type: 'warning' },
};

const hasActiveFilters = computed(() =>
  Boolean(filters.sportType || filters.city.trim() || filters.district.trim() || filters.keyword.trim()),
);

function formatSportLabel(sport: SportType): string {
  return SPORT_TYPE_LABEL_MAP[sport] ?? sport;
}

function formatLocation(venue: VenueSummary): string {
  return [venue.province, venue.city, venue.district].filter(Boolean).join(' / ');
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

onMounted(() => {
  void fetchVenues();
});
</script>

<template>
  <div class="venue-discovery-page">
    <section class="svp-card filter-card">
      <div class="filter-header">
        <div>
          <h1 class="page-heading">场馆发现</h1>
          <p class="page-subheading">
            浏览平台已审核上架的运动场馆，支持按运动项目、城市区域与场馆名称关键词快速检索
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
          placeholder="搜索场馆名称关键词"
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
          <el-button type="primary" :loading="loading" @click="handleSearch">查询</el-button>
          <el-button v-if="hasActiveFilters" @click="handleReset">重置</el-button>
        </div>
      </div>
    </section>

    <section class="results-section">
      <div class="results-summary-bar">
        <span>
          共找到 <strong class="mono-text">{{ total }}</strong> 家已上架场馆
        </span>
        <span class="order-hint">营业中场馆优先展示；暂停营业场馆暂不开放预约</span>
      </div>

      <div v-loading="loading" class="venues-list-wrap">
        <el-empty
          v-if="!loading && venues.length === 0"
          :description="hasActiveFilters ? '未找到符合筛选条件的场馆' : '平台暂无已上架的场馆'"
        >
          <el-button v-if="hasActiveFilters" @click="handleReset">清空筛选条件</el-button>
        </el-empty>

        <div v-else class="venues-grid">
          <article
            v-for="venue in venues"
            :key="venue.venueId"
            class="svp-card venue-card"
            :class="{ 'is-paused': venue.venueStatus === 'PAUSED' }"
            role="button"
            tabindex="0"
            @click="goToDetail(venue.venueId)"
            @keydown.enter.prevent="goToDetail(venue.venueId)"
            @keydown.space.prevent="goToDetail(venue.venueId)"
          >
            <div class="venue-card-head">
              <h2 class="venue-name">{{ venue.venueName }}</h2>
              <el-tag
                size="small"
                :type="venueStatusMeta[venue.venueStatus]?.type ?? 'info'"
                effect="light"
              >
                {{ venueStatusMeta[venue.venueStatus]?.label ?? venue.venueStatus }}
              </el-tag>
            </div>

            <div class="venue-sports">
              <el-tag
                v-for="sport in venue.sportTypes"
                :key="sport"
                size="small"
                effect="plain"
              >
                {{ formatSportLabel(sport) }}
              </el-tag>
            </div>

            <div class="venue-meta-list">
              <div class="meta-line">
                <el-icon><Location /></el-icon>
                <span>{{ formatLocation(venue) }} · {{ venue.address }}</span>
              </div>
              <div class="meta-line">
                <el-icon><Phone /></el-icon>
                <span class="mono-text">{{ venue.contactPhone }}</span>
              </div>
              <div v-if="venue.merchantName" class="meta-line">
                <el-icon><Shop /></el-icon>
                <span>{{ venue.merchantName }}</span>
              </div>
            </div>

            <p class="venue-desc">
              {{ venue.description || '支持查看启用中场地、营业时间表及分时价格规则。' }}
            </p>

            <div class="venue-card-footer">
              <span class="footer-status-tip">
                {{ venue.venueStatus === 'PAUSED' ? '暂停营业 · 仅供浏览参考' : '可查看场地与分时价格' }}
              </span>
              <span class="detail-link">
                <span>查看详情与价格</span>
                <el-icon><ArrowRight /></el-icon>
              </span>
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
  gap: 18px;
}

.filter-card {
  padding: 20px 24px;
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
  font-size: 18px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.page-subheading {
  margin: 4px 0 0;
  font-size: 13px;
  color: var(--svp-text-muted);
}

.sport-filter-pills {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  padding-bottom: 12px;
  border-bottom: 1px solid var(--svp-border);
}

.filter-pill {
  border: 1px solid var(--svp-border);
  background: var(--svp-bg-subtle);
  color: var(--svp-text-secondary);
  border-radius: 999px;
  padding: 5px 14px;
  font-size: 12.5px;
  font-family: inherit;
  cursor: pointer;
  transition: all 0.15s ease;
}

.filter-pill:hover {
  border-color: var(--svp-primary);
  color: var(--svp-primary);
}

.filter-pill.is-active {
  background: var(--svp-primary);
  border-color: var(--svp-primary);
  color: #ffffff;
  font-weight: 500;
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
  min-height: 220px;
}

.venues-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(330px, 1fr));
  gap: 16px;
}

.venue-card {
  padding: 18px 20px;
  display: flex;
  flex-direction: column;
  gap: 12px;
  cursor: pointer;
  transition:
    border-color 0.16s ease,
    box-shadow 0.16s ease,
    transform 0.16s ease;
}

.venue-card.is-paused {
  background: var(--svp-bg-subtle);
}

.venue-card:hover,
.venue-card:focus-visible {
  outline: none;
  border-color: var(--svp-primary);
  box-shadow: var(--svp-shadow-sm);
  transform: translateY(-1px);
}

.venue-card-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
}

.venue-name {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: var(--svp-text-primary);
  line-height: 1.35;
}

.venue-sports {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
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
  font-size: 12px;
}

.footer-status-tip {
  color: var(--svp-text-muted);
}

.detail-link {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  font-weight: 500;
  color: var(--svp-primary);
}

.pagination-bar {
  display: flex;
  justify-content: flex-end;
  padding-top: 4px;
}
</style>
