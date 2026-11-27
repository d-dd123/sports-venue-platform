import { httpClient } from '@/api/http';
import type {
  MerchantApplication,
  MerchantApplicationRequest,
  MerchantReviewRequest,
  MerchantStatus,
  MerchantStatusUpdateRequest,
  PageResult,
} from '@/types/merchant';

export const merchantApi = {
  /** 提交或驳回后修改重申商家入驻申请（HTTP 200） */
  submitApplication(payload: MerchantApplicationRequest): Promise<MerchantApplication> {
    return httpClient.post<MerchantApplication>('/api/merchants/applications', payload);
  },

  /** 查询当前用户的商家入驻申请/主体状态（HTTP 200；未申请返回 404） */
  getMyApplication(): Promise<MerchantApplication> {
    return httpClient.get<MerchantApplication>('/api/merchants/applications/me');
  },

  /** 平台管理员分页查询商家入驻申请列表 */
  listApplications(params: {
    page?: number;
    pageSize?: number;
    status?: MerchantStatus | '';
  }): Promise<PageResult<MerchantApplication>> {
    return httpClient.get<PageResult<MerchantApplication>>('/api/admin/merchant-applications', {
      params: {
        page: params.page ?? 1,
        pageSize: params.pageSize ?? 20,
        status: params.status || undefined,
      },
    });
  },

  /** 平台管理员审核商家入驻申请（APPROVE / REJECT） */
  reviewApplication(
    merchantId: string,
    payload: MerchantReviewRequest,
  ): Promise<MerchantApplication> {
    return httpClient.post<MerchantApplication>(
      `/api/admin/merchant-applications/${merchantId}/review`,
      payload,
    );
  },

  /** 平台管理员停用或恢复商家主体（ACTIVE / DISABLED） */
  updateMerchantStatus(
    merchantId: string,
    payload: MerchantStatusUpdateRequest,
  ): Promise<MerchantApplication> {
    return httpClient.patch<MerchantApplication>(
      `/api/admin/merchants/${merchantId}/status`,
      payload,
    );
  },
};
