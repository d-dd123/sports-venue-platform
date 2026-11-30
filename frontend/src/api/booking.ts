import { httpClient } from '@/api/http';
import type { VenueAvailabilityResponse } from '@/types/availability';
import type { SportType } from '@/types/venue';

export const bookingApi = {
  /** 查询指定场馆某营业日的真实场地时间片价格与占用状态 */
  getVenueAvailability(
    venueId: string,
    params: { businessDate: string; sportType?: SportType | '' },
  ): Promise<VenueAvailabilityResponse> {
    return httpClient.get<VenueAvailabilityResponse>(`/api/venues/${venueId}/availability`, {
      params: {
        businessDate: params.businessDate,
        sportType: params.sportType || undefined,
      },
    });
  },
};
