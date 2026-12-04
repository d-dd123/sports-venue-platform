import { httpClient } from '@/api/http';
import type {
  AppealStatus,
  AppealTargetType,
  GovernanceAppealCreateRequest,
  GovernanceAppealReviewRequest,
  GovernanceAppealSummary,
} from '@/types/appeal';
import type { PageResult } from '@/types/merchant';

export const appealApi = {
  /** 商家提交停用恢复申诉或场馆强下架整改申诉 */
  submitAppeal(payload: GovernanceAppealCreateRequest): Promise<GovernanceAppealSummary> {
    return httpClient.post<GovernanceAppealSummary>('/api/merchants/appeals', payload);
  },

  /** 商家分页查询本商家申诉历史 */
  listMyAppeals(params?: {
    page?: number;
    pageSize?: number;
    targetType?: AppealTargetType | '';
    status?: AppealStatus | '';
  }): Promise<PageResult<GovernanceAppealSummary>> {
    return httpClient.get<PageResult<GovernanceAppealSummary>>('/api/merchants/appeals/me', {
      params: {
        page: params?.page ?? 1,
        pageSize: params?.pageSize ?? 20,
        targetType: params?.targetType || undefined,
        status: params?.status || undefined,
      },
    });
  },

  /** 平台管理员分页查询全平台治理申诉 */
  listAdminAppeals(params?: {
    page?: number;
    pageSize?: number;
    targetType?: AppealTargetType | '';
    status?: AppealStatus | '';
    merchantId?: string;
    venueId?: string;
  }): Promise<PageResult<GovernanceAppealSummary>> {
    return httpClient.get<PageResult<GovernanceAppealSummary>>('/api/admin/appeals', {
      params: {
        page: params?.page ?? 1,
        pageSize: params?.pageSize ?? 20,
        targetType: params?.targetType || undefined,
        status: params?.status || undefined,
        merchantId: params?.merchantId || undefined,
        venueId: params?.venueId || undefined,
      },
    });
  },

  /** 平台管理员查看单条申诉详情 */
  getAdminAppeal(appealId: string): Promise<GovernanceAppealSummary> {
    return httpClient.get<GovernanceAppealSummary>(`/api/admin/appeals/${appealId}`);
  },

  /** 平台管理员审核治理申诉 */
  reviewAppeal(
    appealId: string,
    payload: GovernanceAppealReviewRequest,
  ): Promise<GovernanceAppealSummary> {
    return httpClient.post<GovernanceAppealSummary>(
      `/api/admin/appeals/${appealId}/review`,
      payload,
    );
  },
};
