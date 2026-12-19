import { computed, onMounted, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { venueApi } from '@/api/venue';
import { isApiRequestError } from '@/types/api';
import {
  SPORT_TYPE_OPTIONS,
  type SportType,
  type VenueSummary,
} from '@/types/venue';

const ALLOWED_PAGE_SIZES = new Set([12, 24, 48]);

function parseQueryString(raw: unknown): string {
  return typeof raw === 'string' ? raw.trim() : '';
}

function parsePositiveInt(raw: unknown, fallback: number): number {
  const num = Number.parseInt(parseQueryString(raw), 10);
  return Number.isFinite(num) && num >= 1 ? num : fallback;
}

export function useVenueDiscovery() {
  const route = useRoute();
  const router = useRouter();

  const loading = ref(false);
  const errorMessage = ref('');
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

  const hasActiveFilters = computed(() =>
    Boolean(
      filters.sportType ||
        filters.city.trim() ||
        filters.district.trim() ||
        filters.keyword.trim(),
    ),
  );

  function syncStateFromUrl(): void {
    const rawSport = parseQueryString(route.query.sportType);
    filters.sportType = SPORT_TYPE_OPTIONS.some((opt) => opt.value === rawSport)
      ? (rawSport as SportType)
      : '';
    filters.keyword = parseQueryString(route.query.keyword);
    filters.city = parseQueryString(route.query.city);
    filters.district = parseQueryString(route.query.district);
    page.value = parsePositiveInt(route.query.page, 1);
    const parsedSize = parsePositiveInt(route.query.pageSize, 12);
    pageSize.value = ALLOWED_PAGE_SIZES.has(parsedSize) ? parsedSize : 12;
  }

  function buildQueryFromState(): Record<string, string> {
    const query: Record<string, string> = {};
    if (filters.sportType) query.sportType = filters.sportType;
    if (filters.keyword.trim()) query.keyword = filters.keyword.trim();
    if (filters.city.trim()) query.city = filters.city.trim();
    if (filters.district.trim()) query.district = filters.district.trim();
    if (page.value > 1) query.page = String(page.value);
    if (pageSize.value !== 12) query.pageSize = String(pageSize.value);
    return query;
  }

  let syncingFromCode = false;

  async function pushStateToUrlAndFetch(): Promise<void> {
    const nextQuery = buildQueryFromState();
    const currentComparable = JSON.stringify({
      sportType: parseQueryString(route.query.sportType),
      keyword: parseQueryString(route.query.keyword),
      city: parseQueryString(route.query.city),
      district: parseQueryString(route.query.district),
      page: parseQueryString(route.query.page),
      pageSize: parseQueryString(route.query.pageSize),
    });
    const nextComparable = JSON.stringify({
      sportType: nextQuery.sportType ?? '',
      keyword: nextQuery.keyword ?? '',
      city: nextQuery.city ?? '',
      district: nextQuery.district ?? '',
      page: nextQuery.page ?? '',
      pageSize: nextQuery.pageSize ?? '',
    });

    if (currentComparable !== nextComparable) {
      syncingFromCode = true;
      try {
        await router.replace({ name: 'venues', query: nextQuery });
      } finally {
        syncingFromCode = false;
      }
    }

    await fetchVenues();
  }

  async function fetchVenues(): Promise<void> {
    loading.value = true;
    errorMessage.value = '';
    try {
      const result = await venueApi.listPublicVenues({
        page: page.value,
        pageSize: pageSize.value,
        sportType: filters.sportType,
        city: filters.city.trim(),
        district: filters.district.trim(),
        keyword: filters.keyword.trim(),
      });
      venues.value = result.items;
      total.value = result.total;
      page.value = result.page;
      pageSize.value = result.pageSize;
    } catch (error) {
      errorMessage.value = isApiRequestError(error)
        ? error.message
        : '加载场馆列表失败，请稍后重试';
    } finally {
      loading.value = false;
    }
  }

  function handleSelectSport(sportType: SportType | ''): void {
    if (filters.sportType === sportType) return;
    filters.sportType = sportType;
    page.value = 1;
    void pushStateToUrlAndFetch();
  }

  function handleSearch(): void {
    page.value = 1;
    void pushStateToUrlAndFetch();
  }

  function handleReset(): void {
    filters.sportType = '';
    filters.city = '';
    filters.district = '';
    filters.keyword = '';
    page.value = 1;
    void pushStateToUrlAndFetch();
  }

  function handlePaginationChange(payload: { page: number; pageSize: number }): void {
    page.value = payload.page;
    pageSize.value = payload.pageSize;
    void pushStateToUrlAndFetch();
  }

  // 响应外部导航 / 浏览器前进后退导致的 query 变更（防双请求）
  watch(
    () => route.fullPath,
    () => {
      if (syncingFromCode || route.name !== 'venues') return;
      syncStateFromUrl();
      void fetchVenues();
    },
  );

  onMounted(() => {
    syncStateFromUrl();
    void fetchVenues();
  });

  return {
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
  };
}
