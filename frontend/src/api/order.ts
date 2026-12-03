import { httpClient } from '@/api/http';
import type { OrderDetail, OrderPayResult, PayOrderRequest } from '@/types/order';

export const orderApi = {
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
};
