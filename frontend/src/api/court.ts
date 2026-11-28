import { httpClient } from '@/api/http';
import type {
  CourtCreateRequest,
  CourtStatusUpdateRequest,
  CourtSummary,
  CourtUpdateRequest,
} from '@/types/court';

export const courtApi = {
  /** 查询指定场馆下的全部场地 */
  listVenueCourts(venueId: string): Promise<CourtSummary[]> {
    return httpClient.get<CourtSummary[]>(`/api/venues/${venueId}/courts`);
  },

  /** 为场馆新增场地（HTTP 201，后端自动生成递增编号） */
  createCourt(venueId: string, payload: CourtCreateRequest): Promise<CourtSummary> {
    return httpClient.post<CourtSummary>(`/api/venues/${venueId}/courts`, payload);
  },

  /** 修改场地信息 */
  updateCourt(venueId: string, courtId: string, payload: CourtUpdateRequest): Promise<CourtSummary> {
    return httpClient.put<CourtSummary>(`/api/venues/${venueId}/courts/${courtId}`, payload);
  },

  /** 启用或停用场地（ACTIVE / DISABLED） */
  updateCourtStatus(
    venueId: string,
    courtId: string,
    payload: CourtStatusUpdateRequest,
  ): Promise<CourtSummary> {
    return httpClient.patch<CourtSummary>(`/api/venues/${venueId}/courts/${courtId}/status`, payload);
  },
};
