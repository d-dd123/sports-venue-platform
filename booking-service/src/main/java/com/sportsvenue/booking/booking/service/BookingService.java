package com.sportsvenue.booking.booking.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sportsvenue.booking.booking.constant.BookingIdempotencyStatus;
import com.sportsvenue.booking.booking.constant.BookingStatus;
import com.sportsvenue.booking.booking.constant.CompensationTaskStatus;
import com.sportsvenue.booking.booking.constant.CompensationTaskType;
import com.sportsvenue.booking.booking.dto.BookingCancelResult;
import com.sportsvenue.booking.booking.dto.BookingCreateResult;
import com.sportsvenue.booking.booking.dto.BookingDetail;
import com.sportsvenue.booking.booking.dto.BookingSummary;
import com.sportsvenue.booking.booking.dto.CreateBookingRequest;
import com.sportsvenue.booking.booking.entity.BookingCompensationTaskEntity;
import com.sportsvenue.booking.booking.entity.BookingEntity;
import com.sportsvenue.booking.booking.entity.BookingIdempotencyEntity;
import com.sportsvenue.booking.booking.entity.BookingSlotEntity;
import com.sportsvenue.booking.booking.exception.BookingAccessDeniedException;
import com.sportsvenue.booking.booking.exception.BookingConflictException;
import com.sportsvenue.booking.booking.exception.BookingNotFoundException;
import com.sportsvenue.booking.booking.exception.InvalidBookingRequestException;
import com.sportsvenue.booking.booking.mapper.BookingCompensationTaskMapper;
import com.sportsvenue.booking.booking.mapper.BookingIdempotencyMapper;
import com.sportsvenue.booking.booking.mapper.BookingMapper;
import com.sportsvenue.booking.booking.mapper.BookingSlotMapper;
import com.sportsvenue.booking.booking.support.BookingRequestHashSupport;
import com.sportsvenue.booking.booking.support.OrderServiceClient;
import com.sportsvenue.booking.booking.support.OrderServiceClient.CreateOrderCommand;
import com.sportsvenue.booking.booking.support.OrderServiceClient.CreateOrderOutcome;
import com.sportsvenue.booking.booking.support.OrderServiceClient.CreateOrderSlotCommand;
import com.sportsvenue.booking.booking.support.OrderServiceClient.OrderLookupOutcome;
import com.sportsvenue.booking.booking.support.OrderServiceClient.OrderStatusPayload;
import com.sportsvenue.booking.booking.support.OrderServiceClient.RefundOrderCommand;
import com.sportsvenue.booking.booking.support.OrderServiceClient.RefundOrderOutcome;
import com.sportsvenue.booking.occupancy.constant.OccupancyStatus;
import com.sportsvenue.booking.occupancy.dto.OccupiedSlotOwnerRow;
import com.sportsvenue.booking.occupancy.entity.OccupancySlotEntity;
import com.sportsvenue.booking.occupancy.mapper.OccupancySlotMapper;
import com.sportsvenue.booking.occupancy.support.OccupiedSlotCacheSupport;
import com.sportsvenue.booking.occupancy.support.OccupiedSlotCacheSupport.OccupiedLookup;
import com.sportsvenue.booking.occupancy.support.SlotRedisLockSupport;
import com.sportsvenue.booking.shared.exception.BookingServiceUnavailableException;
import com.sportsvenue.booking.shared.support.VenueRulesClient;
import com.sportsvenue.booking.shared.support.VenueRulesClient.VenueBookingRulesPayload;
import com.sportsvenue.booking.shared.support.VenueRulesClient.VenueRuleCourtPayload;
import com.sportsvenue.booking.shared.support.VenueSlotPricingSupport;
import com.sportsvenue.booking.shared.support.VenueSlotPricingSupport.NormalizedPriceRule;
import com.sportsvenue.booking.shared.support.VenueSlotPricingSupport.RawHourlySlot;
import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.common.response.PageResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 预约核心业务服务：负责预约提交（校验、变价保护、Redis+Lua 前置锁、MySQL 占片、同步建单与异常登记）与个人预约查询。
 */
@Service
public class BookingService {

    private static final Logger log = LoggerFactory.getLogger(BookingService.class);
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999999.99");
    private static final String VENUE_STATUS_OPEN = "OPEN";
    private static final String VENUE_STATUS_PAUSED = "PAUSED";
    private static final int MAX_ADVANCE_DAYS = 6;
    private static final int MAX_ACTIVE_UNPAID_BOOKINGS = 1;
    private static final long HOLD_WINDOW_MINUTES = 15L;
    private static final long IDEMPOTENCY_TTL_HOURS = 24L;
    private static final long INITIAL_COMPENSATION_DELAY_SECONDS = 5L;
    private static final String CODE_BOOKING_ORDER_PENDING = "BOOKING_ORDER_PENDING";
    private static final String CODE_BOOKING_CANCEL_PENDING = "BOOKING_CANCEL_PENDING";
    private static final long CANCEL_BEFORE_START_HOURS = 2L;
    private static final Set<String> VALID_BOOKING_STATUSES = Set.of(
            BookingStatus.CREATING,
            BookingStatus.ORDER_PENDING,
            BookingStatus.PENDING_PAYMENT,
            BookingStatus.CONFIRMING,
            BookingStatus.CONFIRMED,
            BookingStatus.CANCEL_PENDING,
            BookingStatus.RELEASING,
            BookingStatus.CANCELLED,
            BookingStatus.EXPIRED,
            BookingStatus.CREATE_FAILED
    );

    private final BookingMapper bookingMapper;
    private final BookingSlotMapper bookingSlotMapper;
    private final BookingIdempotencyMapper bookingIdempotencyMapper;
    private final BookingCompensationTaskMapper compensationTaskMapper;
    private final OccupancySlotMapper occupancySlotMapper;
    private final VenueRulesClient venueRulesClient;
    private final VenueSlotPricingSupport slotPricingSupport;
    private final SlotRedisLockSupport slotRedisLockSupport;
    private final OccupiedSlotCacheSupport occupiedSlotCacheSupport;
    private final OrderServiceClient orderServiceClient;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public BookingService(
            BookingMapper bookingMapper,
            BookingSlotMapper bookingSlotMapper,
            BookingIdempotencyMapper bookingIdempotencyMapper,
            BookingCompensationTaskMapper compensationTaskMapper,
            OccupancySlotMapper occupancySlotMapper,
            VenueRulesClient venueRulesClient,
            VenueSlotPricingSupport slotPricingSupport,
            SlotRedisLockSupport slotRedisLockSupport,
            OccupiedSlotCacheSupport occupiedSlotCacheSupport,
            OrderServiceClient orderServiceClient,
            PlatformTransactionManager transactionManager,
            Clock applicationClock
    ) {
        this.bookingMapper = bookingMapper;
        this.bookingSlotMapper = bookingSlotMapper;
        this.bookingIdempotencyMapper = bookingIdempotencyMapper;
        this.compensationTaskMapper = compensationTaskMapper;
        this.occupancySlotMapper = occupancySlotMapper;
        this.venueRulesClient = venueRulesClient;
        this.slotPricingSupport = slotPricingSupport;
        this.slotRedisLockSupport = slotRedisLockSupport;
        this.occupiedSlotCacheSupport = occupiedSlotCacheSupport;
        this.orderServiceClient = orderServiceClient;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.clock = applicationClock;
    }

    /**
     * 创建预约并锁定连续时间片，同步向 order-service 建单；结果未知时返回 202 并进入后台补偿。
     */
    public BookingCreationOutcome createBooking(
            AuthenticatedUser currentUser,
            String rawIdempotencyKey,
            CreateBookingRequest request
    ) {
        String idempotencyKey = normalizeIdempotencyKey(rawIdempotencyKey);
        ValidatedBookingInput input = validateCreateRequest(request);
        // 入口 0 I/O 粗粒度日期拦截，越界日期不触发任何 DB / Redis / 下游调用
        validateCoarseBusinessDate(request.businessDate());

        Long userId = currentUser.userId();
        byte[] requestHash = BookingRequestHashSupport.hashCreateBookingRequest(
                userId,
                input.venueId(),
                input.courtId(),
                request.businessDate(),
                input.expectedTotalAmount(),
                input.sortedSlotStarts()
        );

        // 第 1 层防线：Redis 已占片只读快检（单次 MGET，非本人占用直接 0 SQL 返回 409）
        OccupiedLookup redisOccupied = occupiedSlotCacheSupport.lookupOccupied(
                input.courtId(),
                input.sortedSlotStarts(),
                userId
        );
        if (redisOccupied instanceof OccupiedLookup.OccupiedByOther) {
            throw new BookingConflictException("SLOT_ALREADY_OCCUPIED", "所选时间片已被他人抢占，请重新选择");
        }
        if (redisOccupied instanceof OccupiedLookup.OccupiedBySelf) {
            BookingIdempotencyEntity selfExisting = findIdempotencySafely(userId, idempotencyKey);
            if (selfExisting != null) {
                return handleExistingIdempotency(selfExisting, requestHash);
            }
            throw new BookingConflictException("SLOT_ALREADY_OCCUPIED", "所选时间片已被他人抢占，请重新选择");
        }

        // 第 2 层防线：MySQL occupancy_slot 聚簇主键只读快检（命中则按需回填 30s 短缓存，0 写事务 / 0 回滚）
        List<LocalDateTime> slotStartsUtc = input.sortedSlotStarts().stream()
                .map(instant -> LocalDateTime.ofInstant(instant, ZoneOffset.UTC))
                .toList();
        List<OccupiedSlotOwnerRow> dbOccupied = findOccupiedSlotOwnersSafely(input.courtId(), slotStartsUtc);
        if (!dbOccupied.isEmpty()) {
            occupiedSlotCacheSupport.backfillOccupied(dbOccupied);
            boolean allOwnedByCurrentUser = dbOccupied.stream()
                    .allMatch(row -> userId.equals(row.ownerUserId()));
            if (allOwnedByCurrentUser) {
                BookingIdempotencyEntity selfExisting = findIdempotencySafely(userId, idempotencyKey);
                if (selfExisting != null) {
                    return handleExistingIdempotency(selfExisting, requestHash);
                }
            }
            throw new BookingConflictException("SLOT_ALREADY_OCCUPIED", "所选时间片已被他人抢占，请重新选择");
        }

        // 第 3 层防线：先抢 Redis 互斥锁，拦截开抢第 0ms 瞬时并发（避免全量请求锁前穿透幂等表与规则报价）
        String lockToken = UUID.randomUUID().toString();
        if (!slotRedisLockSupport.tryLockUser(userId, lockToken)) {
            throw new BookingConflictException(
                    "PENDING_BOOKING_LIMIT_EXCEEDED",
                    "您当前有正在处理中的预约请求，请稍后再试"
            );
        }

        BookingIdempotencyEntity matchedIdempotency = null;
        HoldStepResult holdStep = null;
        DuplicateKeyException holdDuplicateConflict = null;
        try {
            if (!slotRedisLockSupport.tryLock(input.courtId(), input.sortedSlotStarts(), lockToken)) {
                throw new BookingConflictException("SLOT_ALREADY_OCCUPIED", "所选时间片已被他人抢占，请重新选择");
            }
            try {
                // 仅锁胜出者查 1 次幂等与规则报价；若命中历史已取消/失败旧键则放锁后在锁外回放
                matchedIdempotency = findIdempotencySafely(userId, idempotencyKey);
                if (matchedIdempotency == null) {
                    QuotedBookingPlan quotedPlan = validateVenueAndQuote(input, request.businessDate());
                    try {
                        holdStep = transactionTemplate.execute(status ->
                                executeHoldInTransaction(userId, idempotencyKey, requestHash, input, request.businessDate(), quotedPlan)
                        );
                    } catch (DuplicateKeyException ex) {
                        holdDuplicateConflict = ex;
                    } catch (DataAccessException ex) {
                        log.error("预约锁占本地事务失败，userId={}，venueId={}，courtId={}",
                                userId, input.venueId(), input.courtId(), ex);
                        throw new BookingServiceUnavailableException("预约服务暂不可用，请稍后重试");
                    }
                }
            } finally {
                slotRedisLockSupport.unlock(input.courtId(), input.sortedSlotStarts(), lockToken);
            }
        } finally {
            slotRedisLockSupport.unlockUser(userId, lockToken);
        }

        if (matchedIdempotency != null) {
            return handleExistingIdempotency(matchedIdempotency, requestHash);
        }
        if (holdDuplicateConflict != null) {
            return resolveHoldDuplicateConflict(userId, idempotencyKey, requestHash, holdDuplicateConflict);
        }
        if (holdStep == null) {
            throw new BookingServiceUnavailableException("预约处理异常，请稍后重试");
        }
        if (holdStep.existingIdempotency() != null) {
            return handleExistingIdempotency(holdStep.existingIdempotency(), requestHash);
        }

        return createOrderAndFinalize(idempotencyKey, holdStep.booking(), holdStep.slots());
    }

    /**
     * 分页查询当前用户预约列表。
     */
    public PageResult<BookingSummary> listMyBookings(
            AuthenticatedUser currentUser,
            int page,
            int pageSize,
            String rawStatus
    ) {
        if (page < 1 || page > 1000) {
            throw new InvalidBookingRequestException("page 必须在 1 到 1000 之间");
        }
        if (pageSize < 1 || pageSize > 100) {
            throw new InvalidBookingRequestException("pageSize 必须在 1 到 100 之间");
        }
        String normalizedStatus = null;
        if (rawStatus != null && !rawStatus.isBlank()) {
            normalizedStatus = rawStatus.trim().toUpperCase();
            if (!VALID_BOOKING_STATUSES.contains(normalizedStatus)) {
                throw new InvalidBookingRequestException("无效的预约状态: " + rawStatus);
            }
        }

        LambdaQueryWrapper<BookingEntity> query = new LambdaQueryWrapper<BookingEntity>()
                .eq(BookingEntity::getUserId, currentUser.userId())
                .eq(normalizedStatus != null, BookingEntity::getBookingStatus, normalizedStatus)
                .orderByDesc(BookingEntity::getCreatedAt)
                .orderByDesc(BookingEntity::getBookingId);

        try {
            Page<BookingEntity> mpPage = bookingMapper.selectPage(new Page<>(page, pageSize), query);
            List<BookingSummary> items = mpPage.getRecords().stream()
                    .map(BookingSummary::from)
                    .toList();
            return new PageResult<>(items, mpPage.getCurrent(), mpPage.getSize(), mpPage.getTotal());
        } catch (DataAccessException ex) {
            log.error("查询用户预约列表失败，userId={}", currentUser.userId(), ex);
            throw new BookingServiceUnavailableException("预约查询服务暂不可用，请稍后重试");
        }
    }

    /**
     * 查询本人单笔预约详情（含时间片明细）。
     */
    public BookingDetail getBookingDetail(AuthenticatedUser currentUser, String rawBookingId) {
        Long bookingId = parsePositiveId(rawBookingId, "bookingId");
        try {
            BookingEntity booking = bookingMapper.selectById(bookingId);
            if (booking == null) {
                throw new BookingNotFoundException("预约记录不存在");
            }
            if (!booking.getUserId().equals(currentUser.userId())) {
                throw new BookingAccessDeniedException("无权访问他人预约");
            }
            List<BookingSlotEntity> slots = bookingSlotMapper.findByBookingIdOrderBySlotStart(bookingId);
            return BookingDetail.from(booking, slots);
        } catch (DataAccessException ex) {
            log.error("查询预约详情失败，bookingId={}", bookingId, ex);
            throw new BookingServiceUnavailableException("预约查询服务暂不可用，请稍后重试");
        }
    }

    /**
     * 用户支付成功后主动取消整笔已确认预约：
     * 1) 校验归属、状态（仅 CONFIRMED）与场馆当地时间开始前至少 2 小时的截止时间；
     * 2) 本地事务置 CANCEL_PENDING（不立即删占片），同步调用 order-service 发起幂等全额退款；
     * 3) 退款成功或结果未知时保持 CANCEL_PENDING 并登记 RECONCILE_CANCEL_PENDING 兜底，等待 ORDER_REFUNDED 事件释放占片；
     * 4) 仅在订单明确拒绝且核实订单仍为未退款已支付状态时，将预约恢复为 CONFIRMED。
     */
    public BookingCancelOutcome cancelPaidBooking(
            AuthenticatedUser currentUser,
            String rawBookingId,
            String rawIdempotencyKey
    ) {
        String idempotencyKey = normalizeIdempotencyKey(rawIdempotencyKey);
        Long bookingId = parsePositiveId(rawBookingId, "bookingId");
        Long userId = currentUser.userId();
        byte[] requestHash = BookingRequestHashSupport.hashCancelBookingRequest(userId, bookingId);

        BookingIdempotencyEntity preExisting = findIdempotencySafely(userId, idempotencyKey);
        if (preExisting != null) {
            return handleExistingCancelIdempotency(preExisting, bookingId, requestHash);
        }

        CancelEnterStepResult enterStep;
        try {
            enterStep = transactionTemplate.execute(status ->
                    executeEnterCancelPendingInTransaction(userId, bookingId, idempotencyKey, requestHash)
            );
        } catch (DuplicateKeyException ex) {
            BookingIdempotencyEntity existing = findIdempotencySafely(userId, idempotencyKey);
            if (existing != null) {
                return handleExistingCancelIdempotency(existing, bookingId, requestHash);
            }
            throw new BookingConflictException("BOOKING_CANCEL_CONFLICT", "预约取消发生并发冲突，请稍后刷新查看");
        } catch (DataAccessException ex) {
            log.error("进入支付后取消处理中状态失败，bookingId={}，userId={}", bookingId, userId, ex);
            throw new BookingServiceUnavailableException("预约服务暂不可用，请稍后重试");
        }

        if (enterStep == null) {
            throw new BookingServiceUnavailableException("取消预约处理异常，请稍后重试");
        }
        if (enterStep.existingIdempotency() != null) {
            return handleExistingCancelIdempotency(enterStep.existingIdempotency(), bookingId, requestHash);
        }

        return requestOrderRefundAndTrack(idempotencyKey, enterStep.booking(), enterStep.cancelDeadlineUtc());
    }

    private CancelEnterStepResult executeEnterCancelPendingInTransaction(
            Long userId,
            Long bookingId,
            String idempotencyKey,
            byte[] requestHash
    ) {
        BookingIdempotencyEntity existingIdem = bookingIdempotencyMapper.findByKey(userId, idempotencyKey);
        if (existingIdem != null) {
            return new CancelEnterStepResult(existingIdem, null, null);
        }

        BookingEntity booking = bookingMapper.findByIdForUpdate(bookingId);
        if (booking == null) {
            throw new BookingNotFoundException("预约记录不存在");
        }
        if (!booking.getUserId().equals(userId)) {
            throw new BookingAccessDeniedException("无权取消他人预约");
        }

        if (BookingStatus.CANCEL_PENDING.equals(booking.getBookingStatus())) {
            throw new BookingConflictException("BOOKING_CANCEL_IN_PROGRESS", "取消预约正在处理中，请稍后刷新查看");
        }
        if (BookingStatus.CANCELLED.equals(booking.getBookingStatus())) {
            throw new BookingConflictException("BOOKING_ALREADY_CANCELLED", "该预约已取消，请勿重复操作");
        }
        if (!BookingStatus.CONFIRMED.equals(booking.getBookingStatus())) {
            throw new BookingConflictException("BOOKING_NOT_CONFIRMED", "仅已支付确认的预约支持申请取消退款");
        }
        if (booking.getOrderId() == null) {
            throw new BookingConflictException("BOOKING_MISSING_ORDER", "预约关联订单尚未同步完成，请稍后重试");
        }

        List<BookingSlotEntity> slots = bookingSlotMapper.findByBookingIdOrderBySlotStart(bookingId);
        if (slots == null || slots.isEmpty()) {
            throw new BookingConflictException("BOOKING_SLOTS_MISSING", "预约时段明细缺失，暂无法取消");
        }

        Instant firstSlotStartUtc = slots.get(0).getSlotStartAtUtc().toInstant(ZoneOffset.UTC);
        ZoneId venueZone = slotPricingSupport.resolveZoneId(booking.getVenueId(), booking.getVenueZoneId());
        Instant cancelDeadlineUtc = booking.getCancelDeadlineAt() != null
                ? booking.getCancelDeadlineAt().toInstant(ZoneOffset.UTC)
                : firstSlotStartUtc.atZone(venueZone).minusHours(CANCEL_BEFORE_START_HOURS).toInstant();

        Instant nowInstant = Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);
        if (!nowInstant.isBefore(firstSlotStartUtc)) {
            throw new BookingConflictException("BOOKING_ALREADY_STARTED", "预约时间已开始，不支持主动取消");
        }
        if (nowInstant.isAfter(cancelDeadlineUtc)) {
            throw new BookingConflictException("CANCEL_DEADLINE_PASSED", "距离预约开始不足 2 小时，已超过可取消截止时间");
        }

        LocalDateTime nowUtc = LocalDateTime.ofInstant(nowInstant, ZoneOffset.UTC);
        LocalDateTime cancelDeadlineLocalUtc = LocalDateTime.ofInstant(cancelDeadlineUtc, ZoneOffset.UTC);

        BookingIdempotencyEntity idempotency = new BookingIdempotencyEntity();
        idempotency.setUserId(userId);
        idempotency.setIdempotencyKey(idempotencyKey);
        idempotency.setRequestHash(requestHash);
        idempotency.setBookingId(bookingId);
        idempotency.setOperationStatus(BookingIdempotencyStatus.PROCESSING);
        idempotency.setResultCode(null);
        idempotency.setCreatedAt(nowUtc);
        idempotency.setUpdatedAt(nowUtc);
        idempotency.setVersion(0L);
        idempotency.setExpiresAt(nowUtc.plusHours(IDEMPOTENCY_TTL_HOURS));
        bookingIdempotencyMapper.insert(idempotency);

        int updated = bookingMapper.markCancelPendingByVersion(
                bookingId,
                cancelDeadlineLocalUtc,
                booking.getVersion(),
                nowUtc
        );
        if (updated != 1) {
            throw new BookingConflictException("BOOKING_STATE_CONFLICT", "预约状态已变更，请刷新后重试");
        }
        booking.setCancelDeadlineAt(cancelDeadlineLocalUtc);
        booking.setBookingStatus(BookingStatus.CANCEL_PENDING);
        booking.setUpdatedAt(nowUtc);
        booking.setVersion(booking.getVersion() + 1L);

        return new CancelEnterStepResult(null, booking, cancelDeadlineUtc);
    }

    private BookingCancelOutcome requestOrderRefundAndTrack(
            String idempotencyKey,
            BookingEntity booking,
            Instant cancelDeadlineUtc
    ) {
        String internalRefundKey = BookingRequestHashSupport.deriveInternalRefundKey(
                booking.getBookingId(),
                idempotencyKey
        );
        RefundOrderOutcome refundOutcome = orderServiceClient.refundOrder(
                booking.getOrderId(),
                internalRefundKey,
                new RefundOrderCommand(
                        booking.getBookingId().toString(),
                        booking.getUserId().toString(),
                        "USER_CANCEL_AFTER_PAID"
                )
        );

        switch (refundOutcome) {
            case RefundOrderOutcome.Succeeded succeeded -> {
                markCancelCompensatingAndEnqueue(
                        booking,
                        idempotencyKey,
                        CODE_BOOKING_CANCEL_PENDING,
                        "WAIT_ORDER_REFUNDED_EVENT"
                );
                return new BookingCancelOutcome(
                        true,
                        new BookingCancelResult(
                                booking.getBookingId().toString(),
                                booking.getOrderId().toString(),
                                BookingStatus.CANCEL_PENDING,
                                succeeded.refundStatus(),
                                succeeded.refundId().toString(),
                                succeeded.refundNo(),
                                succeeded.refundAmount(),
                                succeeded.refundedAt(),
                                cancelDeadlineUtc
                        )
                );
            }
            case RefundOrderOutcome.AlreadyRefunded alreadyRefunded -> {
                markCancelCompensatingAndEnqueue(
                        booking,
                        idempotencyKey,
                        CODE_BOOKING_CANCEL_PENDING,
                        alreadyRefunded.code()
                );
                return new BookingCancelOutcome(
                        true,
                        new BookingCancelResult(
                                booking.getBookingId().toString(),
                                booking.getOrderId().toString(),
                                BookingStatus.CANCEL_PENDING,
                                "REFUNDED",
                                null,
                                null,
                                booking.getQuotedTotalAmount(),
                                null,
                                cancelDeadlineUtc
                        )
                );
            }
            case RefundOrderOutcome.Unknown unknown -> {
                markCancelCompensatingAndEnqueue(
                        booking,
                        idempotencyKey,
                        CODE_BOOKING_CANCEL_PENDING,
                        unknown.errorCode()
                );
                return new BookingCancelOutcome(
                        true,
                        new BookingCancelResult(
                                booking.getBookingId().toString(),
                                booking.getOrderId().toString(),
                                BookingStatus.CANCEL_PENDING,
                                "REFUNDING",
                                null,
                                null,
                                null,
                                null,
                                cancelDeadlineUtc
                        )
                );
            }
            case RefundOrderOutcome.Rejected rejected -> {
                OrderLookupOutcome lookup = orderServiceClient.getOrderByBookingId(booking.getBookingId());
                if (lookup instanceof OrderLookupOutcome.Found found && isOrderStillPaidAndUnrefunded(found.order())) {
                    LocalDateTime nowUtc = currentUtcMillis();
                    Boolean reverted;
                    try {
                        reverted = transactionTemplate.execute(status -> {
                            int updated = bookingMapper.revertCancelPendingToConfirmedByVersion(
                                    booking.getBookingId(),
                                    booking.getVersion(),
                                    nowUtc
                            );
                            if (updated != 1) {
                                status.setRollbackOnly();
                                return false;
                            }
                            bookingIdempotencyMapper.updateStatus(
                                    booking.getUserId(),
                                    idempotencyKey,
                                    BookingIdempotencyStatus.FAILED,
                                    truncateResultCode(rejected.code()),
                                    nowUtc
                            );
                            return true;
                        });
                    } catch (DataAccessException ex) {
                        log.error("退款被明确拒绝后回退 CANCEL_PENDING 失败，转入补偿核查，bookingId={}",
                                booking.getBookingId(), ex);
                        markCancelCompensatingAndEnqueue(
                                booking,
                                idempotencyKey,
                                CODE_BOOKING_CANCEL_PENDING,
                                "REVERT_CONFIRM_DB_ERROR"
                        );
                        return new BookingCancelOutcome(
                                true,
                                new BookingCancelResult(
                                        booking.getBookingId().toString(),
                                        booking.getOrderId().toString(),
                                        BookingStatus.CANCEL_PENDING,
                                        "REFUNDING",
                                        null,
                                        null,
                                        null,
                                        null,
                                        cancelDeadlineUtc
                                )
                        );
                    }
                    if (Boolean.TRUE.equals(reverted)) {
                        throw new BookingConflictException(rejected.code(), rejected.message());
                    }
                    log.warn("退款被拒绝但预约状态已并发变更，跳过回退并核查最新状态，bookingId={}", booking.getBookingId());
                    BookingEntity latest = null;
                    try {
                        latest = bookingMapper.selectById(booking.getBookingId());
                    } catch (DataAccessException ex) {
                        log.warn("核查取消预约最新状态失败，转入补偿核查，bookingId={}", booking.getBookingId(), ex);
                    }
                    if (latest != null && BookingStatus.CANCELLED.equals(latest.getBookingStatus())) {
                        return new BookingCancelOutcome(
                                false,
                                new BookingCancelResult(
                                        latest.getBookingId().toString(),
                                        latest.getOrderId() == null ? null : latest.getOrderId().toString(),
                                        BookingStatus.CANCELLED,
                                        "REFUNDED",
                                        null,
                                        null,
                                        latest.getQuotedTotalAmount(),
                                        null,
                                        cancelDeadlineUtc
                                )
                        );
                    }
                }

                markCancelCompensatingAndEnqueue(
                        booking,
                        idempotencyKey,
                        CODE_BOOKING_CANCEL_PENDING,
                        rejected.code()
                );
                return new BookingCancelOutcome(
                        true,
                        new BookingCancelResult(
                                booking.getBookingId().toString(),
                                booking.getOrderId().toString(),
                                BookingStatus.CANCEL_PENDING,
                                "REFUNDING",
                                null,
                                null,
                                null,
                                null,
                                cancelDeadlineUtc
                        )
                );
            }
        }
    }

    private boolean isOrderStillPaidAndUnrefunded(OrderStatusPayload order) {
        if (!"PAID".equals(order.orderStatus())) {
            return false;
        }
        String refundStatus = order.refundStatus();
        return refundStatus == null || "NONE".equals(refundStatus) || "FAILED".equals(refundStatus);
    }

    private void markCancelCompensatingAndEnqueue(
            BookingEntity booking,
            String idempotencyKey,
            String resultCode,
            String errorCode
    ) {
        LocalDateTime nowUtc = currentUtcMillis();
        try {
            transactionTemplate.executeWithoutResult(status -> {
                bookingIdempotencyMapper.updateStatus(
                        booking.getUserId(),
                        idempotencyKey,
                        BookingIdempotencyStatus.COMPENSATING,
                        truncateResultCode(resultCode),
                        nowUtc
                );
                BookingCompensationTaskEntity task = new BookingCompensationTaskEntity();
                task.setTaskId(IdWorker.getId());
                task.setBookingId(booking.getBookingId());
                task.setOrderId(booking.getOrderId());
                task.setTaskType(CompensationTaskType.RECONCILE_CANCEL_PENDING);
                task.setSourceEventId(CompensationTaskType.cancelPendingSourceEventId(
                        booking.getBookingId(),
                        booking.getVersion()
                ));
                task.setTaskStatus(CompensationTaskStatus.PENDING);
                task.setAttemptCount(0);
                task.setNextAttemptAt(nowUtc.plusSeconds(INITIAL_COMPENSATION_DELAY_SECONDS));
                task.setLastErrorCode(truncateErrorCode(errorCode));
                task.setCreatedAt(nowUtc);
                task.setUpdatedAt(nowUtc);
                compensationTaskMapper.insertIgnore(task);
            });
        } catch (DataAccessException ex) {
            log.error("登记支付后取消补偿任务失败，bookingId={}", booking.getBookingId(), ex);
        }
    }

    private BookingCancelOutcome handleExistingCancelIdempotency(
            BookingIdempotencyEntity existingIdem,
            Long bookingId,
            byte[] requestHash
    ) {
        if (!Arrays.equals(existingIdem.getRequestHash(), requestHash)
                || !bookingId.equals(existingIdem.getBookingId())) {
            throw new BookingConflictException("IDEMPOTENCY_KEY_CONFLICT", "幂等键已用于不同的取消预约请求");
        }
        String opStatus = existingIdem.getOperationStatus();
        if (BookingIdempotencyStatus.FAILED.equals(opStatus)) {
            throw new BookingConflictException("BOOKING_CANCEL_FAILED", "该取消预约请求未成功，请刷新页面查看最新状态");
        }

        BookingEntity booking = bookingMapper.selectById(bookingId);
        if (booking == null) {
            throw new BookingServiceUnavailableException("预约状态同步中，请稍后重试");
        }
        if (BookingStatus.CONFIRMED.equals(booking.getBookingStatus())) {
            throw new BookingConflictException("BOOKING_CANCEL_FAILED", "该取消预约请求未完成，请刷新页面查看最新状态");
        }
        Instant cancelDeadline = booking.getCancelDeadlineAt() == null
                ? null
                : booking.getCancelDeadlineAt().toInstant(ZoneOffset.UTC);

        String refundStatus = BookingStatus.CANCELLED.equals(booking.getBookingStatus()) ? "REFUNDED" : "REFUNDING";
        BigDecimal refundAmount = null;
        Instant refundedAt = null;
        OrderLookupOutcome lookup = orderServiceClient.getOrderByBookingId(bookingId);
        if (lookup instanceof OrderLookupOutcome.Found found) {
            if (found.order().refundStatus() != null) {
                refundStatus = found.order().refundStatus();
            }
            refundAmount = found.order().refundedAmount();
            refundedAt = found.order().refundedAt();
        }

        boolean pending = !BookingStatus.CANCELLED.equals(booking.getBookingStatus());
        return new BookingCancelOutcome(
                pending,
                new BookingCancelResult(
                        booking.getBookingId().toString(),
                        booking.getOrderId() == null ? null : booking.getOrderId().toString(),
                        booking.getBookingStatus(),
                        refundStatus,
                        null,
                        null,
                        refundAmount,
                        refundedAt,
                        cancelDeadline
                )
        );
    }

    private void validateCoarseBusinessDate(LocalDate businessDate) {
        // 不依赖场馆时区的粗粒度日期前置拦截（UTC ±1 天覆盖全球所有 IANA 时区）
        LocalDate utcToday = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        if (businessDate.isBefore(utcToday.minusDays(1))
                || businessDate.isAfter(utcToday.plusDays(MAX_ADVANCE_DAYS + 1))) {
            throw new InvalidBookingRequestException("预约日期超出允许范围（仅支持预约未来一周内的时间片）");
        }
    }

    private List<OccupiedSlotOwnerRow> findOccupiedSlotOwnersSafely(Long courtId, List<LocalDateTime> slotStartsUtc) {
        try {
            return occupancySlotMapper.findOccupiedSlotOwners(courtId, slotStartsUtc);
        } catch (DataAccessException ex) {
            log.error("主键快检已占时间片失败，courtId={}", courtId, ex);
            throw new BookingServiceUnavailableException("预约服务暂不可用，请稍后重试");
        }
    }

    private QuotedBookingPlan validateVenueAndQuote(ValidatedBookingInput input, LocalDate businessDate) {
        validateCoarseBusinessDate(businessDate);

        VenueBookingRulesPayload rules = venueRulesClient.getVenueBookingRules(input.venueId(), businessDate);

        if (VENUE_STATUS_PAUSED.equals(rules.venueStatus())) {
            throw new BookingConflictException("VENUE_PAUSED", "场馆当前暂停营业，暂不可预约");
        }
        if (!VENUE_STATUS_OPEN.equals(rules.venueStatus())) {
            throw new BookingConflictException("VENUE_NOT_OPEN", "场馆当前未处于营业状态，暂不可预约");
        }

        ZoneId venueZone = slotPricingSupport.resolveZoneId(input.venueId(), rules.zoneId());
        Instant nowUtc = Instant.now(clock);
        LocalDate venueToday = LocalDate.now(clock.withZone(venueZone));
        LocalDate maxDate = venueToday.plusDays(MAX_ADVANCE_DAYS);
        if (businessDate.isBefore(venueToday) || businessDate.isAfter(maxDate)) {
            throw new InvalidBookingRequestException(
                    "仅支持预约未来一周内（" + venueToday + " 至 " + maxDate + "）的时间片"
            );
        }

        if (!rules.isOpen() || rules.openTime() == null || rules.closeTime() == null) {
            throw new BookingConflictException("VENUE_CLOSED", "该营业日场馆休馆，不可预约");
        }

        String targetCourtIdStr = input.courtId().toString();
        VenueRuleCourtPayload targetCourt = rules.courts() == null ? null : rules.courts().stream()
                .filter(court -> targetCourtIdStr.equals(court.courtId()))
                .findFirst()
                .orElse(null);
        if (targetCourt == null) {
            throw new BookingNotFoundException("目标场地不存在或已停用");
        }

        LocalTime openTime = slotPricingSupport.parseHourMinute(rules.openTime(), "营业开始时间");
        LocalTime closeTime = slotPricingSupport.parseHourMinute(rules.closeTime(), "营业结束时间");
        List<RawHourlySlot> openSlots = slotPricingSupport.sliceHourlySlots(businessDate, venueZone, openTime, closeTime);
        Map<Instant, RawHourlySlot> openSlotByStart = new LinkedHashMap<>();
        for (RawHourlySlot slot : openSlots) {
            openSlotByStart.put(slot.slotStartAtUtc(), slot);
        }

        List<NormalizedPriceRule> priceRules = slotPricingSupport.normalizePriceRules(rules.priceRules());
        int weekday = businessDate.getDayOfWeek().getValue();

        List<PricedSlot> pricedSlots = new ArrayList<>(input.sortedSlotStarts().size());
        BigDecimal quotedTotal = BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
        for (Instant slotStart : input.sortedSlotStarts()) {
            RawHourlySlot rawSlot = openSlotByStart.get(slotStart);
            if (rawSlot == null) {
                throw new InvalidBookingRequestException("所选时间片不在场馆有效营业时段内或未对齐整点");
            }
            if (!slotStart.isAfter(nowUtc)) {
                throw new BookingConflictException("SLOT_EXPIRED", "包含已开始或已过期的时间片，不可预约");
            }
            BigDecimal unitAmount = slotPricingSupport.resolveEffectivePrice(
                    targetCourt,
                    businessDate,
                    weekday,
                    rawSlot.startLocalTime(),
                    rawSlot.endLocalTime(),
                    priceRules
            );
            if (unitAmount == null) {
                throw new BookingConflictException("SLOT_NO_PRICE", "所选时间片暂未配置有效价格，不可预约");
            }
            BigDecimal scaledUnit = unitAmount.setScale(2, RoundingMode.UNNECESSARY);
            quotedTotal = quotedTotal.add(scaledUnit);
            pricedSlots.add(new PricedSlot(slotStart, scaledUnit));
        }

        if (quotedTotal.compareTo(input.expectedTotalAmount()) != 0) {
            throw new BookingConflictException(
                    "PRICE_CHANGED",
                    "场馆价格已更新（当前合计 ¥" + quotedTotal.toPlainString() + "），请刷新后重新确认"
            );
        }

        long merchantIdSnapshot = parsePositiveId(rules.merchantId(), "merchantId");
        Instant cancelDeadlineUtc = pricedSlots.get(0).slotStartAtUtc()
                .atZone(venueZone)
                .minusHours(CANCEL_BEFORE_START_HOURS)
                .toInstant();
        return new QuotedBookingPlan(
                merchantIdSnapshot,
                rules.venueName(),
                targetCourt.courtCode(),
                targetCourt.sportType(),
                rules.zoneId(),
                quotedTotal,
                cancelDeadlineUtc,
                pricedSlots
        );
    }

    private HoldStepResult executeHoldInTransaction(
            Long userId,
            String idempotencyKey,
            byte[] requestHash,
            ValidatedBookingInput input,
            LocalDate businessDate,
            QuotedBookingPlan quotedPlan
    ) {
        int activeUnpaidCount = bookingMapper.countActiveUnpaidByUserId(userId);
        if (activeUnpaidCount >= MAX_ACTIVE_UNPAID_BOOKINGS) {
            throw new BookingConflictException(
                    "PENDING_BOOKING_LIMIT_EXCEEDED",
                    "您当前有一笔待支付或处理中的预约，请先完成支付或取消后再继续预约"
            );
        }

        LocalDateTime nowUtc = currentUtcMillis();
        LocalDateTime holdExpiresAtUtc = nowUtc.plusMinutes(HOLD_WINDOW_MINUTES);
        long bookingId = IdWorker.getId();

        // 第 4 层防线：优先插入 occupancy_slot 主键（无物理外键），即使 Redis 降级并发冲突也零浪费其余三表写入
        for (PricedSlot pricedSlot : quotedPlan.pricedSlots()) {
            LocalDateTime slotStartUtc = LocalDateTime.ofInstant(pricedSlot.slotStartAtUtc(), ZoneOffset.UTC);
            OccupancySlotEntity occupancy = new OccupancySlotEntity();
            occupancy.setCourtId(input.courtId());
            occupancy.setSlotStartAtUtc(slotStartUtc);
            occupancy.setBusinessDate(businessDate);
            occupancy.setBookingId(bookingId);
            occupancy.setOccupancyStatus(OccupancyStatus.HELD);
            occupancy.setHoldExpiresAt(holdExpiresAtUtc);
            occupancy.setCreatedAt(nowUtc);
            occupancy.setUpdatedAt(nowUtc);
            occupancy.setVersion(0L);
            occupancySlotMapper.insert(occupancy);
        }

        BookingIdempotencyEntity idempotency = new BookingIdempotencyEntity();
        idempotency.setUserId(userId);
        idempotency.setIdempotencyKey(idempotencyKey);
        idempotency.setRequestHash(requestHash);
        idempotency.setBookingId(bookingId);
        idempotency.setOperationStatus(BookingIdempotencyStatus.PROCESSING);
        idempotency.setResultCode(null);
        idempotency.setCreatedAt(nowUtc);
        idempotency.setUpdatedAt(nowUtc);
        idempotency.setVersion(0L);
        idempotency.setExpiresAt(nowUtc.plusHours(IDEMPOTENCY_TTL_HOURS));
        bookingIdempotencyMapper.insert(idempotency);

        BookingEntity booking = new BookingEntity();
        booking.setBookingId(bookingId);
        booking.setUserId(userId);
        booking.setVenueId(input.venueId());
        booking.setCourtId(input.courtId());
        booking.setMerchantIdSnapshot(quotedPlan.merchantIdSnapshot());
        booking.setVenueNameSnapshot(quotedPlan.venueNameSnapshot());
        booking.setCourtCodeSnapshot(quotedPlan.courtCodeSnapshot());
        booking.setSportTypeSnapshot(quotedPlan.sportTypeSnapshot());
        booking.setBusinessDate(businessDate);
        booking.setVenueZoneId(quotedPlan.venueZoneId());
        booking.setSlotCount(quotedPlan.pricedSlots().size());
        booking.setQuotedTotalAmount(quotedPlan.quotedTotalAmount());
        booking.setHoldExpiresAt(holdExpiresAtUtc);
        booking.setCancelDeadlineAt(LocalDateTime.ofInstant(quotedPlan.cancelDeadlineUtc(), ZoneOffset.UTC));
        booking.setOrderId(null);
        booking.setBookingStatus(BookingStatus.ORDER_PENDING);
        booking.setCreatedAt(nowUtc);
        booking.setUpdatedAt(nowUtc);
        booking.setVersion(0L);
        bookingMapper.insert(booking);

        List<BookingSlotEntity> slotEntities = new ArrayList<>(quotedPlan.pricedSlots().size());
        for (PricedSlot pricedSlot : quotedPlan.pricedSlots()) {
            LocalDateTime slotStartUtc = LocalDateTime.ofInstant(pricedSlot.slotStartAtUtc(), ZoneOffset.UTC);
            BookingSlotEntity slotEntity = new BookingSlotEntity();
            slotEntity.setBookingSlotId(IdWorker.getId());
            slotEntity.setBookingId(bookingId);
            slotEntity.setCourtId(input.courtId());
            slotEntity.setSlotStartAtUtc(slotStartUtc);
            slotEntity.setUnitAmount(pricedSlot.unitAmount());
            slotEntity.setCreatedAt(nowUtc);
            bookingSlotMapper.insert(slotEntity);
            slotEntities.add(slotEntity);
        }

        // 事务提交后（Redis 多片锁释放前）写入已占短标记，放锁瞬间零空窗衔接
        occupiedSlotCacheSupport.markOccupiedAfterCommit(
                input.courtId(),
                input.sortedSlotStarts(),
                userId,
                holdExpiresAtUtc.toInstant(ZoneOffset.UTC)
        );
        return new HoldStepResult(null, booking, slotEntities);
    }

    private BookingCreationOutcome createOrderAndFinalize(
            String idempotencyKey,
            BookingEntity booking,
            List<BookingSlotEntity> slots
    ) {
        List<CreateOrderSlotCommand> orderSlots = slots.stream()
                .map(slot -> new CreateOrderSlotCommand(
                        slot.getBookingSlotId().toString(),
                        slot.getCourtId().toString(),
                        slot.getSlotStartAtUtc().toInstant(ZoneOffset.UTC),
                        slot.getUnitAmount()
                ))
                .toList();

        CreateOrderCommand command = new CreateOrderCommand(
                booking.getBookingId().toString(),
                booking.getUserId().toString(),
                booking.getVenueId().toString(),
                booking.getCourtId().toString(),
                booking.getMerchantIdSnapshot().toString(),
                booking.getVenueNameSnapshot(),
                booking.getCourtCodeSnapshot(),
                booking.getSportTypeSnapshot(),
                booking.getBusinessDate(),
                booking.getVenueZoneId(),
                booking.getQuotedTotalAmount(),
                orderSlots
        );

        CreateOrderOutcome outcome = orderServiceClient.createOrder("booking:" + booking.getBookingId(), command);
        switch (outcome) {
            case CreateOrderOutcome.Succeeded succeeded -> {
                LocalDateTime nowUtc = currentUtcMillis();
                LocalDateTime deadlineUtc = LocalDateTime.ofInstant(succeeded.paymentDeadline(), ZoneOffset.UTC);
                Boolean transitioned;
                try {
                    transitioned = transactionTemplate.execute(status -> {
                        int updated = bookingMapper.markPendingPaymentByVersion(
                                booking.getBookingId(),
                                succeeded.orderId(),
                                deadlineUtc,
                                booking.getVersion(),
                                nowUtc
                        );
                        if (updated != 1) {
                            status.setRollbackOnly();
                            return false;
                        }
                        occupancySlotMapper.updateHoldExpiresAtByBookingId(booking.getBookingId(), deadlineUtc, nowUtc);
                        bookingIdempotencyMapper.updateStatus(
                                booking.getUserId(),
                                idempotencyKey,
                                BookingIdempotencyStatus.SUCCEEDED,
                                "SUCCESS",
                                nowUtc
                        );
                        return true;
                    });
                } catch (DataAccessException ex) {
                    log.error("订单已创建但回写预约失败，转入补偿，bookingId={}，orderId={}",
                            booking.getBookingId(), succeeded.orderId(), ex);
                    return enterCompensationPending(booking, slots, idempotencyKey, "BOOKING_FINALIZE_DB_ERROR");
                }
                if (!Boolean.TRUE.equals(transitioned)) {
                    return resolveCreateOrderSucceededStateConflict(booking, slots, idempotencyKey, succeeded);
                }
                booking.setOrderId(succeeded.orderId());
                booking.setHoldExpiresAt(deadlineUtc);
                booking.setBookingStatus(BookingStatus.PENDING_PAYMENT);
                booking.setVersion(booking.getVersion() + 1L);
                return new BookingCreationOutcome(
                        false,
                        BookingCreateResult.from(booking, slots, succeeded.orderNo(), succeeded.paymentDeadline())
                );
            }
            case CreateOrderOutcome.Rejected rejected -> {
                LocalDateTime nowUtc = currentUtcMillis();
                Boolean markedFailed;
                try {
                    markedFailed = transactionTemplate.execute(status -> {
                        int updated = bookingMapper.markCreateFailedByVersion(
                                booking.getBookingId(),
                                booking.getVersion(),
                                nowUtc
                        );
                        if (updated != 1) {
                            status.setRollbackOnly();
                            return false;
                        }
                        occupancySlotMapper.deleteHeldOrReleasingByBookingId(booking.getBookingId());
                        occupiedSlotCacheSupport.evictAfterCommit(
                                booking.getCourtId(),
                                slots.stream().map(BookingSlotEntity::getSlotStartAtUtc).toList()
                        );
                        bookingIdempotencyMapper.updateStatus(
                                booking.getUserId(),
                                idempotencyKey,
                                BookingIdempotencyStatus.FAILED,
                                truncateResultCode(rejected.code()),
                                nowUtc
                        );
                        return true;
                    });
                } catch (DataAccessException ex) {
                    log.error("建单被拒绝后清理占片失败，转入补偿，bookingId={}", booking.getBookingId(), ex);
                    enqueueOrderPendingCompensationTaskSafely(booking.getBookingId(), "ORDER_REJECT_CLEANUP_ERROR");
                    throw new BookingConflictException("ORDER_REJECTED", rejected.message());
                }
                if (!Boolean.TRUE.equals(markedFailed)) {
                    log.warn("建单被拒绝但预约状态已并发变更，跳过占片清理并交由对账核查，bookingId={}，rejectedCode={}",
                            booking.getBookingId(), rejected.code());
                    enqueueOrderPendingCompensationTaskSafely(booking.getBookingId(), "ORDER_REJECT_STATE_CONFLICT");
                    throw new BookingConflictException("BOOKING_STATE_CONFLICT", "预约状态已变更，请刷新查看最新状态");
                }
                throw new BookingConflictException("ORDER_REJECTED", rejected.message());
            }
            case CreateOrderOutcome.Unknown unknown -> {
                return enterCompensationPending(booking, slots, idempotencyKey, unknown.errorCode());
            }
        }
    }

    private BookingCreationOutcome resolveCreateOrderSucceededStateConflict(
            BookingEntity booking,
            List<BookingSlotEntity> slots,
            String idempotencyKey,
            CreateOrderOutcome.Succeeded succeeded
    ) {
        BookingEntity latest;
        try {
            latest = bookingMapper.selectById(booking.getBookingId());
        } catch (DataAccessException ex) {
            log.error("订单已创建但回写冲突后核查预约最新状态失败，转入补偿，bookingId={}，orderId={}",
                    booking.getBookingId(), succeeded.orderId(), ex);
            return enterCompensationPending(booking, slots, idempotencyKey, "BOOKING_FINALIZE_RECHECK_ERROR");
        }
        if (latest == null) {
            log.error("订单已创建但回写时未查到预约记录，转入补偿，bookingId={}，orderId={}",
                    booking.getBookingId(), succeeded.orderId());
            return enterCompensationPending(booking, slots, idempotencyKey, "BOOKING_NOT_FOUND_ON_FINALIZE");
        }
        String latestStatus = latest.getBookingStatus();
        if ((BookingStatus.PENDING_PAYMENT.equals(latestStatus) || BookingStatus.CONFIRMED.equals(latestStatus))
                && succeeded.orderId().equals(latest.getOrderId())) {
            return new BookingCreationOutcome(
                    false,
                    BookingCreateResult.from(latest, slots, succeeded.orderNo(), succeeded.paymentDeadline())
            );
        }
        if (BookingStatus.CREATE_FAILED.equals(latestStatus)
                || BookingStatus.CANCELLED.equals(latestStatus)
                || BookingStatus.EXPIRED.equals(latestStatus)) {
            log.error("订单创建成功但预约已处于终态（疑似慢请求超过宽限期），拒绝返回待支付结果，bookingId={}，orderId={}，latestStatus={}",
                    latest.getBookingId(), succeeded.orderId(), latestStatus);
            throw new BookingConflictException("BOOKING_STATE_CONFLICT", "预约状态已变更，请刷新查看最新状态");
        }
        log.warn("订单创建成功但预约状态发生并发变更，转入补偿收敛，bookingId={}，orderId={}，latestStatus={}",
                latest.getBookingId(), succeeded.orderId(), latestStatus);
        return enterCompensationPending(latest, slots, idempotencyKey, "BOOKING_FINALIZE_STATE_CONFLICT");
    }

    private BookingCreationOutcome enterCompensationPending(
            BookingEntity booking,
            List<BookingSlotEntity> slots,
            String idempotencyKey,
            String errorCode
    ) {
        LocalDateTime nowUtc = currentUtcMillis();
        try {
            transactionTemplate.executeWithoutResult(status -> {
                bookingIdempotencyMapper.updateStatus(
                        booking.getUserId(),
                        idempotencyKey,
                        BookingIdempotencyStatus.COMPENSATING,
                        CODE_BOOKING_ORDER_PENDING,
                        nowUtc
                );
                insertOrderPendingCompensationTask(booking.getBookingId(), errorCode, nowUtc);
            });
        } catch (DataAccessException ex) {
            log.error("写入预约补偿任务失败，bookingId={}", booking.getBookingId(), ex);
        }
        return new BookingCreationOutcome(
                true,
                BookingCreateResult.from(booking, slots, null, null)
        );
    }

    private void enqueueOrderPendingCompensationTaskSafely(Long bookingId, String errorCode) {
        try {
            insertOrderPendingCompensationTask(bookingId, errorCode, currentUtcMillis());
        } catch (DataAccessException ex) {
            log.error("补写预约对账补偿任务失败，bookingId={}", bookingId, ex);
        }
    }

    private void insertOrderPendingCompensationTask(Long bookingId, String errorCode, LocalDateTime nowUtc) {
        BookingCompensationTaskEntity task = new BookingCompensationTaskEntity();
        task.setTaskId(IdWorker.getId());
        task.setBookingId(bookingId);
        task.setOrderId(null);
        task.setTaskType(CompensationTaskType.RECONCILE_ORDER_PENDING);
        task.setSourceEventId(CompensationTaskType.sourceEventId(
                CompensationTaskType.RECONCILE_ORDER_PENDING,
                bookingId
        ));
        task.setTaskStatus(CompensationTaskStatus.PENDING);
        task.setAttemptCount(0);
        task.setNextAttemptAt(nowUtc.plusSeconds(INITIAL_COMPENSATION_DELAY_SECONDS));
        task.setLastErrorCode(truncateErrorCode(errorCode));
        task.setCreatedAt(nowUtc);
        task.setUpdatedAt(nowUtc);
        compensationTaskMapper.insertIgnore(task);
    }

    private BookingCreationOutcome resolveHoldDuplicateConflict(
            Long userId,
            String idempotencyKey,
            byte[] requestHash,
            DuplicateKeyException exception
    ) {
        BookingIdempotencyEntity existingIdem = findIdempotencySafely(userId, idempotencyKey);
        if (existingIdem != null) {
            return handleExistingIdempotency(existingIdem, requestHash);
        }
        if (isActiveUnpaidUserConflict(exception)) {
            throw new BookingConflictException(
                    "PENDING_BOOKING_LIMIT_EXCEEDED",
                    "您当前有一笔待支付或处理中的预约，请先完成支付或取消后再继续预约"
            );
        }
        throw new BookingConflictException("SLOT_ALREADY_OCCUPIED", "所选时间片已被他人抢占，请重新选择");
    }

    private boolean isActiveUnpaidUserConflict(Throwable throwable) {
        Throwable cursor = throwable;
        while (cursor != null) {
            String message = cursor.getMessage();
            if (message != null
                    && (message.contains("uk_booking_active_unpaid_user")
                    || message.contains("active_unpaid_user_guard"))) {
                return true;
            }
            cursor = cursor.getCause();
        }
        return false;
    }

    private BookingIdempotencyEntity findIdempotencySafely(Long userId, String idempotencyKey) {
        try {
            return bookingIdempotencyMapper.findByKey(userId, idempotencyKey);
        } catch (DataAccessException ex) {
            log.error("查询预约幂等记录失败，userId={}", userId, ex);
            throw new BookingServiceUnavailableException("预约服务暂不可用，请稍后重试");
        }
    }

    private BookingCreationOutcome handleExistingIdempotency(
            BookingIdempotencyEntity existingIdem,
            byte[] requestHash
    ) {
        if (!Arrays.equals(existingIdem.getRequestHash(), requestHash)) {
            throw new BookingConflictException("IDEMPOTENCY_KEY_CONFLICT", "幂等键已用于不同的预约请求");
        }
        String status = existingIdem.getOperationStatus();
        if (BookingIdempotencyStatus.PROCESSING.equals(status)) {
            throw new BookingConflictException("BOOKING_IN_PROGRESS", "相同预约请求正在处理中，请稍后刷新查看");
        }
        if (BookingIdempotencyStatus.FAILED.equals(status)) {
            throw new BookingConflictException("BOOKING_ALREADY_FAILED", "该预约请求未成功，请更换幂等键重新发起预约");
        }

        BookingEntity booking = bookingMapper.selectById(existingIdem.getBookingId());
        if (booking == null) {
            throw new BookingServiceUnavailableException("预约状态同步中，请稍后重试");
        }
        List<BookingSlotEntity> slots = bookingSlotMapper.findByBookingIdOrderBySlotStart(booking.getBookingId());

        if (BookingStatus.CREATE_FAILED.equals(booking.getBookingStatus())) {
            throw new BookingConflictException("BOOKING_ALREADY_FAILED", "该预约未能成功生成订单，请重新发起预约");
        }

        if (BookingStatus.ORDER_PENDING.equals(booking.getBookingStatus())
                || BookingIdempotencyStatus.COMPENSATING.equals(status) && booking.getOrderId() == null) {
            return new BookingCreationOutcome(true, BookingCreateResult.from(booking, slots, null, null));
        }

        String orderNo = null;
        Instant paymentDeadline = booking.getHoldExpiresAt().toInstant(ZoneOffset.UTC);
        OrderLookupOutcome lookupOutcome = orderServiceClient.getOrderByBookingId(booking.getBookingId());
        if (lookupOutcome instanceof OrderLookupOutcome.Found found) {
            OrderStatusPayload order = found.order();
            orderNo = order.orderNo();
            paymentDeadline = order.paymentDeadline();
        }
        return new BookingCreationOutcome(
                false,
                BookingCreateResult.from(booking, slots, orderNo, paymentDeadline)
        );
    }

    private ValidatedBookingInput validateCreateRequest(CreateBookingRequest request) {
        Long venueId = parsePositiveId(request.venueId(), "venueId");
        Long courtId = parsePositiveId(request.courtId(), "courtId");
        BigDecimal expectedTotalAmount = normalizeMoney(request.expectedTotalAmount(), "expectedTotalAmount");

        List<Instant> rawStarts = request.slotStartAtUtcList();
        if (rawStarts == null || rawStarts.isEmpty() || rawStarts.size() > 4) {
            throw new InvalidBookingRequestException("单次预约仅支持连续 1 到 4 个时间片");
        }
        List<Instant> sortedStarts = new ArrayList<>(rawStarts.size());
        for (Instant start : rawStarts) {
            if (start == null) {
                throw new InvalidBookingRequestException("时间片起点不能为空");
            }
            if (start.getNano() != 0 || start.getEpochSecond() % 60 != 0) {
                throw new InvalidBookingRequestException("时间片起点必须精确到整分");
            }
            sortedStarts.add(start);
        }
        sortedStarts.sort(Comparator.naturalOrder());
        for (int i = 1; i < sortedStarts.size(); i++) {
            if (!sortedStarts.get(i).equals(sortedStarts.get(i - 1).plusSeconds(3600))) {
                throw new InvalidBookingRequestException("仅支持预约同一场地同一营业日内连续的 60 分钟时间片");
            }
        }
        return new ValidatedBookingInput(venueId, courtId, List.copyOf(sortedStarts), expectedTotalAmount);
    }

    private BigDecimal normalizeMoney(BigDecimal raw, String field) {
        if (raw == null) {
            throw new InvalidBookingRequestException(field + " 不能为空");
        }
        if (raw.compareTo(BigDecimal.ZERO) < 0 || raw.compareTo(MAX_AMOUNT) > 0) {
            throw new InvalidBookingRequestException(field + " 超出有效人民币金额范围");
        }
        BigDecimal stripped = raw.stripTrailingZeros();
        if (stripped.scale() > 2) {
            throw new InvalidBookingRequestException(field + " 最多保留两位小数");
        }
        return stripped.setScale(2, RoundingMode.UNNECESSARY);
    }

    private String normalizeIdempotencyKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            throw new InvalidBookingRequestException("缺少请求头 Idempotency-Key");
        }
        String trimmed = rawKey.trim();
        if (trimmed.length() > 128) {
            throw new InvalidBookingRequestException("Idempotency-Key 长度不能超过 128 个字符");
        }
        return trimmed;
    }

    private Long parsePositiveId(String raw, String field) {
        if (raw == null || raw.isBlank()) {
            throw new InvalidBookingRequestException(field + " 不能为空");
        }
        try {
            long value = Long.parseLong(raw.trim());
            if (value <= 0) {
                throw new InvalidBookingRequestException(field + " 必须为正整数");
            }
            return value;
        } catch (NumberFormatException ex) {
            throw new InvalidBookingRequestException(field + " 格式无效");
        }
    }

    private LocalDateTime currentUtcMillis() {
        return LocalDateTime.ofInstant(Instant.now(clock).truncatedTo(ChronoUnit.MILLIS), ZoneOffset.UTC);
    }

    private String truncateResultCode(String resultCode) {
        if (resultCode == null || resultCode.isBlank()) {
            return null;
        }
        String trimmed = resultCode.trim();
        return trimmed.length() <= 48 ? trimmed : trimmed.substring(0, 48);
    }

    private String truncateErrorCode(String errorCode) {
        if (errorCode == null || errorCode.isBlank()) {
            return null;
        }
        String trimmed = errorCode.trim();
        return trimmed.length() <= 64 ? trimmed : trimmed.substring(0, 64);
    }

    public record BookingCreationOutcome(
            boolean pendingOrder,
            BookingCreateResult result
    ) {
    }

    public record BookingCancelOutcome(
            boolean pendingConvergence,
            BookingCancelResult result
    ) {
    }

    private record ValidatedBookingInput(
            Long venueId,
            Long courtId,
            List<Instant> sortedSlotStarts,
            BigDecimal expectedTotalAmount
    ) {
    }

    private record PricedSlot(
            Instant slotStartAtUtc,
            BigDecimal unitAmount
    ) {
    }

    private record QuotedBookingPlan(
            Long merchantIdSnapshot,
            String venueNameSnapshot,
            String courtCodeSnapshot,
            String sportTypeSnapshot,
            String venueZoneId,
            BigDecimal quotedTotalAmount,
            Instant cancelDeadlineUtc,
            List<PricedSlot> pricedSlots
    ) {
    }

    private record HoldStepResult(
            BookingIdempotencyEntity existingIdempotency,
            BookingEntity booking,
            List<BookingSlotEntity> slots
    ) {
    }

    private record CancelEnterStepResult(
            BookingIdempotencyEntity existingIdempotency,
            BookingEntity booking,
            Instant cancelDeadlineUtc
    ) {
    }
}
