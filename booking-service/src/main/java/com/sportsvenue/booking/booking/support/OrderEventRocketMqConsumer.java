package com.sportsvenue.booking.booking.support;

import com.sportsvenue.booking.booking.service.BookingOrderEventService;
import com.sportsvenue.booking.config.BookingRocketMqProperties;
import org.apache.rocketmq.client.consumer.DefaultMQPushConsumer;
import org.apache.rocketmq.client.consumer.listener.ConsumeConcurrentlyContext;
import org.apache.rocketmq.client.consumer.listener.ConsumeConcurrentlyStatus;
import org.apache.rocketmq.client.consumer.listener.MessageListenerConcurrently;
import org.apache.rocketmq.common.consumer.ConsumeFromWhere;
import org.apache.rocketmq.common.message.MessageExt;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * RocketMQ 5.x 原生 Remoting 推模式消费者：订阅 order-service 订单终态事件并转交幂等处理器。
 * 通过 SmartLifecycle 控制晚启先停，并在启动失败时后台定时自动重连。
 */
@Component
public class OrderEventRocketMqConsumer implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(OrderEventRocketMqConsumer.class);
    private static final String SUBSCRIPTION_EXPRESSION = "OrderPaid || OrderClosed || ORDER_REFUNDED";
    private static final int LIFECYCLE_PHASE = Ordered.LOWEST_PRECEDENCE - 100;
    private static final long MIN_RECONNECT_INTERVAL_MS = 1000L;

    private final BookingRocketMqProperties properties;
    private final BookingOrderEventService bookingOrderEventService;
    private final Object lifecycleLock = new Object();
    private volatile DefaultMQPushConsumer consumer;
    private volatile ScheduledExecutorService reconnectExecutor;
    private volatile boolean lifecycleActive = false;

    public OrderEventRocketMqConsumer(
            BookingRocketMqProperties properties,
            BookingOrderEventService bookingOrderEventService
    ) {
        this.properties = properties;
        this.bookingOrderEventService = bookingOrderEventService;
    }

    @Override
    public void start() {
        synchronized (lifecycleLock) {
            if (lifecycleActive) {
                return;
            }
            if (!properties.isEnabled()) {
                log.info("Booking RocketMQ 订单事件消费已禁用");
                return;
            }
            lifecycleActive = true;
            if (!tryStartConsumerLocked()) {
                scheduleReconnectLocked();
            }
        }
    }

    @Override
    public void stop() {
        synchronized (lifecycleLock) {
            lifecycleActive = false;
            stopReconnectExecutorLocked();
            if (consumer != null) {
                try {
                    consumer.shutdown();
                } catch (Exception ex) {
                    log.warn("关闭 Booking RocketMQ Consumer 时发生异常", ex);
                } finally {
                    consumer = null;
                }
            }
        }
    }

    @Override
    public void stop(Runnable callback) {
        stop();
        callback.run();
    }

    @Override
    public boolean isRunning() {
        return lifecycleActive;
    }

    @Override
    public boolean isAutoStartup() {
        return true;
    }

    @Override
    public int getPhase() {
        return LIFECYCLE_PHASE;
    }

    public boolean isConsumerConnected() {
        return consumer != null;
    }

    private boolean tryStartConsumerLocked() {
        if (!lifecycleActive || consumer != null) {
            return consumer != null;
        }
        DefaultMQPushConsumer pushConsumer = null;
        try {
            pushConsumer = new DefaultMQPushConsumer(properties.getConsumerGroup());
            pushConsumer.setNamesrvAddr(properties.getNameServer());
            pushConsumer.setConsumeFromWhere(ConsumeFromWhere.CONSUME_FROM_FIRST_OFFSET);
            pushConsumer.setConsumeThreadMin(Math.max(1, properties.getConsumeThreadMin()));
            pushConsumer.setConsumeThreadMax(Math.max(pushConsumer.getConsumeThreadMin(), properties.getConsumeThreadMax()));
            pushConsumer.subscribe(properties.getTopic(), SUBSCRIPTION_EXPRESSION);
            pushConsumer.registerMessageListener(new MessageListenerConcurrently() {
                @Override
                public ConsumeConcurrentlyStatus consumeMessage(
                        List<MessageExt> msgs,
                        ConsumeConcurrentlyContext context
                ) {
                    if (msgs == null || msgs.isEmpty()) {
                        return ConsumeConcurrentlyStatus.CONSUME_SUCCESS;
                    }
                    for (MessageExt msg : msgs) {
                        String body = msg.getBody() == null ? "" : new String(msg.getBody(), StandardCharsets.UTF_8);
                        boolean ok;
                        try {
                            ok = bookingOrderEventService.handleOrderEvent(msg.getTags(), msg.getKeys(), body);
                        } catch (Exception ex) {
                            log.error("消费订单事件出现未捕获异常，将稍后重试：msgId={}，key={}",
                                    msg.getMsgId(), msg.getKeys(), ex);
                            return ConsumeConcurrentlyStatus.RECONSUME_LATER;
                        }
                        if (!ok) {
                            return ConsumeConcurrentlyStatus.RECONSUME_LATER;
                        }
                    }
                    return ConsumeConcurrentlyStatus.CONSUME_SUCCESS;
                }
            });
            pushConsumer.start();
            this.consumer = pushConsumer;
            log.info("Booking RocketMQ Consumer 启动成功，nameServer={}，topic={}，group={}",
                    properties.getNameServer(), properties.getTopic(), properties.getConsumerGroup());
            return true;
        } catch (Exception ex) {
            if (pushConsumer != null) {
                try {
                    pushConsumer.shutdown();
                } catch (Exception shutdownEx) {
                    log.debug("清理启动失败的 RocketMQ Consumer 资源时发生异常", shutdownEx);
                }
            }
            log.error("Booking RocketMQ Consumer 启动失败（将每 {}ms 自动重试，期间由定时对账兜底），nameServer={}",
                    effectiveReconnectIntervalMs(), properties.getNameServer(), ex);
            return false;
        }
    }

    private void scheduleReconnectLocked() {
        if (reconnectExecutor != null || !lifecycleActive) {
            return;
        }
        long intervalMs = effectiveReconnectIntervalMs();
        ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "booking-rocketmq-consumer-reconnect");
            thread.setDaemon(true);
            return thread;
        });
        this.reconnectExecutor = executor;
        executor.scheduleWithFixedDelay(this::attemptReconnect, intervalMs, intervalMs, TimeUnit.MILLISECONDS);
    }

    private void attemptReconnect() {
        synchronized (lifecycleLock) {
            if (!lifecycleActive || consumer != null) {
                stopReconnectExecutorLocked();
                return;
            }
            if (tryStartConsumerLocked()) {
                stopReconnectExecutorLocked();
            }
        }
    }

    private void stopReconnectExecutorLocked() {
        if (reconnectExecutor != null) {
            reconnectExecutor.shutdownNow();
            reconnectExecutor = null;
        }
    }

    private long effectiveReconnectIntervalMs() {
        return Math.max(MIN_RECONNECT_INTERVAL_MS, properties.getReconnectIntervalMs());
    }
}
