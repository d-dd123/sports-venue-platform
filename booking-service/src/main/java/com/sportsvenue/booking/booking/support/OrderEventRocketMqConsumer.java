package com.sportsvenue.booking.booking.support;

import com.sportsvenue.booking.booking.service.BookingOrderEventService;
import com.sportsvenue.booking.config.BookingRocketMqProperties;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.apache.rocketmq.client.consumer.DefaultMQPushConsumer;
import org.apache.rocketmq.client.consumer.listener.ConsumeConcurrentlyContext;
import org.apache.rocketmq.client.consumer.listener.ConsumeConcurrentlyStatus;
import org.apache.rocketmq.client.consumer.listener.MessageListenerConcurrently;
import org.apache.rocketmq.common.consumer.ConsumeFromWhere;
import org.apache.rocketmq.common.message.MessageExt;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * RocketMQ 5.x 原生 Remoting 推模式消费者：订阅 order-service 订单终态事件并转交幂等处理器。
 */
@Component
public class OrderEventRocketMqConsumer {

    private static final Logger log = LoggerFactory.getLogger(OrderEventRocketMqConsumer.class);
    private static final String SUBSCRIPTION_EXPRESSION = "OrderPaid || OrderClosed || ORDER_REFUNDED";

    private final BookingRocketMqProperties properties;
    private final BookingOrderEventService bookingOrderEventService;
    private volatile DefaultMQPushConsumer consumer;

    public OrderEventRocketMqConsumer(
            BookingRocketMqProperties properties,
            BookingOrderEventService bookingOrderEventService
    ) {
        this.properties = properties;
        this.bookingOrderEventService = bookingOrderEventService;
    }

    @PostConstruct
    public void start() {
        if (!properties.isEnabled()) {
            log.info("Booking RocketMQ 订单事件消费已禁用");
            return;
        }
        try {
            DefaultMQPushConsumer pushConsumer = new DefaultMQPushConsumer(properties.getConsumerGroup());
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
        } catch (Exception ex) {
            log.error("Booking RocketMQ Consumer 启动失败（服务仍保持运行，可由定时对账补偿兜底），nameServer={}",
                    properties.getNameServer(), ex);
        }
    }

    @PreDestroy
    public void shutdown() {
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
