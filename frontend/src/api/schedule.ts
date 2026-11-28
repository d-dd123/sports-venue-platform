import { httpClient } from '@/api/http';
import type {
  ScheduleRuleItem,
  SpecialDateRuleItem,
  SpecialDateUpsertRequest,
  WeeklySchedulePutRequest,
} from '@/types/schedule';

export const scheduleApi = {
  /** 查询场馆常规星期营业排期 */
  listVenueSchedules(venueId: string): Promise<ScheduleRuleItem[]> {
    return httpClient.get<ScheduleRuleItem[]>(`/api/venues/${venueId}/schedules`);
  },

  /** 整周覆盖保存场馆常规营业排期 */
  replaceVenueSchedules(
    venueId: string,
    payload: WeeklySchedulePutRequest,
  ): Promise<ScheduleRuleItem[]> {
    return httpClient.put<ScheduleRuleItem[]>(`/api/venues/${venueId}/schedules`, payload);
  },

  /** 查询场馆特殊日期营业规则列表 */
  listVenueSpecialDates(
    venueId: string,
    params?: { fromDate?: string; toDate?: string },
  ): Promise<SpecialDateRuleItem[]> {
    return httpClient.get<SpecialDateRuleItem[]>(`/api/venues/${venueId}/special-dates`, {
      params: {
        fromDate: params?.fromDate || undefined,
        toDate: params?.toDate || undefined,
      },
    });
  },

  /** 设置或覆盖指定日期的特殊营业/闭馆规则 */
  upsertSpecialDateRule(
    venueId: string,
    businessDate: string,
    payload: SpecialDateUpsertRequest,
  ): Promise<SpecialDateRuleItem> {
    return httpClient.put<SpecialDateRuleItem>(
      `/api/venues/${venueId}/special-dates/${businessDate}`,
      payload,
    );
  },

  /** 删除指定日期的特殊营业规则 */
  deleteSpecialDateRule(venueId: string, businessDate: string): Promise<void> {
    return httpClient.delete<void>(`/api/venues/${venueId}/special-dates/${businessDate}`);
  },
};
