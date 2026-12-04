package com.sportsvenue.booking.booking.controller;

import com.sportsvenue.booking.booking.dto.BookingCancelResult;
import com.sportsvenue.booking.booking.dto.BookingCreateResult;
import com.sportsvenue.booking.booking.dto.BookingDetail;
import com.sportsvenue.booking.booking.dto.BookingSummary;
import com.sportsvenue.booking.booking.dto.CreateBookingRequest;
import com.sportsvenue.booking.booking.service.BookingService;
import com.sportsvenue.booking.booking.service.BookingService.BookingCancelOutcome;
import com.sportsvenue.booking.booking.service.BookingService.BookingCreationOutcome;
import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.common.auth.context.CurrentUser;
import com.sportsvenue.common.response.ApiResult;
import com.sportsvenue.common.response.PageResult;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 预约核心公开接口（已登录用户经网关鉴权调用）。
 */
@RestController
@RequestMapping("/api/bookings")
public class BookingController {

    private static final String CODE_BOOKING_ORDER_PENDING = "BOOKING_ORDER_PENDING";
    private static final String CODE_BOOKING_CANCEL_PENDING = "BOOKING_CANCEL_PENDING";

    private final BookingService bookingService;

    public BookingController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @PostMapping
    public ResponseEntity<ApiResult<BookingCreateResult>> createBooking(
            @CurrentUser AuthenticatedUser currentUser,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateBookingRequest request
    ) {
        BookingCreationOutcome outcome = bookingService.createBooking(currentUser, idempotencyKey, request);
        if (outcome.pendingOrder()) {
            return ResponseEntity.status(HttpStatus.ACCEPTED)
                    .body(ApiResult.of(
                            CODE_BOOKING_ORDER_PENDING,
                            "预约处理中，订单结果尚未确认，请稍后查询",
                            outcome.result()
                    ));
        }
        return ResponseEntity.ok(ApiResult.success(outcome.result()));
    }

    @GetMapping("/me")
    public ApiResult<PageResult<BookingSummary>> listMyBookings(
            @CurrentUser AuthenticatedUser currentUser,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String status
    ) {
        return ApiResult.success(bookingService.listMyBookings(currentUser, page, pageSize, status));
    }

    @GetMapping("/{bookingId}")
    public ApiResult<BookingDetail> getBookingDetail(
            @CurrentUser AuthenticatedUser currentUser,
            @PathVariable String bookingId
    ) {
        return ApiResult.success(bookingService.getBookingDetail(currentUser, bookingId));
    }

    @PostMapping("/{bookingId}/cancel")
    public ResponseEntity<ApiResult<BookingCancelResult>> cancelPaidBooking(
            @CurrentUser AuthenticatedUser currentUser,
            @PathVariable String bookingId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey
    ) {
        BookingCancelOutcome outcome = bookingService.cancelPaidBooking(currentUser, bookingId, idempotencyKey);
        if (outcome.pendingConvergence()) {
            return ResponseEntity.status(HttpStatus.ACCEPTED)
                    .body(ApiResult.of(
                            CODE_BOOKING_CANCEL_PENDING,
                            "取消预约处理中，退款结果同步完成后将自动释放场地",
                            outcome.result()
                    ));
        }
        return ResponseEntity.ok(ApiResult.success(outcome.result()));
    }
}
