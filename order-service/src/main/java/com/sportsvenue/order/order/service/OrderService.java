package com.sportsvenue.order.order.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.order.order.constant.OrderActorType;
import com.sportsvenue.order.order.constant.OrderIdempotencyScope;
import com.sportsvenue.order.order.constant.OrderIdempotencyStatus;
import com.sportsvenue.order.order.constant.OrderStatus;
import com.sportsvenue.order.order.dto.InternalCreateOrderRequest;
import com.sportsvenue.order.order.dto.InternalOrderSlotRequest;
import com.sportsvenue.order.order.dto.InternalOrderStatusSnapshot;
import com.sportsvenue.order.order.dto.OrderDetail;
import com.sportsvenue.order.order.entity.OrderEntity;
import com.sportsvenue.order.order.entity.OrderIdempotencyEntity;
import com.sportsvenue.order.order.entity.OrderPriceSnapshotEntity;
import com.sportsvenue.order.order.exception.InvalidOrderRequestException;
import com.sportsvenue.order.order.exception.OrderAccessDeniedException;
import com.sportsvenue.order.order.exception.OrderConflictException;
import com.sportsvenue.order.order.exception.OrderNotFoundException;
import com.sportsvenue.order.order.exception.OrderServiceUnavailableException;
import com.sportsvenue.order.order.mapper.OrderIdempotencyMapper;
import com.sportsvenue.order.order.mapper.OrderMapper;
import com.sportsvenue.order.order.mapper.OrderPriceSnapshotMapper;
import com.sportsvenue.order.order.support.OrderRequestHashSupport;
import com.sportsvenue.order.order.support.OrderRequestHashSupport.CanonicalSlot;
import com.sportsvenue.order.payment.entity.PaymentRecordEntity;
import com.sportsvenue.order.payment.mapper.PaymentRecordMapper;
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
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 订单核心服务：负责内部幂等建单、按预约反查权威状态与订单详情查询。
 */
@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999999.99");
    private static final DateTimeFormatter ORDER_NO_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss").withZone(ZoneOffset.UTC);
    private static final long PAYMENT_WINDOW_MINUTES = 15L;
    private static final long IDEMPOTENCY_TTL_HOURS = 24L;
    private static final Set<String> ALLOWED_SPORT_TYPES = Set.of(
            "BADMINTON", "BASKETBALL", "FOOTBALL", "TENNIS", "TABLE_TENNIS", "SWIMMING", "FITNESS", "OTHER"
    );

    private final OrderMapper orderMapper;
    private final OrderPriceSnapshotMapper orderPriceSnapshotMapper;
    private final OrderIdempotencyMapper orderIdempotencyMapper;
    private final PaymentRecordMapper paymentRecordMapper;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public OrderService(
            OrderMapper orderMapper,
            OrderPriceSnapshotMapper orderPriceSnapshotMapper,
            OrderIdempotencyMapper orderIdempotencyMapper,
            PaymentRecordMapper paymentRecordMapper,
            PlatformTransactionManager transactionManager,
            Clock applicationClock
    ) {
        this.orderMapper = orderMapper;
        this.orderPriceSnapshotMapper = orderPriceSnapshotMapper;
        this.orderIdempotencyMapper = orderIdempotencyMapper;
        this.paymentRecordMapper = paymentRecordMapper;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.clock = applicationClock;
    }

    /**
     * 服务间幂等创建待支付订单与不可变逐片价格快照（15 分钟支付截止）。
     */
    public OrderDetail createOrderInternal(String rawIdempotencyKey, InternalCreateOrderRequest request) {
        String idempotencyKey = normalizeIdempotencyKey(rawIdempotencyKey);
        ValidatedCreateInput input = validateCreateRequest(request);
        byte[] requestHash = OrderRequestHashSupport.hashCreateOrderRequest(
                input.bookingId(),
                input.userId(),
                input.venueId(),
                input.courtId(),
                input.merchantIdSnapshot(),
                input.venueNameSnapshot(),
                input.courtCodeSnapshot(),
                input.sportTypeSnapshot(),
                request.businessDate(),
                input.venueZoneId(),
                input.totalAmount(),
                input.sortedSlots()
        );

        try {
            return transactionTemplate.execute(status -> executeCreateInTransaction(idempotencyKey, input, request, requestHash));
        } catch (DuplicateKeyException ex) {
            return resolveCreateDuplicateConflict(idempotencyKey, input, requestHash, ex);
        } catch (DataAccessException ex) {
            log.error("Database failure while creating order for bookingId={}", input.bookingId(), ex);
            throw new OrderServiceUnavailableException("订单服务暂时不可用，请稍后重试");
        }
    }

    /**
     * 按预约 ID 反查订单权威状态，供 booking-service 异常补偿收敛使用。
     */
    public InternalOrderStatusSnapshot getOrderByBookingIdInternal(String rawBookingId) {
        Long bookingId = parsePositiveId(rawBookingId, "bookingId");
        try {
            OrderEntity order = orderMapper.findByBookingId(bookingId);
            if (order == null) {
                throw new OrderNotFoundException("该预约尚未生成订单");
            }
            return InternalOrderStatusSnapshot.from(order);
        } catch (DataAccessException ex) {
            log.error("Database failure while querying order by bookingId={}", bookingId, ex);
            throw new OrderServiceUnavailableException("订单服务暂时不可用，请稍后重试");
        }
    }

    /**
     * 查询本人单笔订单详情（含逐片价格快照与支付尝试记录）。
     */
    public OrderDetail getMyOrderDetail(AuthenticatedUser currentUser, String rawOrderId) {
        Long orderId = parsePositiveId(rawOrderId, "orderId");
        try {
            OrderEntity order = orderMapper.selectById(orderId);
            if (order == null) {
                throw new OrderNotFoundException("订单不存在");
            }
            if (!order.getUserId().equals(currentUser.userId())) {
                throw new OrderAccessDeniedException("无权访问他人订单");
            }
            return assembleOrderDetail(order);
        } catch (DataAccessException ex) {
            log.error("Database failure while querying orderId={}", orderId, ex);
            throw new OrderServiceUnavailableException("订单服务暂时不可用，请稍后重试");
        }
    }

    private OrderDetail executeCreateInTransaction(
            String idempotencyKey,
            ValidatedCreateInput input,
            InternalCreateOrderRequest rawRequest,
            byte[] requestHash
    ) {
        OrderIdempotencyEntity existingIdem = orderIdempotencyMapper.findByKey(
                OrderIdempotencyScope.CREATE, input.bookingId(), idempotencyKey
        );
        if (existingIdem != null) {
            return handleExistingIdempotency(existingIdem, requestHash);
        }

        OrderEntity existingOrder = orderMapper.findByBookingId(input.bookingId());
        if (existingOrder != null) {
            return handleExistingBookingOrder(existingOrder, requestHash);
        }

        Instant nowInstant = Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);
        LocalDateTime nowUtc = LocalDateTime.ofInstant(nowInstant, ZoneOffset.UTC);
        LocalDateTime paymentDeadlineUtc = nowUtc.plusMinutes(PAYMENT_WINDOW_MINUTES);

        OrderIdempotencyEntity idempotency = new OrderIdempotencyEntity();
        idempotency.setScopeType(OrderIdempotencyScope.CREATE);
        idempotency.setScopeId(input.bookingId());
        idempotency.setIdempotencyKey(idempotencyKey);
        idempotency.setRequestHash(requestHash);
        idempotency.setOperationStatus(OrderIdempotencyStatus.PROCESSING);
        idempotency.setResultRefId(null);
        idempotency.setCreatedAt(nowUtc);
        idempotency.setUpdatedAt(nowUtc);
        idempotency.setExpiresAt(nowUtc.plusHours(IDEMPOTENCY_TTL_HOURS));
        orderIdempotencyMapper.insert(idempotency);

        long orderId = IdWorker.getId();
        OrderEntity order = new OrderEntity();
        order.setOrderId(orderId);
        order.setOrderNo(buildOrderNo(nowInstant, orderId));
        order.setBookingId(input.bookingId());
        order.setUserId(input.userId());
        order.setVenueId(input.venueId());
        order.setCourtId(input.courtId());
        order.setMerchantIdSnapshot(input.merchantIdSnapshot());
        order.setVenueNameSnapshot(input.venueNameSnapshot());
        order.setCourtCodeSnapshot(input.courtCodeSnapshot());
        order.setSportTypeSnapshot(input.sportTypeSnapshot());
        order.setBusinessDate(rawRequest.businessDate());
        order.setVenueZoneId(input.venueZoneId());
        order.setSlotCount(input.sortedSlots().size());
        order.setPaymentDeadline(paymentDeadlineUtc);
        order.setTotalAmount(input.totalAmount());
        order.setOrderStatus(OrderStatus.PENDING_PAYMENT);
        order.setCloseReason(null);
        order.setPaidAt(null);
        order.setClosedAt(null);
        order.setCreatedAt(nowUtc);
        order.setUpdatedByType(OrderActorType.SYSTEM);
        order.setUpdatedById(null);
        order.setUpdatedAt(nowUtc);
        order.setVersion(0L);
        orderMapper.insert(order);

        List<OrderPriceSnapshotEntity> snapshots = new ArrayList<>(input.sortedSlots().size());
        for (CanonicalSlot slot : input.sortedSlots()) {
            OrderPriceSnapshotEntity snapshot = new OrderPriceSnapshotEntity();
            snapshot.setSnapshotId(IdWorker.getId());
            snapshot.setOrderId(orderId);
            snapshot.setBookingSlotId(slot.bookingSlotId());
            snapshot.setCourtId(slot.courtId());
            snapshot.setSlotStartAtUtc(LocalDateTime.ofInstant(slot.slotStartAtUtc(), ZoneOffset.UTC));
            snapshot.setUnitAmount(slot.unitAmount());
            snapshot.setCreatedAt(nowUtc);
            orderPriceSnapshotMapper.insert(snapshot);
            snapshots.add(snapshot);
        }

        orderIdempotencyMapper.updateStatusAndResult(
                OrderIdempotencyScope.CREATE,
                input.bookingId(),
                idempotencyKey,
                OrderIdempotencyStatus.SUCCEEDED,
                orderId,
                nowUtc
        );
        return OrderDetail.from(order, snapshots, List.of());
    }

    private OrderDetail resolveCreateDuplicateConflict(
            String idempotencyKey,
            ValidatedCreateInput input,
            byte[] requestHash,
            DuplicateKeyException originalException
    ) {
        try {
            OrderIdempotencyEntity existingIdem = orderIdempotencyMapper.findByKey(
                    OrderIdempotencyScope.CREATE, input.bookingId(), idempotencyKey
            );
            if (existingIdem != null) {
                return handleExistingIdempotency(existingIdem, requestHash);
            }
            OrderEntity existingOrder = orderMapper.findByBookingId(input.bookingId());
            if (existingOrder != null) {
                return handleExistingBookingOrder(existingOrder, requestHash);
            }
        } catch (DataAccessException ex) {
            log.error("Failed to resolve duplicate key conflict for bookingId={}", input.bookingId(), ex);
            throw new OrderServiceUnavailableException("订单服务暂时不可用，请稍后重试");
        }
        throw new OrderConflictException("ORDER_CREATE_CONFLICT", "订单创建发生并发冲突: " + originalException.getMostSpecificCause().getMessage());
    }

    private OrderDetail handleExistingIdempotency(OrderIdempotencyEntity existingIdem, byte[] requestHash) {
        if (!Arrays.equals(existingIdem.getRequestHash(), requestHash)) {
            throw new OrderConflictException("IDEMPOTENCY_KEY_CONFLICT", "幂等键已用于不同的建单请求");
        }
        if (OrderIdempotencyStatus.SUCCEEDED.equals(existingIdem.getOperationStatus())
                && existingIdem.getResultRefId() != null) {
            OrderEntity order = orderMapper.selectById(existingIdem.getResultRefId());
            if (order != null) {
                return assembleOrderDetail(order);
            }
        }
        if (OrderIdempotencyStatus.PROCESSING.equals(existingIdem.getOperationStatus())) {
            throw new OrderConflictException("ORDER_CREATION_IN_PROGRESS", "相同建单请求正在处理中，请稍后查询");
        }
        throw new OrderConflictException("ORDER_CREATE_FAILED", "该幂等建单请求已失败，请更换幂等键后重试");
    }

    private OrderDetail handleExistingBookingOrder(OrderEntity existingOrder, byte[] requestHash) {
        List<OrderPriceSnapshotEntity> existingSnapshots =
                orderPriceSnapshotMapper.findByOrderIdOrderBySlotStart(existingOrder.getOrderId());
        List<CanonicalSlot> canonicalSlots = existingSnapshots.stream()
                .map(snapshot -> new CanonicalSlot(
                        snapshot.getBookingSlotId(),
                        snapshot.getCourtId(),
                        snapshot.getSlotStartAtUtc().toInstant(ZoneOffset.UTC),
                        snapshot.getUnitAmount()
                ))
                .sorted(Comparator.comparing(CanonicalSlot::slotStartAtUtc))
                .toList();
        byte[] existingHash = OrderRequestHashSupport.hashCreateOrderRequest(
                existingOrder.getBookingId(),
                existingOrder.getUserId(),
                existingOrder.getVenueId(),
                existingOrder.getCourtId(),
                existingOrder.getMerchantIdSnapshot(),
                existingOrder.getVenueNameSnapshot(),
                existingOrder.getCourtCodeSnapshot(),
                existingOrder.getSportTypeSnapshot(),
                existingOrder.getBusinessDate(),
                existingOrder.getVenueZoneId(),
                existingOrder.getTotalAmount(),
                canonicalSlots
        );
        if (!Arrays.equals(existingHash, requestHash)) {
            throw new OrderConflictException("ORDER_BOOKING_CONFLICT", "该预约已关联不同内容的订单");
        }
        List<PaymentRecordEntity> payments =
                paymentRecordMapper.findByOrderIdOrderByRequestedAt(existingOrder.getOrderId());
        return OrderDetail.from(existingOrder, existingSnapshots, payments);
    }

    private OrderDetail assembleOrderDetail(OrderEntity order) {
        List<OrderPriceSnapshotEntity> snapshots = orderPriceSnapshotMapper.findByOrderIdOrderBySlotStart(order.getOrderId());
        List<PaymentRecordEntity> payments = paymentRecordMapper.findByOrderIdOrderByRequestedAt(order.getOrderId());
        return OrderDetail.from(order, snapshots, payments);
    }

    private ValidatedCreateInput validateCreateRequest(InternalCreateOrderRequest request) {
        Long bookingId = parsePositiveId(request.bookingId(), "bookingId");
        Long userId = parsePositiveId(request.userId(), "userId");
        Long venueId = parsePositiveId(request.venueId(), "venueId");
        Long courtId = parsePositiveId(request.courtId(), "courtId");
        Long merchantIdSnapshot = parsePositiveId(request.merchantIdSnapshot(), "merchantIdSnapshot");

        String venueNameSnapshot = request.venueNameSnapshot().trim();
        String courtCodeSnapshot = request.courtCodeSnapshot().trim();
        String sportTypeSnapshot = request.sportTypeSnapshot().trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_SPORT_TYPES.contains(sportTypeSnapshot)) {
            throw new InvalidOrderRequestException("不支持的运动类型: " + request.sportTypeSnapshot());
        }

        String venueZoneId = request.venueZoneId().trim();
        try {
            ZoneId.of(venueZoneId);
        } catch (DateTimeException ex) {
            throw new InvalidOrderRequestException("无效的场馆时区: " + request.venueZoneId());
        }

        BigDecimal totalAmount = normalizeMoney(request.totalAmount(), "totalAmount");
        List<CanonicalSlot> slots = new ArrayList<>(request.slots().size());
        BigDecimal sum = BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
        for (InternalOrderSlotRequest slot : request.slots()) {
            Long bookingSlotId = parsePositiveId(slot.bookingSlotId(), "slots.bookingSlotId");
            Long slotCourtId = parsePositiveId(slot.courtId(), "slots.courtId");
            if (!slotCourtId.equals(courtId)) {
                throw new InvalidOrderRequestException("订单明细场地必须与主场地一致");
            }
            Instant startAtUtc = slot.slotStartAtUtc();
            if (startAtUtc.getNano() != 0 || startAtUtc.getEpochSecond() % 60 != 0) {
                throw new InvalidOrderRequestException("时间片起点必须精确到分钟");
            }
            BigDecimal unitAmount = normalizeMoney(slot.unitAmount(), "slots.unitAmount");
            sum = sum.add(unitAmount);
            slots.add(new CanonicalSlot(bookingSlotId, slotCourtId, startAtUtc, unitAmount));
        }

        slots.sort(Comparator.comparing(CanonicalSlot::slotStartAtUtc));
        for (int i = 1; i < slots.size(); i++) {
            Instant prev = slots.get(i - 1).slotStartAtUtc();
            Instant curr = slots.get(i).slotStartAtUtc();
            if (!curr.equals(prev.plusSeconds(3600))) {
                throw new InvalidOrderRequestException("订单时间片必须为无重复且连续的 60 分钟片");
            }
        }
        if (sum.compareTo(totalAmount) != 0) {
            throw new InvalidOrderRequestException("订单总额必须严格等于全部逐片金额之和");
        }

        return new ValidatedCreateInput(
                bookingId,
                userId,
                venueId,
                courtId,
                merchantIdSnapshot,
                venueNameSnapshot,
                courtCodeSnapshot,
                sportTypeSnapshot,
                venueZoneId,
                totalAmount,
                List.copyOf(slots)
        );
    }

    private BigDecimal normalizeMoney(BigDecimal raw, String field) {
        if (raw == null) {
            throw new InvalidOrderRequestException(field + " 不能为空");
        }
        BigDecimal stripped = raw.stripTrailingZeros();
        if (stripped.scale() > 2) {
            throw new InvalidOrderRequestException(field + " 最多保留两位小数");
        }
        BigDecimal scaled = raw.setScale(2, RoundingMode.UNNECESSARY);
        if (scaled.compareTo(BigDecimal.ZERO) < 0 || scaled.compareTo(MAX_AMOUNT) > 0) {
            throw new InvalidOrderRequestException(field + " 超出有效人民币金额范围");
        }
        return scaled;
    }

    private String normalizeIdempotencyKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            throw new InvalidOrderRequestException("缺少请求头 Idempotency-Key");
        }
        String trimmed = rawKey.trim();
        if (trimmed.length() > 128) {
            throw new InvalidOrderRequestException("Idempotency-Key 长度不能超过 128 个字符");
        }
        return trimmed;
    }

    private Long parsePositiveId(String raw, String field) {
        if (raw == null || raw.isBlank()) {
            throw new InvalidOrderRequestException(field + " 不能为空");
        }
        try {
            long value = Long.parseLong(raw.trim());
            if (value <= 0) {
                throw new InvalidOrderRequestException(field + " 必须为正整数");
            }
            return value;
        } catch (NumberFormatException ex) {
            throw new InvalidOrderRequestException(field + " 格式无效");
        }
    }

    private String buildOrderNo(Instant createdAtUtc, long orderId) {
        long suffix = Math.floorMod(orderId, 1_000_000L);
        return "ORD" + ORDER_NO_TIME_FORMATTER.format(createdAtUtc) + String.format("%06d", suffix);
    }

    private record ValidatedCreateInput(
            Long bookingId,
            Long userId,
            Long venueId,
            Long courtId,
            Long merchantIdSnapshot,
            String venueNameSnapshot,
            String courtCodeSnapshot,
            String sportTypeSnapshot,
            String venueZoneId,
            BigDecimal totalAmount,
            List<CanonicalSlot> sortedSlots
    ) {
    }
}
