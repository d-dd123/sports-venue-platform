import { httpClient } from '@/api/http';
import type { PageResult } from '@/types/merchant';
import type {
  VenueForceOfflineRequest,
  VenueRestoreRequest,
  VenueReviewRequest,
  VenueReviewStatus,
  VenueStatus,
  VenueStatusUpdateRequest,
  VenueSummary,
  VenueUpsertRequest,
} from '@/types/venue';

export const venueApi = {
  /** 商家新增场馆（HTTP 201） */
  createVenue(payload: VenueUpsertRequest): Promise<VenueSummary> {
    return httpClient.post<VenueSummary>('/api/venues', payload);
  },

  /** 查询当前商家名下场馆分页列表 */
  listMyVenues(params?: { page?: number; pageSize?: number }): Promise<PageResult<VenueSummary>> {
    return httpClient.get<PageResult<VenueSummary>>('/api/venues/mine', {
      params: {
        page: params?.page ?? 1,
        pageSize: params?.pageSize ?? 20,
      },
    });
  },

  /** 商家编辑场馆基础信息 */
  updateVenue(venueId: string, payload: VenueUpsertRequest): Promise<VenueSummary> {
    return httpClient.put<VenueSummary>(`/api/venues/${venueId}`, payload);
  },

  /** 商家切换场馆运营状态（OFFLINE / OPEN / PAUSED） */
  updateVenueStatus(venueId: string, payload: VenueStatusUpdateRequest): Promise<VenueSummary> {
    return httpClient.patch<VenueSummary>(`/api/venues/${venueId}/status`, payload);
  },

  /** 平台管理员分页查询场馆列表 */
  listAdminVenues(params?: {
    page?: number;
    pageSize?: number;
    merchantId?: string;
    reviewStatus?: VenueReviewStatus | '';
    venueStatus?: VenueStatus | '';
  }): Promise<PageResult<VenueSummary>> {
    return httpClient.get<PageResult<VenueSummary>>('/api/admin/venues', {
      params: {
        page: params?.page ?? 1,
        pageSize: params?.pageSize ?? 20,
        merchantId: params?.merchantId || undefined,
        reviewStatus: params?.reviewStatus || undefined,
        venueStatus: params?.venueStatus || undefined,
      },
    });
  },

  /** 平台管理员审核场馆（APPROVE / REJECT） */
  reviewVenue(venueId: string, payload: VenueReviewRequest): Promise<VenueSummary> {
    return httpClient.post<VenueSummary>(`/api/admin/venues/${venueId}/review`, payload);
  },

  /** 平台管理员强制下架场馆 */
  forceOfflineVenue(venueId: string, payload: VenueForceOfflineRequest): Promise<VenueSummary> {
    return httpClient.patch<VenueSummary>(`/api/admin/venues/${venueId}/offline`, payload);
  },

  /** 平台管理员恢复强制下架场馆 */
  restoreVenue(venueId: string, payload: VenueRestoreRequest): Promise<VenueSummary> {
    return httpClient.patch<VenueSummary>(`/api/admin/venues/${venueId}/restore`, payload);
  },
};
