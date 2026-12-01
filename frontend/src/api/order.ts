import { httpClient } from '@/api/http';
import type { OrderDetail } from '@/types/order';

export const orderApi = {
  /** 查询本人单笔订单详情（含逐片不可变价格快照与支付尝试记录） */
  getMyOrderDetail(orderId: string): Promise<OrderDetail> {
    return httpClient.get<OrderDetail>(`/api/orders/${orderId}`);
  },
};
