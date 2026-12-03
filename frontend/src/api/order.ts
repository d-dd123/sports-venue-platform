import { httpClient } from '@/api/http';
import type { PageResult } from '@/types/merchant';
import type {
  OrderDetail,
  OrderPayResult,
  OrderStatus,
  OrderSummary,
  PayOrderRequest,
} from '@/types/order';

export const orderApi = {
  /** 分页查询本人订单列表 */
  listMyOrders(params: {
    page?: number;
    pageSize?: number;
    status?: OrderStatus | '';
  }): Promise<PageResult<OrderSummary>> {
    return httpClient.get<PageResult<OrderSummary>>('/api/orders/me', {
      params: {
        page: params.page ?? 1,
        pageSize: params.pageSize ?? 20,
        status: params.status || undefined,
      },
    });
  },

  /** 查询本人单笔订单详情（含逐片不可变价格快照与支付尝试记录） */
  getMyOrderDetail(orderId: string): Promise<OrderDetail> {
    return httpClient.get<OrderDetail>(`/api/orders/${orderId}`);
  },

  /** 模拟支付待支付订单（需携带 Idempotency-Key） */
  payOrder(
    orderId: string,
    payload: PayOrderRequest,
    idempotencyKey: string,
  ): Promise<OrderPayResult> {
    return httpClient.post<OrderPayResult>(`/api/orders/${orderId}/pay`, payload, {
      headers: {
        'Idempotency-Key': idempotencyKey,
      },
    });
  },

  /** 取消未支付订单（需携带 Idempotency-Key） */
  cancelOrder(orderId: string, idempotencyKey: string): Promise<OrderDetail> {
    return httpClient.post<OrderDetail>(`/api/orders/${orderId}/cancel`, undefined, {
      headers: {
        'Idempotency-Key': idempotencyKey,
      },
    });
  },

  /** 商家分页查询名下订单列表 */
  listMerchantOrders(params: {
    page?: number;
    pageSize?: number;
    status?: OrderStatus | '';
    venueId?: string;
    businessDate?: string;
  }): Promise<PageResult<OrderSummary>> {
    return httpClient.get<PageResult<OrderSummary>>('/api/merchant/orders', {
      params: {
        page: params.page ?? 1,
        pageSize: params.pageSize ?? 20,
        status: params.status || undefined,
        venueId: params.venueId?.trim() || undefined,
        businessDate: params.businessDate || undefined,
      },
    });
  },

  /** 商家查询名下单笔订单详情 */
  getMerchantOrderDetail(orderId: string): Promise<OrderDetail> {
    return httpClient.get<OrderDetail>(`/api/merchant/orders/${orderId}`);
  },

  /** 平台管理员只读分页检索全平台订单 */
  listAdminOrders(params: {
    page?: number;
    pageSize?: number;
    status?: OrderStatus | '';
    orderNo?: string;
    userId?: string;
    merchantId?: string;
    venueId?: string;
    businessDate?: string;
  }): Promise<PageResult<OrderSummary>> {
    return httpClient.get<PageResult<OrderSummary>>('/api/admin/orders', {
      params: {
        page: params.page ?? 1,
        pageSize: params.pageSize ?? 20,
        status: params.status || undefined,
        orderNo: params.orderNo?.trim() || undefined,
        userId: params.userId?.trim() || undefined,
        merchantId: params.merchantId?.trim() || undefined,
        venueId: params.venueId?.trim() || undefined,
        businessDate: params.businessDate || undefined,
      },
    });
  },

  /** 平台管理员只读查询单笔订单详情 */
  getAdminOrderDetail(orderId: string): Promise<OrderDetail> {
    return httpClient.get<OrderDetail>(`/api/admin/orders/${orderId}`);
  },
};
