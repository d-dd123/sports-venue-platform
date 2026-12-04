import { httpClient } from '@/api/http';
import { ApiErrorCode, ApiRequestError } from '@/types/api';
import type { VenueAvailabilityResponse } from '@/types/availability';
import type {
  BookingCancelOutcome,
  BookingCancelResult,
  BookingCreateOutcome,
  BookingCreateResult,
  BookingDetail,
  BookingStatus,
  BookingSummary,
  CreateBookingRequest,
} from '@/types/booking';
import type { PageResult } from '@/types/merchant';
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

  /** 提交预约并锁定连续时间片，兼容 200 待支付与 202 处理中 */
  async createBooking(
    payload: CreateBookingRequest,
    idempotencyKey: string,
  ): Promise<BookingCreateOutcome> {
    const { status, result } = await httpClient.postEnvelope<BookingCreateResult>(
      '/api/bookings',
      payload,
      {
        headers: {
          'Idempotency-Key': idempotencyKey,
        },
      },
    );

    if (!result || !result.data) {
      throw new ApiRequestError({
        status,
        code: result?.code || ApiErrorCode.INTERNAL_ERROR,
        message: result?.message || '预约服务返回了非预期的响应格式',
      });
    }

    if (status === 202 || result.code === 'BOOKING_ORDER_PENDING') {
      return {
        pendingOrder: true,
        result: result.data,
        message: result.message || '预约处理中，订单结果尚未确认，请稍后查询',
      };
    }

    if (result.code === 'SUCCESS') {
      return {
        pendingOrder: false,
        result: result.data,
        message: result.message || '预约已创建',
      };
    }

    throw new ApiRequestError({
      status,
      code: result.code,
      message: result.message,
      details: result.details,
    });
  },

  /** 分页查询本人预约列表 */
  listMyBookings(params: {
    page?: number;
    pageSize?: number;
    status?: BookingStatus | '';
  }): Promise<PageResult<BookingSummary>> {
    return httpClient.get<PageResult<BookingSummary>>('/api/bookings/me', {
      params: {
        page: params.page ?? 1,
        pageSize: params.pageSize ?? 20,
        status: params.status || undefined,
      },
    });
  },

  /** 查询本人单笔预约详情（含时间片明细） */
  getBookingDetail(bookingId: string): Promise<BookingDetail> {
    return httpClient.get<BookingDetail>(`/api/bookings/${bookingId}`);
  },

  /** 支付成功后整笔取消预约并申请全额退款（需携带 Idempotency-Key，兼容 200 与 202） */
  async cancelBooking(bookingId: string, idempotencyKey: string): Promise<BookingCancelOutcome> {
    const { status, result } = await httpClient.postEnvelope<BookingCancelResult>(
      `/api/bookings/${bookingId}/cancel`,
      undefined,
      {
        headers: {
          'Idempotency-Key': idempotencyKey,
        },
      },
    );

    if (!result || !result.data) {
      throw new ApiRequestError({
        status,
        code: result?.code || ApiErrorCode.INTERNAL_ERROR,
        message: result?.message || '取消预约响应格式异常',
      });
    }

    if (status === 202 || result.code === 'BOOKING_CANCEL_PENDING') {
      return {
        pendingConvergence: true,
        result: result.data,
        message: result.message || '取消预约处理中，退款完成后将释放场地',
      };
    }

    if (result.code === 'SUCCESS') {
      return {
        pendingConvergence: false,
        result: result.data,
        message: result.message || '预约已取消并完成退款',
      };
    }

    throw new ApiRequestError({
      status,
      code: result.code,
      message: result.message,
      details: result.details,
    });
  },
};
