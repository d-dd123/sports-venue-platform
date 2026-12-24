package com.sportsvenue.order.order.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.common.response.PageResult;
import com.sportsvenue.order.order.constant.OrderActorType;
import com.sportsvenue.order.order.constant.OrderCloseReason;
import com.sportsvenue.order.order.constant.OrderIdempotencyScope;
import com.sportsvenue.order.order.constant.OrderIdempotencyStatus;
import com.sportsvenue.order.order.constant.OrderRefundStatus;
import com.sportsvenue.order.order.constant.OrderStatus;
import com.sportsvenue.order.order.dto.InternalCreateOrderRequest;
import com.sportsvenue.order.order.dto.InternalOrderSlotRequest;
import com.sportsvenue.order.order.dto.InternalOrderStatusSnapshot;
import com.sportsvenue.order.order.dto.InternalRefundOrderRequest;
import com.sportsvenue.order.order.dto.OrderDetail;
import com.sportsvenue.order.order.dto.OrderPayResult;
import com.sportsvenue.order.order.dto.OrderRefundResult;
import com.sportsvenue.order.order.dto.OrderSummary;
import com.sportsvenue.order.order.dto.PayOrderRequest;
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
import com.sportsvenue.order.order.support.UserMembershipClient;
import com.sportsvenue.order.order.support.UserProfileClient;
import com.sportsvenue.order.outbox.service.OrderOutboxService;
import com.sportsvenue.order.payment.constant.PaymentFailureCode;
import com.sportsvenue.order.payment.constant.PaymentStatus;
import com.sportsvenue.order.payment.entity.PaymentRecordEntity;
import com.sportsvenue.order.payment.mapper.PaymentRecordMapper;
import com.sportsvenue.order.payment.service.PaymentRecordService;
import com.sportsvenue.order.refund.entity.RefundRecordEntity;
import com.sportsvenue.order.refund.mapper.RefundRecordMapper;
import com.sportsvenue.order.refund.service.RefundRecordService;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 订单核心服务：负责内部幂等建单、按预约反查权威状态、订单详情查询、模拟支付与未支付取消裁决。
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
    private static final Set<String> ALLOWED_ORDER_STATUSES = Set.of(
            OrderStatus.PENDING_PAYMENT, OrderStatus.PAID, OrderStatus.CLOSED
    );

    private final OrderMapper orderMapper;
    private final OrderPriceSnapshotMapper orderPriceSnapshotMapper;
    private final OrderIdempotencyMapper orderIdempotencyMapper;
    private final PaymentRecordMapper paymentRecordMapper;
    private final PaymentRecordService paymentRecordService;
    private final RefundRecordMapper refundRecordMapper;
    private final RefundRecordService refundRecordService;
    private final OrderOutboxService orderOutboxService;
    private final UserMembershipClient userMembershipClient;
    private final UserProfileClient userProfileClient;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public OrderService(
            OrderMapper orderMapper,
            OrderPriceSnapshotMapper orderPriceSnapshotMapper,
            OrderIdempotencyMapper orderIdempotencyMapper,
            PaymentRecordMapper paymentRecordMapper,
            PaymentRecordService paymentRecordService,
            RefundRecordMapper refundRecordMapper,
            RefundRecordService refundRecordService,
            OrderOutboxService orderOutboxService,
            UserMembershipClient userMembershipClient,
            UserProfileClient userProfileClient,
            PlatformTransactionManager transactionManager,
            Clock applicationClock
    ) {
        this.orderMapper = orderMapper;
        this.orderPriceSnapshotMapper = orderPriceSnapshotMapper;
        this.orderIdempotencyMapper = orderIdempotencyMapper;
        this.paymentRecordMapper = paymentRecordMapper;
        this.paymentRecordService = paymentRecordService;
        this.refundRecordMapper = refundRecordMapper;
        this.refundRecordService = refundRecordService;
        this.orderOutboxService = orderOutboxService;
        this.userMembershipClient = userMembershipClient;
        this.userProfileClient = userProfileClient;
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
     * 服务间模拟原支付渠道全额退款：
     * 1) 在订单行锁事务内校验幂等键、归属预约/用户、已支付且未退款状态及原始支付成功记录；
     * 2) 写入 refund_record（唯一 successful_order_guard=orderId）、原子置 orders.refund_status=REFUNDED、写入幂等与 ORDER_REFUNDED Outbox。
     */
    public OrderRefundResult refundOrderInternal(
            String rawOrderId,
            String rawIdempotencyKey,
            InternalRefundOrderRequest request
    ) {
        String idempotencyKey = normalizeIdempotencyKey(rawIdempotencyKey);
        Long orderId = parsePositiveId(rawOrderId, "orderId");
        if (request == null) {
            throw new InvalidOrderRequestException("退款请求体不能为空");
        }
        Long bookingId = parsePositiveId(request.bookingId(), "bookingId");
        Long userId = parsePositiveId(request.userId(), "userId");
        String reason = normalizeRefundReason(request.reason());
        byte[] requestHash = OrderRequestHashSupport.hashRefundOrderRequest(orderId, bookingId, userId);

        RefundTransactionOutcome outcome;
        try {
            outcome = transactionTemplate.execute(status ->
                    executeRefundInTransaction(orderId, bookingId, userId, idempotencyKey, reason, requestHash));
        } catch (DuplicateKeyException ex) {
            outcome = resolveRefundDuplicateConflict(orderId, idempotencyKey, requestHash, ex);
        } catch (DataAccessException ex) {
            log.error("Database failure while refunding orderId={}", orderId, ex);
            throw new OrderServiceUnavailableException("订单服务暂时不可用，请稍后重试");
        }

        if (outcome instanceof RefundTransactionOutcome.Succeeded succeeded) {
            return succeeded.result();
        }
        if (outcome instanceof RefundTransactionOutcome.Conflict conflict) {
            throw new OrderConflictException(conflict.errorCode(), conflict.message());
        }
        throw new OrderServiceUnavailableException("订单退款处理异常，请稍后查询订单状态");
    }

    private RefundTransactionOutcome executeRefundInTransaction(
            Long orderId,
            Long bookingId,
            Long userId,
            String idempotencyKey,
            String reason,
            byte[] requestHash
    ) {
        OrderEntity order = orderMapper.findByIdForUpdate(orderId);
        if (order == null) {
            throw new OrderNotFoundException("订单不存在");
        }
        if (!bookingId.equals(order.getBookingId())) {
            throw new OrderConflictException("ORDER_BOOKING_MISMATCH", "订单与预约记录不匹配");
        }
        if (!userId.equals(order.getUserId())) {
            throw new OrderAccessDeniedException("无权操作他人订单退款");
        }

        OrderIdempotencyEntity existingIdem = orderIdempotencyMapper.findByKey(
                OrderIdempotencyScope.REFUND, orderId, idempotencyKey
        );
        if (existingIdem != null) {
            return resolveExistingRefundIdempotency(order, existingIdem, requestHash);
        }

        String currentRefundStatus = order.getRefundStatus() == null ? OrderRefundStatus.NONE : order.getRefundStatus();
        if (OrderRefundStatus.REFUNDED.equals(currentRefundStatus)) {
            return new RefundTransactionOutcome.Conflict("ORDER_ALREADY_REFUNDED", "订单已完成退款，请勿重复退款");
        }
        if (OrderRefundStatus.REFUNDING.equals(currentRefundStatus)) {
            return new RefundTransactionOutcome.Conflict("ORDER_REFUND_IN_PROGRESS", "订单退款正在处理中，请稍后查询");
        }
        if (!OrderStatus.PAID.equals(order.getOrderStatus())) {
            return new RefundTransactionOutcome.Conflict("ORDER_NOT_PAID", "仅已支付订单支持退款");
        }

        PaymentRecordEntity succeededPayment = paymentRecordMapper.findSucceededByOrderId(orderId);
        if (succeededPayment == null) {
            return new RefundTransactionOutcome.Conflict("PAYMENT_RECORD_NOT_FOUND", "未找到原支付成功记录，无法发起退款");
        }

        Instant nowInstant = Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);
        LocalDateTime nowUtc = LocalDateTime.ofInstant(nowInstant, ZoneOffset.UTC);

        RefundRecordEntity refund = refundRecordService.recordSucceeded(
                orderId,
                bookingId,
                succeededPayment.getPaymentId(),
                idempotencyKey,
                order.getTotalAmount(),
                reason,
                nowUtc
        );
        int updatedRows = orderMapper.markRefunded(orderId, userId, order.getTotalAmount(), order.getVersion(), nowUtc);
        if (updatedRows != 1) {
            throw new OrderConflictException("ORDER_STATE_CONFLICT", "订单状态已变更，请刷新后重试");
        }
        insertOrderIdempotency(
                OrderIdempotencyScope.REFUND,
                orderId,
                idempotencyKey,
                requestHash,
                OrderIdempotencyStatus.SUCCEEDED,
                refund.getRefundId(),
                nowUtc
        );
        long nextVersion = order.getVersion() + 1L;
        orderOutboxService.saveOrderRefundedEvent(
                orderId,
                order.getOrderNo(),
                bookingId,
                userId,
                refund.getRefundId(),
                refund.getRefundNo(),
                order.getTotalAmount(),
                refund.getRefundChannel(),
                nextVersion,
                nowUtc
        );

        order.setRefundStatus(OrderRefundStatus.REFUNDED);
        order.setRefundedAmount(order.getTotalAmount());
        order.setRefundedAt(nowUtc);
        order.setUpdatedByType(OrderActorType.USER);
        order.setUpdatedById(userId);
        order.setUpdatedAt(nowUtc);
        order.setVersion(nextVersion);
        return new RefundTransactionOutcome.Succeeded(OrderRefundResult.from(order, refund));
    }

    private RefundTransactionOutcome resolveRefundDuplicateConflict(
            Long orderId,
            String idempotencyKey,
            byte[] requestHash,
            DuplicateKeyException originalException
    ) {
        try {
            OrderEntity order = orderMapper.selectById(orderId);
            OrderIdempotencyEntity existingIdem = orderIdempotencyMapper.findByKey(
                    OrderIdempotencyScope.REFUND, orderId, idempotencyKey
            );
            if (order != null && existingIdem != null) {
                return resolveExistingRefundIdempotency(order, existingIdem, requestHash);
            }
            if (order != null && OrderRefundStatus.REFUNDED.equals(order.getRefundStatus())) {
                return new RefundTransactionOutcome.Conflict("ORDER_ALREADY_REFUNDED", "订单已完成退款，请勿重复退款");
            }
        } catch (DataAccessException ex) {
            log.error("Failed to resolve refund duplicate conflict for orderId={}", orderId, ex);
            throw new OrderServiceUnavailableException("订单服务暂时不可用，请稍后重试");
        }
        log.warn("订单退款发生并发唯一约束冲突，orderId={}，error={}",
                orderId, originalException.getMostSpecificCause().getMessage());
        throw new OrderConflictException("ORDER_REFUND_CONFLICT", "订单退款发生并发冲突，请刷新后重试");
    }

    private RefundTransactionOutcome resolveExistingRefundIdempotency(
            OrderEntity order,
            OrderIdempotencyEntity existingIdem,
            byte[] requestHash
    ) {
        if (!Arrays.equals(existingIdem.getRequestHash(), requestHash)) {
            throw new OrderConflictException("IDEMPOTENCY_KEY_CONFLICT", "幂等键已用于不同的退款请求");
        }
        RefundRecordEntity refund = existingIdem.getResultRefId() != null
                ? refundRecordMapper.selectById(existingIdem.getResultRefId())
                : refundRecordMapper.findByOrderIdAndRequestKey(order.getOrderId(), existingIdem.getIdempotencyKey());
        if (OrderIdempotencyStatus.SUCCEEDED.equals(existingIdem.getOperationStatus()) && refund != null) {
            return new RefundTransactionOutcome.Succeeded(OrderRefundResult.from(order, refund));
        }
        if (OrderIdempotencyStatus.FAILED.equals(existingIdem.getOperationStatus())) {
            String failureCode = refund != null && refund.getFailureCode() != null
                    ? refund.getFailureCode()
                    : "ORDER_REFUND_REJECTED";
            return new RefundTransactionOutcome.Conflict(failureCode, "该退款请求未通过，请刷新订单状态");
        }
        return new RefundTransactionOutcome.Conflict("ORDER_REFUND_IN_PROGRESS", "相同退款请求正在处理中，请稍后查询");
    }

    private String normalizeRefundReason(String rawReason) {
        if (rawReason == null || rawReason.isBlank()) {
            return "USER_CANCEL_AFTER_PAID";
        }
        String trimmed = rawReason.trim();
        return trimmed.length() <= 128 ? trimmed : trimmed.substring(0, 128);
    }

    /**
     * 分页查询当前登录用户的本人订单列表。
     */
    public PageResult<OrderSummary> listMyOrders(
            AuthenticatedUser currentUser,
            int page,
            int pageSize,
            String rawStatus
    ) {
        validatePagination(page, pageSize);
        String status = normalizeOptionalOrderStatus(rawStatus);
        LambdaQueryWrapper<OrderEntity> query = new LambdaQueryWrapper<OrderEntity>()
                .eq(OrderEntity::getUserId, currentUser.userId())
                .eq(status != null, OrderEntity::getOrderStatus, status)
                .orderByDesc(OrderEntity::getCreatedAt)
                .orderByDesc(OrderEntity::getOrderId);
        return executeOrderPageQuery(page, pageSize, query);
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

    /**
     * 商家分页查询名下订单列表（仅按建单时 merchant_id_snapshot 过滤）。
     */
    public PageResult<OrderSummary> listMerchantOrders(
            AuthenticatedUser currentUser,
            int page,
            int pageSize,
            String rawStatus,
            String rawVenueId,
            String rawBusinessDate
    ) {
        validatePagination(page, pageSize);
        String status = normalizeOptionalOrderStatus(rawStatus);
        Long venueId = parseOptionalPositiveId(rawVenueId, "venueId");
        LocalDate businessDate = parseOptionalBusinessDate(rawBusinessDate);
        Long merchantId = requireActiveMerchantId(currentUser.userId());

        LambdaQueryWrapper<OrderEntity> query = new LambdaQueryWrapper<OrderEntity>()
                .eq(OrderEntity::getMerchantIdSnapshot, merchantId)
                .eq(status != null, OrderEntity::getOrderStatus, status)
                .eq(venueId != null, OrderEntity::getVenueId, venueId)
                .eq(businessDate != null, OrderEntity::getBusinessDate, businessDate)
                .orderByDesc(OrderEntity::getCreatedAt)
                .orderByDesc(OrderEntity::getOrderId);
        return executeOrderPageQuery(page, pageSize, query, true);
    }

    /**
     * 商家查询名下单笔订单详情（仅校验建单时商家归属快照）。
     */
    public OrderDetail getMerchantOrderDetail(AuthenticatedUser currentUser, String rawOrderId) {
        Long orderId = parsePositiveId(rawOrderId, "orderId");
        Long merchantId = requireActiveMerchantId(currentUser.userId());
        try {
            OrderEntity order = orderMapper.selectById(orderId);
            if (order == null) {
                throw new OrderNotFoundException("订单不存在");
            }
            if (!merchantId.equals(order.getMerchantIdSnapshot())) {
                throw new OrderAccessDeniedException("无权访问非本商家归属订单");
            }
            return assembleOrderDetail(order, userProfileClient.getNickname(order.getUserId()));
        } catch (DataAccessException ex) {
            log.error("Database failure while querying merchant orderId={}", orderId, ex);
            throw new OrderServiceUnavailableException("订单服务暂时不可用，请稍后重试");
        }
    }

    /**
     * 平台管理员只读分页检索全平台订单。
     */
    public PageResult<OrderSummary> listAdminOrders(
            int page,
            int pageSize,
            String rawStatus,
            String rawOrderNo,
            String rawUserId,
            String rawMerchantId,
            String rawVenueId,
            String rawBusinessDate
    ) {
        validatePagination(page, pageSize);
        String status = normalizeOptionalOrderStatus(rawStatus);
        String orderNo = normalizeOptionalOrderNo(rawOrderNo);
        Long userId = parseOptionalPositiveId(rawUserId, "userId");
        Long merchantId = parseOptionalPositiveId(rawMerchantId, "merchantId");
        Long venueId = parseOptionalPositiveId(rawVenueId, "venueId");
        LocalDate businessDate = parseOptionalBusinessDate(rawBusinessDate);

        String orderNoPrefixPattern = toPrefixLikePattern(orderNo);
        LambdaQueryWrapper<OrderEntity> query = new LambdaQueryWrapper<OrderEntity>()
                .eq(status != null, OrderEntity::getOrderStatus, status)
                .apply(orderNoPrefixPattern != null, "order_no LIKE {0} ESCAPE '!'", orderNoPrefixPattern)
                .eq(userId != null, OrderEntity::getUserId, userId)
                .eq(merchantId != null, OrderEntity::getMerchantIdSnapshot, merchantId)
                .eq(venueId != null, OrderEntity::getVenueId, venueId)
                .eq(businessDate != null, OrderEntity::getBusinessDate, businessDate)
                .orderByDesc(OrderEntity::getCreatedAt)
                .orderByDesc(OrderEntity::getOrderId);
        return executeOrderPageQuery(page, pageSize, query, true);
    }

    /**
     * 平台管理员只读查询单笔订单详情。
     */
    public OrderDetail getAdminOrderDetail(String rawOrderId) {
        Long orderId = parsePositiveId(rawOrderId, "orderId");
        try {
            OrderEntity order = orderMapper.selectById(orderId);
            if (order == null) {
                throw new OrderNotFoundException("订单不存在");
            }
            return assembleOrderDetail(order, userProfileClient.getNickname(order.getUserId()));
        } catch (DataAccessException ex) {
            log.error("Database failure while querying admin orderId={}", orderId, ex);
            throw new OrderServiceUnavailableException("订单服务暂时不可用，请稍后重试");
        }
    }

    /**
     * 模拟支付本人待支付订单：
     * 1) 在订单行锁事务内校验归属、幂等键、状态、支付截止时间与金额；
     * 2) 支付成功写入 payment_record(SUCCEEDED, successful_order_guard=orderId)、原子置 PAID 并同事务落库 OrderPaid Outbox；
     * 3) 超时空窗期（now >= payment_deadline）惰性关单为 CLOSED(TIMEOUT)、记录 LATE 支付并同事务落库 OrderClosed Outbox；
     * 4) 迟到、已关闭、已支付或金额不符的尝试记录留痕后提交事务，再向客户端返回 409 冲突。
     */
    public OrderPayResult payOrder(
            AuthenticatedUser currentUser,
            String rawOrderId,
            String rawIdempotencyKey,
            PayOrderRequest request
    ) {
        String idempotencyKey = normalizeIdempotencyKey(rawIdempotencyKey);
        Long orderId = parsePositiveId(rawOrderId, "orderId");
        BigDecimal payAmount = normalizeMoney(request == null ? null : request.amount(), "amount");
        byte[] requestHash = OrderRequestHashSupport.hashPayOrderRequest(orderId, currentUser.userId(), payAmount);

        PayTransactionOutcome outcome;
        try {
            outcome = transactionTemplate.execute(status ->
                    executePayInTransaction(currentUser.userId(), orderId, idempotencyKey, payAmount, requestHash));
        } catch (DuplicateKeyException ex) {
            outcome = resolvePayDuplicateConflict(orderId, idempotencyKey, requestHash, ex);
        } catch (DataAccessException ex) {
            log.error("Database failure while paying orderId={}", orderId, ex);
            throw new OrderServiceUnavailableException("订单服务暂时不可用，请稍后重试");
        }

        if (outcome instanceof PayTransactionOutcome.Succeeded succeeded) {
            return succeeded.result();
        }
        if (outcome instanceof PayTransactionOutcome.Conflict conflict) {
            throw new OrderConflictException(conflict.errorCode(), conflict.message());
        }
        throw new OrderServiceUnavailableException("订单支付处理异常，请稍后查询订单状态");
    }

    private PayTransactionOutcome executePayInTransaction(
            Long userId,
            Long orderId,
            String idempotencyKey,
            BigDecimal payAmount,
            byte[] requestHash
    ) {
        OrderEntity order = orderMapper.findByIdForUpdate(orderId);
        if (order == null) {
            throw new OrderNotFoundException("订单不存在");
        }
        if (!order.getUserId().equals(userId)) {
            throw new OrderAccessDeniedException("无权支付他人订单");
        }

        OrderIdempotencyEntity existingIdem = orderIdempotencyMapper.findByKey(
                OrderIdempotencyScope.PAY, orderId, idempotencyKey
        );
        if (existingIdem != null) {
            return resolveExistingPayIdempotency(order, existingIdem, requestHash);
        }

        Instant nowInstant = Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);
        LocalDateTime nowUtc = LocalDateTime.ofInstant(nowInstant, ZoneOffset.UTC);

        // 1. 已支付：拒绝重复支付并记录 REJECTED
        if (OrderStatus.PAID.equals(order.getOrderStatus())) {
            PaymentRecordEntity payment = paymentRecordService.recordFailure(
                    orderId, idempotencyKey, payAmount, PaymentStatus.REJECTED, PaymentFailureCode.ORDER_ALREADY_PAID, nowUtc
            );
            insertPayIdempotency(orderId, idempotencyKey, requestHash, OrderIdempotencyStatus.FAILED, payment.getPaymentId(), nowUtc);
            return new PayTransactionOutcome.Conflict(
                    PaymentFailureCode.ORDER_ALREADY_PAID,
                    failureMessageFor(PaymentFailureCode.ORDER_ALREADY_PAID)
            );
        }

        // 2. 已关闭：绝不重新激活，按关闭原因记录 LATE 或 REJECTED
        if (OrderStatus.CLOSED.equals(order.getOrderStatus())) {
            boolean timeoutClosed = OrderCloseReason.TIMEOUT.equals(order.getCloseReason());
            String paymentStatus = timeoutClosed ? PaymentStatus.LATE : PaymentStatus.REJECTED;
            String failureCode = timeoutClosed ? PaymentFailureCode.ORDER_TIMEOUT_CLOSED : PaymentFailureCode.ORDER_CLOSED;
            PaymentRecordEntity payment = paymentRecordService.recordFailure(
                    orderId, idempotencyKey, payAmount, paymentStatus, failureCode, nowUtc
            );
            insertPayIdempotency(orderId, idempotencyKey, requestHash, OrderIdempotencyStatus.FAILED, payment.getPaymentId(), nowUtc);
            return new PayTransactionOutcome.Conflict(failureCode, failureMessageFor(failureCode));
        }

        if (!OrderStatus.PENDING_PAYMENT.equals(order.getOrderStatus())) {
            throw new OrderConflictException("ORDER_STATE_INVALID", "订单当前状态不支持支付");
        }

        // 3. 超时空窗期惰性关单（now >= payment_deadline）：原子关闭为 CLOSED(TIMEOUT) + 记录 LATE + 写 OrderClosed Outbox
        if (!nowUtc.isBefore(order.getPaymentDeadline())) {
            int closedRows = orderMapper.markClosedByTimeout(orderId, order.getVersion(), nowUtc);
            if (closedRows != 1) {
                throw new OrderConflictException("ORDER_STATE_CONFLICT", "订单状态已变更，请刷新后重试");
            }
            PaymentRecordEntity payment = paymentRecordService.recordFailure(
                    orderId, idempotencyKey, payAmount, PaymentStatus.LATE, PaymentFailureCode.ORDER_PAYMENT_EXPIRED, nowUtc
            );
            insertPayIdempotency(orderId, idempotencyKey, requestHash, OrderIdempotencyStatus.FAILED, payment.getPaymentId(), nowUtc);
            orderOutboxService.saveOrderClosedEvent(
                    orderId,
                    order.getOrderNo(),
                    order.getBookingId(),
                    order.getUserId(),
                    OrderCloseReason.TIMEOUT,
                    order.getVersion() + 1L,
                    nowUtc
            );
            return new PayTransactionOutcome.Conflict(
                    PaymentFailureCode.ORDER_PAYMENT_EXPIRED,
                    failureMessageFor(PaymentFailureCode.ORDER_PAYMENT_EXPIRED)
            );
        }

        // 4. 金额校验：须严格等于 orders.total_amount，不符则保留 PENDING_PAYMENT 并记录 REJECTED
        if (payAmount.compareTo(order.getTotalAmount()) != 0) {
            PaymentRecordEntity payment = paymentRecordService.recordFailure(
                    orderId, idempotencyKey, payAmount, PaymentStatus.REJECTED, PaymentFailureCode.PAYMENT_AMOUNT_MISMATCH, nowUtc
            );
            insertPayIdempotency(orderId, idempotencyKey, requestHash, OrderIdempotencyStatus.FAILED, payment.getPaymentId(), nowUtc);
            return new PayTransactionOutcome.Conflict(
                    PaymentFailureCode.PAYMENT_AMOUNT_MISMATCH,
                    failureMessageFor(PaymentFailureCode.PAYMENT_AMOUNT_MISMATCH)
            );
        }

        // 5. 支付成功：写 SUCCEEDED 留痕（唯一 successful_order_guard）+ 原子置 PAID + 写幂等 + 写 OrderPaid Outbox
        PaymentRecordEntity payment = paymentRecordService.recordSucceeded(orderId, idempotencyKey, payAmount, nowUtc);
        int paidRows = orderMapper.markPaid(orderId, userId, order.getVersion(), nowUtc);
        if (paidRows != 1) {
            throw new OrderConflictException("ORDER_STATE_CONFLICT", "订单状态已变更，请刷新后重试");
        }
        insertPayIdempotency(orderId, idempotencyKey, requestHash, OrderIdempotencyStatus.SUCCEEDED, payment.getPaymentId(), nowUtc);
        long nextVersion = order.getVersion() + 1L;
        orderOutboxService.saveOrderPaidEvent(
                orderId,
                order.getOrderNo(),
                order.getBookingId(),
                order.getUserId(),
                payment.getPaymentId(),
                order.getTotalAmount(),
                nextVersion,
                nowUtc
        );

        order.setOrderStatus(OrderStatus.PAID);
        order.setCloseReason(null);
        order.setPaidAt(nowUtc);
        order.setClosedAt(null);
        order.setUpdatedByType(OrderActorType.USER);
        order.setUpdatedById(userId);
        order.setUpdatedAt(nowUtc);
        order.setVersion(nextVersion);
        return new PayTransactionOutcome.Succeeded(OrderPayResult.from(order, payment));
    }

    private PayTransactionOutcome resolvePayDuplicateConflict(
            Long orderId,
            String idempotencyKey,
            byte[] requestHash,
            DuplicateKeyException originalException
    ) {
        try {
            OrderEntity order = orderMapper.selectById(orderId);
            OrderIdempotencyEntity existingIdem = orderIdempotencyMapper.findByKey(
                    OrderIdempotencyScope.PAY, orderId, idempotencyKey
            );
            if (order != null && existingIdem != null) {
                return resolveExistingPayIdempotency(order, existingIdem, requestHash);
            }
        } catch (DataAccessException ex) {
            log.error("Failed to resolve payment duplicate conflict for orderId={}", orderId, ex);
            throw new OrderServiceUnavailableException("订单服务暂时不可用，请稍后重试");
        }
        log.warn("订单支付发生并发唯一约束冲突，orderId={}，error={}",
                orderId, originalException.getMostSpecificCause().getMessage());
        throw new OrderConflictException("ORDER_PAY_CONFLICT", "订单支付发生并发冲突，请刷新后重试");
    }

    private PayTransactionOutcome resolveExistingPayIdempotency(
            OrderEntity order,
            OrderIdempotencyEntity existingIdem,
            byte[] requestHash
    ) {
        if (!Arrays.equals(existingIdem.getRequestHash(), requestHash)) {
            throw new OrderConflictException("IDEMPOTENCY_KEY_CONFLICT", "幂等键已用于不同的支付请求");
        }
        PaymentRecordEntity payment = existingIdem.getResultRefId() != null
                ? paymentRecordMapper.selectById(existingIdem.getResultRefId())
                : paymentRecordMapper.findByOrderIdAndRequestKey(order.getOrderId(), existingIdem.getIdempotencyKey());
        if (OrderIdempotencyStatus.SUCCEEDED.equals(existingIdem.getOperationStatus()) && payment != null) {
            return new PayTransactionOutcome.Succeeded(OrderPayResult.from(order, payment));
        }
        if (OrderIdempotencyStatus.FAILED.equals(existingIdem.getOperationStatus())) {
            String failureCode = payment != null && payment.getFailureCode() != null
                    ? payment.getFailureCode()
                    : "PAYMENT_REJECTED";
            return new PayTransactionOutcome.Conflict(failureCode, failureMessageFor(failureCode));
        }
        return new PayTransactionOutcome.Conflict("PAYMENT_IN_PROGRESS", "相同支付请求正在处理中，请稍后查询");
    }

    private void insertPayIdempotency(
            Long orderId,
            String idempotencyKey,
            byte[] requestHash,
            String operationStatus,
            Long paymentId,
            LocalDateTime nowUtc
    ) {
        insertOrderIdempotency(
                OrderIdempotencyScope.PAY,
                orderId,
                idempotencyKey,
                requestHash,
                operationStatus,
                paymentId,
                nowUtc
        );
    }

    private void insertOrderIdempotency(
            String scopeType,
            Long scopeId,
            String idempotencyKey,
            byte[] requestHash,
            String operationStatus,
            Long resultRefId,
            LocalDateTime nowUtc
    ) {
        OrderIdempotencyEntity idempotency = new OrderIdempotencyEntity();
        idempotency.setScopeType(scopeType);
        idempotency.setScopeId(scopeId);
        idempotency.setIdempotencyKey(idempotencyKey);
        idempotency.setRequestHash(requestHash);
        idempotency.setOperationStatus(operationStatus);
        idempotency.setResultRefId(resultRefId);
        idempotency.setCreatedAt(nowUtc);
        idempotency.setUpdatedAt(nowUtc);
        idempotency.setExpiresAt(nowUtc.plusHours(IDEMPOTENCY_TTL_HOURS));
        orderIdempotencyMapper.insert(idempotency);
    }

    /**
     * 取消本人未支付订单：
     * 1) 在订单行锁事务内校验归属、幂等键与状态；
     * 2) 仅 PENDING_PAYMENT 且未过支付截止时间可取消：原子置 CLOSED(USER_CANCEL)、写幂等并同事务落库 OrderClosed Outbox；
     * 3) 若请求到达时已到或超过支付截止时间，执行惰性超时关单（CLOSED(TIMEOUT) + Outbox）并提交事务后返回 409；
     * 4) 若订单已 PAID 或已 CLOSED，拒绝取消并返回 409（同幂等键同参重试除外）。
     */
    public OrderDetail cancelOrder(
            AuthenticatedUser currentUser,
            String rawOrderId,
            String rawIdempotencyKey
    ) {
        String idempotencyKey = normalizeIdempotencyKey(rawIdempotencyKey);
        Long orderId = parsePositiveId(rawOrderId, "orderId");
        byte[] requestHash = OrderRequestHashSupport.hashCancelOrderRequest(orderId, currentUser.userId());

        CancelTransactionOutcome outcome;
        try {
            outcome = transactionTemplate.execute(status ->
                    executeCancelInTransaction(currentUser.userId(), orderId, idempotencyKey, requestHash));
        } catch (DuplicateKeyException ex) {
            outcome = resolveCancelDuplicateConflict(orderId, idempotencyKey, requestHash, ex);
        } catch (DataAccessException ex) {
            log.error("Database failure while cancelling orderId={}", orderId, ex);
            throw new OrderServiceUnavailableException("订单服务暂时不可用，请稍后重试");
        }

        if (outcome instanceof CancelTransactionOutcome.Succeeded succeeded) {
            return succeeded.detail();
        }
        if (outcome instanceof CancelTransactionOutcome.Conflict conflict) {
            throw new OrderConflictException(conflict.errorCode(), conflict.message());
        }
        throw new OrderServiceUnavailableException("订单取消处理异常，请稍后查询订单状态");
    }

    private CancelTransactionOutcome executeCancelInTransaction(
            Long userId,
            Long orderId,
            String idempotencyKey,
            byte[] requestHash
    ) {
        OrderEntity order = orderMapper.findByIdForUpdate(orderId);
        if (order == null) {
            throw new OrderNotFoundException("订单不存在");
        }
        if (!order.getUserId().equals(userId)) {
            throw new OrderAccessDeniedException("无权取消他人订单");
        }

        OrderIdempotencyEntity existingIdem = orderIdempotencyMapper.findByKey(
                OrderIdempotencyScope.CANCEL, orderId, idempotencyKey
        );
        if (existingIdem != null) {
            return resolveExistingCancelIdempotency(order, existingIdem, requestHash);
        }

        if (OrderStatus.PAID.equals(order.getOrderStatus())) {
            throw new OrderConflictException("ORDER_ALREADY_PAID", "订单已支付，不支持取消");
        }
        if (OrderStatus.CLOSED.equals(order.getOrderStatus())) {
            if (OrderCloseReason.TIMEOUT.equals(order.getCloseReason())) {
                throw new OrderConflictException("ORDER_TIMEOUT_CLOSED", "订单已超时关闭，无法取消");
            }
            throw new OrderConflictException("ORDER_ALREADY_CANCELLED", "订单已取消，请勿重复操作");
        }
        if (!OrderStatus.PENDING_PAYMENT.equals(order.getOrderStatus())) {
            throw new OrderConflictException("ORDER_STATE_INVALID", "订单当前状态不支持取消");
        }

        Instant nowInstant = Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);
        LocalDateTime nowUtc = LocalDateTime.ofInstant(nowInstant, ZoneOffset.UTC);

        // 超过支付截止时间：执行惰性超时关单并提交事务，随后向调用方返回 409
        if (!nowUtc.isBefore(order.getPaymentDeadline())) {
            int closedRows = orderMapper.markClosedByTimeout(orderId, order.getVersion(), nowUtc);
            if (closedRows != 1) {
                throw new OrderConflictException("ORDER_STATE_CONFLICT", "订单状态已变更，请刷新后重试");
            }
            orderOutboxService.saveOrderClosedEvent(
                    orderId,
                    order.getOrderNo(),
                    order.getBookingId(),
                    order.getUserId(),
                    OrderCloseReason.TIMEOUT,
                    order.getVersion() + 1L,
                    nowUtc
            );
            return new CancelTransactionOutcome.Conflict("ORDER_TIMEOUT_CLOSED", "订单已超时关闭，无法取消");
        }

        int cancelledRows = orderMapper.markClosedByUserCancel(orderId, userId, order.getVersion(), nowUtc);
        if (cancelledRows != 1) {
            throw new OrderConflictException("ORDER_STATE_CONFLICT", "订单状态已变更，请刷新后重试");
        }
        insertOrderIdempotency(
                OrderIdempotencyScope.CANCEL,
                orderId,
                idempotencyKey,
                requestHash,
                OrderIdempotencyStatus.SUCCEEDED,
                orderId,
                nowUtc
        );
        long nextVersion = order.getVersion() + 1L;
        orderOutboxService.saveOrderClosedEvent(
                orderId,
                order.getOrderNo(),
                order.getBookingId(),
                order.getUserId(),
                OrderCloseReason.USER_CANCEL,
                nextVersion,
                nowUtc
        );

        order.setOrderStatus(OrderStatus.CLOSED);
        order.setCloseReason(OrderCloseReason.USER_CANCEL);
        order.setClosedAt(nowUtc);
        order.setUpdatedByType(OrderActorType.USER);
        order.setUpdatedById(userId);
        order.setUpdatedAt(nowUtc);
        order.setVersion(nextVersion);
        return new CancelTransactionOutcome.Succeeded(assembleOrderDetail(order));
    }

    private CancelTransactionOutcome resolveCancelDuplicateConflict(
            Long orderId,
            String idempotencyKey,
            byte[] requestHash,
            DuplicateKeyException originalException
    ) {
        try {
            OrderEntity order = orderMapper.selectById(orderId);
            OrderIdempotencyEntity existingIdem = orderIdempotencyMapper.findByKey(
                    OrderIdempotencyScope.CANCEL, orderId, idempotencyKey
            );
            if (order != null && existingIdem != null) {
                return resolveExistingCancelIdempotency(order, existingIdem, requestHash);
            }
        } catch (DataAccessException ex) {
            log.error("Failed to resolve cancel duplicate conflict for orderId={}", orderId, ex);
            throw new OrderServiceUnavailableException("订单服务暂时不可用，请稍后重试");
        }
        log.warn("订单取消发生并发唯一约束冲突，orderId={}，error={}",
                orderId, originalException.getMostSpecificCause().getMessage());
        throw new OrderConflictException("ORDER_CANCEL_CONFLICT", "订单取消发生并发冲突，请刷新后重试");
    }

    private CancelTransactionOutcome resolveExistingCancelIdempotency(
            OrderEntity order,
            OrderIdempotencyEntity existingIdem,
            byte[] requestHash
    ) {
        if (!Arrays.equals(existingIdem.getRequestHash(), requestHash)) {
            throw new OrderConflictException("IDEMPOTENCY_KEY_CONFLICT", "幂等键已用于不同的取消请求");
        }
        if (OrderIdempotencyStatus.SUCCEEDED.equals(existingIdem.getOperationStatus())) {
            return new CancelTransactionOutcome.Succeeded(assembleOrderDetail(order));
        }
        if (OrderIdempotencyStatus.FAILED.equals(existingIdem.getOperationStatus())) {
            return new CancelTransactionOutcome.Conflict("ORDER_CANCEL_REJECTED", "该取消请求已被拒绝，请刷新订单状态");
        }
        return new CancelTransactionOutcome.Conflict("ORDER_CANCEL_IN_PROGRESS", "相同取消请求正在处理中，请稍后查询");
    }

    private String failureMessageFor(String failureCode) {
        return switch (failureCode) {
            case PaymentFailureCode.ORDER_ALREADY_PAID -> "订单已支付，请勿重复支付";
            case PaymentFailureCode.ORDER_TIMEOUT_CLOSED -> "订单已超时关闭，无法支付";
            case PaymentFailureCode.ORDER_CLOSED -> "订单已关闭，无法支付";
            case PaymentFailureCode.ORDER_PAYMENT_EXPIRED -> "订单已超过支付截止时间并已关闭";
            case PaymentFailureCode.PAYMENT_AMOUNT_MISMATCH -> "支付金额与订单应付金额不一致";
            default -> "订单支付未通过，请刷新订单状态后确认";
        };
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
        order.setRefundStatus(OrderRefundStatus.NONE);
        order.setRefundedAmount(BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY));
        order.setCloseReason(null);
        order.setPaidAt(null);
        order.setRefundedAt(null);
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
        return OrderDetail.from(order, snapshots, List.of(), List.of());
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
        log.warn("订单创建发生并发唯一约束冲突，bookingId={}，error={}",
                input.bookingId(), originalException.getMostSpecificCause().getMessage());
        throw new OrderConflictException("ORDER_CREATE_CONFLICT", "订单创建发生并发冲突，请刷新后重试");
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
        List<RefundRecordEntity> refunds =
                refundRecordMapper.findByOrderIdOrderByRequestedAt(existingOrder.getOrderId());
        return OrderDetail.from(existingOrder, existingSnapshots, payments, refunds);
    }

    private OrderDetail assembleOrderDetail(OrderEntity order) {
        return assembleOrderDetail(order, null);
    }

    private OrderDetail assembleOrderDetail(OrderEntity order, String userNickname) {
        List<OrderPriceSnapshotEntity> snapshots = orderPriceSnapshotMapper.findByOrderIdOrderBySlotStart(order.getOrderId());
        List<PaymentRecordEntity> payments = paymentRecordMapper.findByOrderIdOrderByRequestedAt(order.getOrderId());
        List<RefundRecordEntity> refunds = refundRecordMapper.findByOrderIdOrderByRequestedAt(order.getOrderId());
        return OrderDetail.from(order, userNickname, snapshots, payments, refunds);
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
        if (raw.compareTo(BigDecimal.ZERO) < 0 || raw.compareTo(MAX_AMOUNT) > 0) {
            throw new InvalidOrderRequestException(field + " 超出有效人民币金额范围");
        }
        BigDecimal stripped = raw.stripTrailingZeros();
        if (stripped.scale() > 2) {
            throw new InvalidOrderRequestException(field + " 最多保留两位小数");
        }
        return stripped.setScale(2, RoundingMode.UNNECESSARY);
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

    private PageResult<OrderSummary> executeOrderPageQuery(
            int page,
            int pageSize,
            LambdaQueryWrapper<OrderEntity> query
    ) {
        return executeOrderPageQuery(page, pageSize, query, false);
    }

    private PageResult<OrderSummary> executeOrderPageQuery(
            int page,
            int pageSize,
            LambdaQueryWrapper<OrderEntity> query,
            boolean includeUserNickname
    ) {
        try {
            Page<OrderEntity> mpPage = orderMapper.selectPage(new Page<>(page, pageSize), query);
            List<OrderEntity> records = mpPage.getRecords();
            Map<Long, String> nicknames = Map.of();
            if (includeUserNickname && !records.isEmpty()) {
                List<Long> userIds = records.stream()
                        .map(OrderEntity::getUserId)
                        .filter(Objects::nonNull)
                        .distinct()
                        .toList();
                nicknames = userProfileClient.getNicknames(userIds);
            }
            Map<Long, String> resolvedNicknames = nicknames;
            List<OrderSummary> items = records.stream()
                    .map(entity -> OrderSummary.from(
                            entity,
                            includeUserNickname ? resolvedNicknames.get(entity.getUserId()) : null
                    ))
                    .toList();
            return new PageResult<>(items, mpPage.getCurrent(), mpPage.getSize(), mpPage.getTotal());
        } catch (DataAccessException ex) {
            log.error("Database failure while listing orders", ex);
            throw new OrderServiceUnavailableException("订单查询服务暂时不可用，请稍后重试");
        }
    }

    private Long requireActiveMerchantId(Long userId) {
        return userMembershipClient.getActiveMerchantId(userId)
                .orElseThrow(() -> new OrderAccessDeniedException("当前账号未绑定有效的商家成员授权"));
    }

    private void validatePagination(int page, int pageSize) {
        if (page < 1 || page > 1000) {
            throw new InvalidOrderRequestException("page 必须在 1 到 1000 之间");
        }
        if (pageSize < 1 || pageSize > 100) {
            throw new InvalidOrderRequestException("pageSize 必须在 1 到 100 之间");
        }
    }

    private String normalizeOptionalOrderStatus(String rawStatus) {
        if (rawStatus == null || rawStatus.isBlank()) {
            return null;
        }
        String normalized = rawStatus.trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_ORDER_STATUSES.contains(normalized)) {
            throw new InvalidOrderRequestException("无效的订单状态: " + rawStatus);
        }
        return normalized;
    }

    private String normalizeOptionalOrderNo(String rawOrderNo) {
        if (rawOrderNo == null || rawOrderNo.isBlank()) {
            return null;
        }
        String trimmed = rawOrderNo.trim();
        if (trimmed.length() > 40) {
            throw new InvalidOrderRequestException("orderNo 长度不能超过 40 个字符");
        }
        return trimmed;
    }

    private String toPrefixLikePattern(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String escaped = raw.trim()
                .replace("!", "!!")
                .replace("%", "!%")
                .replace("_", "!_");
        return escaped + "%";
    }

    private Long parseOptionalPositiveId(String raw, String field) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return parsePositiveId(raw, field);
    }

    private LocalDate parseOptionalBusinessDate(String rawDate) {
        if (rawDate == null || rawDate.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(rawDate.trim());
        } catch (DateTimeParseException ex) {
            throw new InvalidOrderRequestException("businessDate 格式无效，应为 YYYY-MM-DD");
        }
    }

    private String buildOrderNo(Instant createdAtUtc, long orderId) {
        return "ORD" + ORDER_NO_TIME_FORMATTER.format(createdAtUtc) + Long.toUnsignedString(orderId);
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

    private sealed interface PayTransactionOutcome
            permits PayTransactionOutcome.Succeeded, PayTransactionOutcome.Conflict {

        record Succeeded(OrderPayResult result) implements PayTransactionOutcome {
        }

        record Conflict(String errorCode, String message) implements PayTransactionOutcome {
        }
    }

    private sealed interface CancelTransactionOutcome
            permits CancelTransactionOutcome.Succeeded, CancelTransactionOutcome.Conflict {

        record Succeeded(OrderDetail detail) implements CancelTransactionOutcome {
        }

        record Conflict(String errorCode, String message) implements CancelTransactionOutcome {
        }
    }

    private sealed interface RefundTransactionOutcome
            permits RefundTransactionOutcome.Succeeded, RefundTransactionOutcome.Conflict {

        record Succeeded(OrderRefundResult result) implements RefundTransactionOutcome {
        }

        record Conflict(String errorCode, String message) implements RefundTransactionOutcome {
        }
    }
}
