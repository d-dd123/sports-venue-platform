import { httpClient } from '@/api/http';
import type {
  CalendarScope,
  PriceRuleItem,
  PriceRuleUpsertRequest,
  PriceScope,
} from '@/types/pricing';

export const pricingApi = {
  /** 查询场馆全部价格规则 */
  listVenuePriceRules(
    venueId: string,
    params?: { priceScope?: PriceScope | ''; calendarScope?: CalendarScope | '' },
  ): Promise<PriceRuleItem[]> {
    return httpClient.get<PriceRuleItem[]>(`/api/venues/${venueId}/price-rules`, {
      params: {
        priceScope: params?.priceScope || undefined,
        calendarScope: params?.calendarScope || undefined,
      },
    });
  },

  /** 新增项目默认价或场地专属价格规则（HTTP 201） */
  createPriceRule(venueId: string, payload: PriceRuleUpsertRequest): Promise<PriceRuleItem> {
    return httpClient.post<PriceRuleItem>(`/api/venues/${venueId}/price-rules`, payload);
  },

  /** 修改价格规则 */
  updatePriceRule(
    venueId: string,
    priceRuleId: string,
    payload: PriceRuleUpsertRequest,
  ): Promise<PriceRuleItem> {
    return httpClient.put<PriceRuleItem>(
      `/api/venues/${venueId}/price-rules/${priceRuleId}`,
      payload,
    );
  },

  /** 删除价格规则 */
  deletePriceRule(venueId: string, priceRuleId: string): Promise<void> {
    return httpClient.delete<void>(`/api/venues/${venueId}/price-rules/${priceRuleId}`);
  },
};
