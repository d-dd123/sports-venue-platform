package com.sportsvenue.booking.booking.service;

import com.sportsvenue.booking.booking.constant.BookingIdempotencyStatus;
import com.sportsvenue.booking.booking.constant.BookingStatus;
import com.sportsvenue.booking.booking.constant.CompensationTaskStatus;
import com.sportsvenue.booking.booking.constant.CompensationTaskType;
import com.sportsvenue.booking.booking.entity.BookingCompensationTaskEntity;
import com.sportsvenue.booking.booking.entity.BookingEntity;
import com.sportsvenue.booking.booking.mapper.BookingCompensationTaskMapper;
import com.sportsvenue.booking.booking.mapper.BookingIdempotencyMapper;
import com.sportsvenue.booking.booking.mapper.BookingMapper;
import com.sportsvenue.booking.booking.support.OrderServiceClient;
import com.sportsvenue.booking.booking.support.OrderServiceClient.OrderLookupOutcome;
import com.sportsvenue.booking.booking.support.OrderServiceClient.OrderStatusPayload;
import com.sportsvenue.booking.config.BookingCompensationProperties;
import com.sportsvenue.booking.occupancy.mapper.OccupancySlotMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookingCompensationServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final LocalDateTime NOW_UTC = LocalDateTime.ofInstant(FIXED_NOW, ZoneOffset.UTC);

    @Mock
    private BookingCompensationTaskMapper compensationTaskMapper;
    @Mock
    private BookingMapper bookingMapper;
    @Mock
    private BookingIdempotencyMapper bookingIdempotencyMapper;
    @Mock
    private OccupancySlotMapper occupancySlotMapper;
    @Mock
    private OrderServiceClient orderServiceClient;

    private BookingCompensationProperties properties;
    private RecordingTransactionManager transactionManager;
    private BookingCompensationService service;

    @BeforeEach
    void setUp() {
        properties = new BookingCompensationProperties();
        properties.setEnabled(true);
        properties.setMaxAttempts(4);
        properties.setOrderCreateGraceSeconds(15L);
        properties.setStalePendingSeconds(60L);
        transactionManager = new RecordingTransactionManager();
        Clock clock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        service = new BookingCompensationService(
                compensationTaskMapper,
                bookingMapper,
                bookingIdempotencyMapper,
                occupancySlotMapper,
                orderServiceClient,
                properties,
                transactionManager,
                clock
        );
    }

    @Test
    void reconcileStaleBookings_shouldCreateFourTypedTasksFromSeparateScans() {
        BookingEntity orderPending = booking(101L, null, BookingStatus.ORDER_PENDING, 0L, 2);
        BookingEntity pendingPayment = booking(102L, 902L, BookingStatus.PENDING_PAYMENT, 1L, 2);
        BookingEntity confirming = booking(103L, 903L, BookingStatus.CONFIRMING, 2L, 2);
        BookingEntity releasing = booking(104L, 904L, BookingStatus.RELEASING, 2L, 2);

        LocalDateTime expectedCutoff = NOW_UTC.minusSeconds(60L);
        when(bookingMapper.findStaleOrderPending(expectedCutoff, 20)).thenReturn(List.of(orderPending));
        when(bookingMapper.findStalePendingPayment(expectedCutoff, 20)).thenReturn(List.of(pendingPayment));
        when(bookingMapper.findStaleConfirming(expectedCutoff, 20)).thenReturn(List.of(confirming));
        when(bookingMapper.findStaleReleasing(expectedCutoff, 20)).thenReturn(List.of(releasing));

        service.reconcileStaleBookings();

        ArgumentCaptor<BookingCompensationTaskEntity> captor = ArgumentCaptor.forClass(BookingCompensationTaskEntity.class);
        verify(compensationTaskMapper, times(4)).insertIgnore(captor.capture());

        List<BookingCompensationTaskEntity> tasks = captor.getAllValues();
        assertThat(tasks).extracting(BookingCompensationTaskEntity::getTaskType).containsExactly(
                CompensationTaskType.RECONCILE_ORDER_PENDING,
                CompensationTaskType.RECONCILE_PENDING_PAYMENT,
                CompensationTaskType.RECONCILE_CONFIRMING,
                CompensationTaskType.RECONCILE_RELEASING
        );
        assertThat(tasks).extracting(BookingCompensationTaskEntity::getBookingId)
                .containsExactly(101L, 102L, 103L, 104L);
        assertThat(tasks).extracting(BookingCompensationTaskEntity::getSourceEventId).containsExactly(
                "RECONCILE_ORDER_PENDING:101",
                "RECONCILE_PENDING_PAYMENT:102",
                "RECONCILE_CONFIRMING:103",
                "RECONCILE_RELEASING:104"
        );
    }

    @Test
    void reconcileStaleBookings_shouldDedupeSamePhaseAndAllowRecreationAcrossPhases() {
        Set<String> dedupeKeys = new HashSet<>();
        when(compensationTaskMapper.insertIgnore(any())).thenAnswer(invocation -> {
            BookingCompensationTaskEntity t = invocation.getArgument(0);
            String key = t.getTaskType() + "|" + t.getBookingId() + "|" + t.getSourceEventId();
            return dedupeKeys.add(key) ? 1 : 0;
        });

        LocalDateTime expectedCutoff = NOW_UTC.minusSeconds(60L);
        BookingEntity phase1 = booking(201L, null, BookingStatus.ORDER_PENDING, 0L, 1);
        when(bookingMapper.findStaleOrderPending(expectedCutoff, 20)).thenReturn(List.of(phase1));
        when(bookingMapper.findStalePendingPayment(expectedCutoff, 20)).thenReturn(List.of());
        when(bookingMapper.findStaleConfirming(expectedCutoff, 20)).thenReturn(List.of());
        when(bookingMapper.findStaleReleasing(expectedCutoff, 20)).thenReturn(List.of());

        service.reconcileStaleBookings();
        service.reconcileStaleBookings();
        assertThat(dedupeKeys).hasSize(1);

        // 同一 booking 先后进入 PENDING_PAYMENT、CONFIRMING、RELEASING 均允许新建对应阶段任务
        when(bookingMapper.findStaleOrderPending(expectedCutoff, 20)).thenReturn(List.of());
        when(bookingMapper.findStalePendingPayment(expectedCutoff, 20))
                .thenReturn(List.of(booking(201L, 901L, BookingStatus.PENDING_PAYMENT, 1L, 1)));
        when(bookingMapper.findStaleConfirming(expectedCutoff, 20))
                .thenReturn(List.of(booking(201L, 901L, BookingStatus.CONFIRMING, 2L, 1)));
        when(bookingMapper.findStaleReleasing(expectedCutoff, 20))
                .thenReturn(List.of(booking(201L, 901L, BookingStatus.RELEASING, 2L, 1)));

        service.reconcileStaleBookings();
        assertThat(dedupeKeys).containsExactlyInAnyOrder(
                "RECONCILE_ORDER_PENDING|201|RECONCILE_ORDER_PENDING:201",
                "RECONCILE_PENDING_PAYMENT|201|RECONCILE_PENDING_PAYMENT:201",
                "RECONCILE_CONFIRMING|201|RECONCILE_CONFIRMING:201",
                "RECONCILE_RELEASING|201|RECONCILE_RELEASING:201"
        );
    }

    @Test
    void handleOrderPending_whenOrderPendingPayment_shouldAdvanceBookingAndCompleteTask() {
        BookingEntity booking = booking(301L, null, BookingStatus.ORDER_PENDING, 0L, 2);
        BookingCompensationTaskEntity task = task(1L, 301L, null, CompensationTaskType.RECONCILE_ORDER_PENDING, 0);
        Instant deadline = FIXED_NOW.plusSeconds(600);
        LocalDateTime deadlineUtc = LocalDateTime.ofInstant(deadline, ZoneOffset.UTC);

        when(bookingMapper.selectById(301L)).thenReturn(booking);
        when(orderServiceClient.getOrderByBookingId(301L)).thenReturn(
                new OrderLookupOutcome.Found(orderPayload("8801", "PENDING_PAYMENT", null, deadline))
        );
        when(bookingMapper.markPendingPaymentByVersion(301L, 8801L, deadlineUtc, 0L, NOW_UTC)).thenReturn(1);

        service.handleSingleTask(task);

        assertThat(transactionManager.commitCount).isEqualTo(1);
        verify(occupancySlotMapper).updateHoldExpiresAtByBookingId(301L, deadlineUtc, NOW_UTC);
        verify(bookingIdempotencyMapper).updateCompensatingByBookingId(
                301L, BookingIdempotencyStatus.SUCCEEDED, "SUCCESS", NOW_UTC
        );
        verify(compensationTaskMapper).markDone(1L, 8801L, NOW_UTC);
    }

    @Test
    void handlePendingPayment_whenOrderStillPendingPayment_shouldSyncHoldExpiresAtAndKeepRetryingWithoutMarkDone() {
        LocalDateTime staleHoldExpiresAt = NOW_UTC.minusMinutes(1);
        BookingEntity booking = booking(302L, 8802L, BookingStatus.PENDING_PAYMENT, 1L, 2);
        booking.setHoldExpiresAt(staleHoldExpiresAt);
        BookingCompensationTaskEntity task = task(2L, 302L, 8802L, CompensationTaskType.RECONCILE_PENDING_PAYMENT, 0);
        Instant authoritativeDeadline = FIXED_NOW.minusSeconds(10);
        LocalDateTime deadlineUtc = LocalDateTime.ofInstant(authoritativeDeadline, ZoneOffset.UTC);

        when(bookingMapper.selectById(302L)).thenReturn(booking);
        when(orderServiceClient.getOrderByBookingId(302L)).thenReturn(
                new OrderLookupOutcome.Found(orderPayload("8802", "PENDING_PAYMENT", null, authoritativeDeadline))
        );
        when(bookingMapper.syncPendingPaymentHoldExpiresAt(302L, 8802L, deadlineUtc, 1L, NOW_UTC)).thenReturn(1);

        service.handleSingleTask(task);

        assertThat(transactionManager.commitCount).isEqualTo(1);
        verify(bookingMapper).syncPendingPaymentHoldExpiresAt(302L, 8802L, deadlineUtc, 1L, NOW_UTC);
        verify(occupancySlotMapper).updateHoldExpiresAtByBookingId(302L, deadlineUtc, NOW_UTC);
        verify(compensationTaskMapper, never()).markDone(anyLong(), any(), any());
        verify(compensationTaskMapper).markRetry(
                2L, 1, NOW_UTC.plusSeconds(5L), "ORDER_STILL_PENDING_PAYMENT", NOW_UTC
        );
    }

    @Test
    void handlePendingPayment_whenOrderPaidAndAllSlotsMatch_shouldConfirmAndCompleteTask() {
        BookingEntity booking = booking(303L, 8803L, BookingStatus.PENDING_PAYMENT, 1L, 2);
        BookingCompensationTaskEntity task = task(3L, 303L, 8803L, CompensationTaskType.RECONCILE_PENDING_PAYMENT, 0);

        when(bookingMapper.selectById(303L)).thenReturn(booking);
        when(orderServiceClient.getOrderByBookingId(303L)).thenReturn(
                new OrderLookupOutcome.Found(orderPayload("8803", "PAID", null, FIXED_NOW.plusSeconds(600)))
        );
        when(bookingMapper.markConfirmedByVersion(303L, 8803L, BookingStatus.PENDING_PAYMENT, 1L, NOW_UTC))
                .thenReturn(1);
        when(occupancySlotMapper.countConfirmedByBookingId(303L)).thenReturn(2);

        service.handleSingleTask(task);

        assertThat(transactionManager.commitCount).isEqualTo(1);
        assertThat(transactionManager.rollbackCount).isZero();
        verify(occupancySlotMapper).confirmHeldSlotsByBookingId(303L, NOW_UTC);
        verify(bookingIdempotencyMapper).updateCompensatingByBookingId(
                303L, BookingIdempotencyStatus.SUCCEEDED, "SUCCESS", NOW_UTC
        );
        verify(compensationTaskMapper).markDone(3L, 8803L, NOW_UTC);
    }

    @Test
    void handlePendingPayment_whenOrderPaidButSlotCountMismatch_shouldRollbackAndHandoffToConfirming() {
        BookingEntity booking = booking(304L, 8804L, BookingStatus.PENDING_PAYMENT, 1L, 2);
        BookingCompensationTaskEntity task = task(4L, 304L, 8804L, CompensationTaskType.RECONCILE_PENDING_PAYMENT, 0);

        when(bookingMapper.selectById(304L)).thenReturn(booking);
        when(orderServiceClient.getOrderByBookingId(304L)).thenReturn(
                new OrderLookupOutcome.Found(orderPayload("8804", "PAID", null, FIXED_NOW.plusSeconds(600)))
        );
        when(bookingMapper.markConfirmedByVersion(304L, 8804L, BookingStatus.PENDING_PAYMENT, 1L, NOW_UTC))
                .thenReturn(1);
        when(occupancySlotMapper.countConfirmedByBookingId(304L)).thenReturn(1);
        when(bookingMapper.markConfirmingByVersion(304L, 8804L, 1L, NOW_UTC)).thenReturn(1);

        service.handleSingleTask(task);

        // 第一次确认事务必须完整回滚，随后第二次事务切至 CONFIRMING 并转交 RECONCILE_CONFIRMING
        assertThat(transactionManager.rollbackCount).isEqualTo(1);
        assertThat(transactionManager.commitCount).isEqualTo(1);

        ArgumentCaptor<BookingCompensationTaskEntity> handoffCaptor =
                ArgumentCaptor.forClass(BookingCompensationTaskEntity.class);
        verify(compensationTaskMapper).insertIgnore(handoffCaptor.capture());
        BookingCompensationTaskEntity handoff = handoffCaptor.getValue();
        assertThat(handoff.getTaskType()).isEqualTo(CompensationTaskType.RECONCILE_CONFIRMING);
        assertThat(handoff.getSourceEventId()).isEqualTo("RECONCILE_CONFIRMING:304");
        assertThat(handoff.getLastErrorCode()).isEqualTo("OCCUPANCY_COUNT_MISMATCH");
        verify(compensationTaskMapper).markDone(4L, 8804L, NOW_UTC);
    }

    @Test
    void handlePendingPayment_whenOrderClosedTimeoutOrUserCancel_shouldReleaseAndSetProperTerminalStatus() {
        BookingEntity timeoutBooking = booking(305L, 8805L, BookingStatus.PENDING_PAYMENT, 1L, 1);
        BookingCompensationTaskEntity timeoutTask =
                task(5L, 305L, 8805L, CompensationTaskType.RECONCILE_PENDING_PAYMENT, 0);
        when(bookingMapper.selectById(305L)).thenReturn(timeoutBooking);
        when(orderServiceClient.getOrderByBookingId(305L)).thenReturn(
                new OrderLookupOutcome.Found(orderPayload("8805", "CLOSED", "TIMEOUT", FIXED_NOW.minusSeconds(60)))
        );
        when(bookingMapper.markClosedByVersion(
                305L, 8805L, BookingStatus.EXPIRED, BookingStatus.PENDING_PAYMENT, 1L, NOW_UTC
        )).thenReturn(1);

        service.handleSingleTask(timeoutTask);
        verify(occupancySlotMapper).deleteHeldOrReleasingByBookingId(305L);
        verify(compensationTaskMapper).markDone(5L, 8805L, NOW_UTC);

        BookingEntity cancelBooking = booking(306L, 8806L, BookingStatus.PENDING_PAYMENT, 1L, 1);
        BookingCompensationTaskEntity cancelTask =
                task(6L, 306L, 8806L, CompensationTaskType.RECONCILE_PENDING_PAYMENT, 0);
        when(bookingMapper.selectById(306L)).thenReturn(cancelBooking);
        when(orderServiceClient.getOrderByBookingId(306L)).thenReturn(
                new OrderLookupOutcome.Found(orderPayload("8806", "CLOSED", "USER_CANCEL", FIXED_NOW.plusSeconds(60)))
        );
        when(bookingMapper.markClosedByVersion(
                306L, 8806L, BookingStatus.CANCELLED, BookingStatus.PENDING_PAYMENT, 1L, NOW_UTC
        )).thenReturn(1);

        service.handleSingleTask(cancelTask);
        verify(occupancySlotMapper).deleteHeldOrReleasingByBookingId(306L);
        verify(compensationTaskMapper).markDone(6L, 8806L, NOW_UTC);
    }

    @Test
    void handleConfirming_shouldConfirmLocallyWithoutOrderServiceCall() {
        BookingEntity booking = booking(401L, 9401L, BookingStatus.CONFIRMING, 2L, 2);
        BookingCompensationTaskEntity task = task(7L, 401L, 9401L, CompensationTaskType.RECONCILE_CONFIRMING, 0);

        when(bookingMapper.selectById(401L)).thenReturn(booking);
        when(bookingMapper.markConfirmedByVersion(401L, 9401L, BookingStatus.CONFIRMING, 2L, NOW_UTC)).thenReturn(1);
        when(occupancySlotMapper.countConfirmedByBookingId(401L)).thenReturn(2);

        service.handleSingleTask(task);

        verifyNoInteractions(orderServiceClient);
        assertThat(transactionManager.commitCount).isEqualTo(1);
        verify(occupancySlotMapper).confirmHeldSlotsByBookingId(401L, NOW_UTC);
        verify(compensationTaskMapper).markDone(7L, 9401L, NOW_UTC);
    }

    @Test
    void handleConfirming_whenSlotCountMismatch_shouldRollbackAndRetryUntilDead() {
        BookingEntity booking = booking(402L, 9402L, BookingStatus.CONFIRMING, 2L, 2);
        BookingCompensationTaskEntity task = task(8L, 402L, 9402L, CompensationTaskType.RECONCILE_CONFIRMING, 3);

        when(bookingMapper.selectById(402L)).thenReturn(booking);
        when(bookingMapper.markConfirmedByVersion(402L, 9402L, BookingStatus.CONFIRMING, 2L, NOW_UTC)).thenReturn(1);
        when(occupancySlotMapper.countConfirmedByBookingId(402L)).thenReturn(1);

        service.handleSingleTask(task);

        verifyNoInteractions(orderServiceClient);
        assertThat(transactionManager.rollbackCount).isEqualTo(1);
        assertThat(transactionManager.commitCount).isZero();
        verify(compensationTaskMapper, never()).markDone(anyLong(), any(), any());
        verify(compensationTaskMapper).markDead(8L, 4, "OCCUPANCY_COUNT_MISMATCH", NOW_UTC);
    }

    @Test
    void handleReleasing_whenOrderClosed_shouldReleaseSlotsAndMarkClosedTerminalStatus() {
        BookingEntity booking = booking(501L, 9501L, BookingStatus.RELEASING, 3L, 2);
        BookingCompensationTaskEntity task = task(9L, 501L, 9501L, CompensationTaskType.RECONCILE_RELEASING, 0);

        when(bookingMapper.selectById(501L)).thenReturn(booking);
        when(orderServiceClient.getOrderByBookingId(501L)).thenReturn(
                new OrderLookupOutcome.Found(orderPayload("9501", "CLOSED", "USER_CANCEL", FIXED_NOW.plusSeconds(300)))
        );
        when(bookingMapper.markClosedByVersion(
                501L, 9501L, BookingStatus.CANCELLED, BookingStatus.RELEASING, 3L, NOW_UTC
        )).thenReturn(1);

        service.handleSingleTask(task);

        assertThat(transactionManager.commitCount).isEqualTo(1);
        verify(occupancySlotMapper).deleteHeldOrReleasingByBookingId(501L);
        verify(compensationTaskMapper).markDone(9L, 9501L, NOW_UTC);
    }

    @Test
    void handleReleasing_whenOrderNotClosed_shouldRefuseReleaseAndRetry() {
        BookingEntity booking = booking(502L, 9502L, BookingStatus.RELEASING, 3L, 2);
        BookingCompensationTaskEntity task = task(10L, 502L, 9502L, CompensationTaskType.RECONCILE_RELEASING, 0);

        when(bookingMapper.selectById(502L)).thenReturn(booking);
        when(orderServiceClient.getOrderByBookingId(502L)).thenReturn(
                new OrderLookupOutcome.Found(orderPayload("9502", "PAID", null, FIXED_NOW.plusSeconds(300)))
        );

        service.handleSingleTask(task);

        verify(occupancySlotMapper, never()).deleteHeldOrReleasingByBookingId(anyLong());
        verify(bookingMapper, never()).markClosedByVersion(anyLong(), any(), any(), any(), anyLong(), any());
        verify(compensationTaskMapper).markRetry(
                10L, 1, NOW_UTC.plusSeconds(5L), "ORDER_NOT_CLOSED_FOR_RELEASING", NOW_UTC
        );
    }

    @Test
    void handleTask_whenOrderServiceUnavailable_shouldRetryWithBackoffAndEventuallyDead() {
        BookingEntity booking = booking(601L, 9601L, BookingStatus.PENDING_PAYMENT, 1L, 1);
        BookingCompensationTaskEntity firstFail =
                task(11L, 601L, 9601L, CompensationTaskType.RECONCILE_PENDING_PAYMENT, 1);

        when(bookingMapper.selectById(601L)).thenReturn(booking);
        when(orderServiceClient.getOrderByBookingId(601L))
                .thenReturn(new OrderLookupOutcome.Unavailable("ResourceAccessException"));

        service.handleSingleTask(firstFail);

        verify(compensationTaskMapper).markRetry(
                11L, 2, NOW_UTC.plusSeconds(10L), "ResourceAccessException", NOW_UTC
        );

        BookingCompensationTaskEntity finalFail =
                task(12L, 601L, 9601L, CompensationTaskType.RECONCILE_PENDING_PAYMENT, 3);
        service.handleSingleTask(finalFail);

        verify(compensationTaskMapper).markDead(12L, 4, "ResourceAccessException", NOW_UTC);
    }

    @Test
    void handleOldTask_shouldNeverOverwriteNewerStateEitherBeforeRpcOrOnVersionConflict() {
        // 场景 A：旧任务 RECONCILE_ORDER_PENDING 查到 booking 已推进到 CONFIRMING，直接结束旧任务且不反查订单
        BookingEntity confirming = booking(701L, 9701L, BookingStatus.CONFIRMING, 2L, 2);
        BookingCompensationTaskEntity staleOrderPendingTask =
                task(13L, 701L, null, CompensationTaskType.RECONCILE_ORDER_PENDING, 0);
        when(bookingMapper.selectById(701L)).thenReturn(confirming);

        service.handleSingleTask(staleOrderPendingTask);

        verifyNoInteractions(orderServiceClient);
        verify(compensationTaskMapper).markDone(13L, 9701L, NOW_UTC);

        // 场景 B：检查时还是 PENDING_PAYMENT，反查期间并发推进至 CONFIRMING（version 从 1 -> 2），条件更新返回 0 行
        BookingEntity staleSnapshot = booking(702L, 9702L, BookingStatus.PENDING_PAYMENT, 1L, 2);
        BookingEntity concurrentUpdated = booking(702L, 9702L, BookingStatus.CONFIRMING, 2L, 2);
        BookingCompensationTaskEntity stalePendingPaymentTask =
                task(14L, 702L, 9702L, CompensationTaskType.RECONCILE_PENDING_PAYMENT, 0);

        when(bookingMapper.selectById(702L)).thenReturn(staleSnapshot, concurrentUpdated);
        when(orderServiceClient.getOrderByBookingId(702L)).thenReturn(
                new OrderLookupOutcome.Found(orderPayload("9702", "CLOSED", "TIMEOUT", FIXED_NOW.minusSeconds(10)))
        );
        when(bookingMapper.markClosedByVersion(
                702L, 9702L, BookingStatus.EXPIRED, BookingStatus.PENDING_PAYMENT, 1L, NOW_UTC
        )).thenReturn(0);

        service.handleSingleTask(stalePendingPaymentTask);

        assertThat(transactionManager.rollbackCount).isEqualTo(1);
        verify(occupancySlotMapper, never()).deleteHeldOrReleasingByBookingId(702L);
        verify(compensationTaskMapper).markDone(14L, 9702L, NOW_UTC);
    }

    @Test
    void handleOrderNotFound_shouldRespectGracePeriodAndRejectBlindCompletionForPendingPayment() {
        BookingEntity freshOrderPending = booking(801L, null, BookingStatus.ORDER_PENDING, 0L, 1);
        freshOrderPending.setCreatedAt(NOW_UTC.minusSeconds(5));
        BookingCompensationTaskEntity taskInGrace =
                task(15L, 801L, null, CompensationTaskType.RECONCILE_ORDER_PENDING, 0);
        when(bookingMapper.selectById(801L)).thenReturn(freshOrderPending);
        when(orderServiceClient.getOrderByBookingId(801L)).thenReturn(new OrderLookupOutcome.NotFound());

        service.handleSingleTask(taskInGrace);

        verify(bookingMapper, never()).markCreateFailedByVersion(eq(801L), anyLong(), any());
        verify(compensationTaskMapper).markRetry(
                15L, 0, NOW_UTC.plusSeconds(5L), "WAITING_ORDER_GRACE", NOW_UTC
        );

        BookingEntity expiredOrderPending = booking(802L, null, BookingStatus.ORDER_PENDING, 0L, 1);
        expiredOrderPending.setCreatedAt(NOW_UTC.minusSeconds(30));
        BookingCompensationTaskEntity taskPastGrace =
                task(16L, 802L, null, CompensationTaskType.RECONCILE_ORDER_PENDING, 0);
        when(bookingMapper.selectById(802L)).thenReturn(expiredOrderPending);
        when(orderServiceClient.getOrderByBookingId(802L)).thenReturn(new OrderLookupOutcome.NotFound());
        when(bookingMapper.markCreateFailedByVersion(802L, 0L, NOW_UTC)).thenReturn(1);

        service.handleSingleTask(taskPastGrace);

        verify(occupancySlotMapper).deleteHeldOrReleasingByBookingId(802L);
        verify(bookingIdempotencyMapper).updateCompensatingByBookingId(
                802L, BookingIdempotencyStatus.FAILED, "ORDER_NOT_CREATED", NOW_UTC
        );
        verify(compensationTaskMapper).markDone(16L, null, NOW_UTC);

        // PENDING_PAYMENT 状态异常查不到订单，不可标 DONE，必须告警重试
        BookingEntity anomalyPendingPayment = booking(803L, 9803L, BookingStatus.PENDING_PAYMENT, 1L, 1);
        BookingCompensationTaskEntity anomalyTask =
                task(17L, 803L, 9803L, CompensationTaskType.RECONCILE_PENDING_PAYMENT, 0);
        when(bookingMapper.selectById(803L)).thenReturn(anomalyPendingPayment);
        when(orderServiceClient.getOrderByBookingId(803L)).thenReturn(new OrderLookupOutcome.NotFound());

        service.handleSingleTask(anomalyTask);

        verify(compensationTaskMapper, never()).markDone(eq(17L), any(), any());
        verify(compensationTaskMapper).markRetry(
                17L, 1, NOW_UTC.plusSeconds(5L), "ORDER_NOT_FOUND_FOR_BOOKING", NOW_UTC
        );
    }

    private BookingEntity booking(Long bookingId, Long orderId, String status, Long version, int slotCount) {
        BookingEntity entity = new BookingEntity();
        entity.setBookingId(bookingId);
        entity.setUserId(1000L);
        entity.setVenueId(2000L);
        entity.setCourtId(3000L);
        entity.setMerchantIdSnapshot(4000L);
        entity.setVenueNameSnapshot("测试场馆");
        entity.setCourtCodeSnapshot("A1");
        entity.setSportTypeSnapshot("BADMINTON");
        entity.setBusinessDate(LocalDate.of(2026, 12, 2));
        entity.setVenueZoneId("Asia/Shanghai");
        entity.setSlotCount(slotCount);
        entity.setQuotedTotalAmount(new BigDecimal("100.00"));
        entity.setHoldExpiresAt(NOW_UTC.plusMinutes(15));
        entity.setOrderId(orderId);
        entity.setBookingStatus(status);
        entity.setCreatedAt(NOW_UTC.minusMinutes(2));
        entity.setUpdatedAt(NOW_UTC.minusMinutes(2));
        entity.setVersion(version);
        return entity;
    }

    private BookingCompensationTaskEntity task(
            Long taskId,
            Long bookingId,
            Long orderId,
            String taskType,
            int attemptCount
    ) {
        BookingCompensationTaskEntity entity = new BookingCompensationTaskEntity();
        entity.setTaskId(taskId);
        entity.setBookingId(bookingId);
        entity.setOrderId(orderId);
        entity.setTaskType(taskType);
        entity.setSourceEventId(CompensationTaskType.sourceEventId(taskType, bookingId));
        entity.setTaskStatus(attemptCount == 0 ? CompensationTaskStatus.PENDING : CompensationTaskStatus.RETRYING);
        entity.setAttemptCount(attemptCount);
        entity.setNextAttemptAt(NOW_UTC);
        entity.setCreatedAt(NOW_UTC.minusMinutes(1));
        entity.setUpdatedAt(NOW_UTC.minusMinutes(1));
        return entity;
    }

    private OrderStatusPayload orderPayload(String orderId, String orderStatus, String closeReason, Instant deadline) {
        return new OrderStatusPayload(
                orderId,
                "ORD-" + orderId,
                "1",
                "1000",
                orderStatus,
                closeReason,
                deadline,
                new BigDecimal("100.00"),
                "PAID".equals(orderStatus) ? FIXED_NOW : null,
                "CLOSED".equals(orderStatus) ? FIXED_NOW : null,
                FIXED_NOW.minusSeconds(120)
        );
    }

    private static final class RecordingTransactionManager extends AbstractPlatformTransactionManager {

        private int commitCount;
        private int rollbackCount;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            commitCount++;
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            rollbackCount++;
        }
    }
}
