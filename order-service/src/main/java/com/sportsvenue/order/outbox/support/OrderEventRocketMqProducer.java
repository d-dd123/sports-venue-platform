package com.sportsvenue.order.outbox.support;

import com.sportsvenue.order.config.OrderRocketMqProperties;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.apache.rocketmq.client.producer.DefaultMQProducer;
import org.apache.rocketmq.client.producer.SendResult;
import org.apache.rocketmq.client.producer.SendStatus;
import org.apache.rocketmq.common.message.Message;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * RocketMQ 5.x 原生 Remoting 生产者封装：负责投递订单 Outbox 事件至指定 Topic。
 */
@Component
public class OrderEventRocketMqProducer {

    private static final Logger log = LoggerFactory.getLogger(OrderEventRocketMqProducer.class);

    private final OrderRocketMqProperties properties;
    private final Object lifecycleLock = new Object();
    private volatile DefaultMQProducer producer;
    private volatile boolean started = false;

    public OrderEventRocketMqProducer(OrderRocketMqProperties properties) {
        this.properties = properties;
    }

    @PostConstruct
    public void init() {
        if (!properties.isEnabled()) {
            log.info("Order RocketMQ Outbox 投递已禁用");
            return;
        }
        try {
            ensureStarted();
        } catch (Exception ex) {
            log.error("Order RocketMQ Producer 启动失败（将在投递时重试启动），nameServer={}",
                    properties.getNameServer(), ex);
        }
    }

    @PreDestroy
    public void shutdown() {
        synchronized (lifecycleLock) {
            if (producer != null && started) {
                try {
                    producer.shutdown();
                } catch (Exception ex) {
                    log.warn("关闭 Order RocketMQ Producer 时发生异常", ex);
                } finally {
                    started = false;
                    producer = null;
                }
            }
        }
    }

    /**
     * 发送订单领域事件到 RocketMQ（Tag 为 eventType，Key 为 eventId，按 shardingKey 路由至同一队列保序）。
     */
    public SendResult send(String eventType, String eventId, String shardingKey, String payloadJson) throws Exception {
        DefaultMQProducer activeProducer = ensureStarted();
        Message message = new Message(
                properties.getTopic(),
                eventType,
                eventId,
                payloadJson.getBytes(StandardCharsets.UTF_8)
        );
        SendResult sendResult;
        if (shardingKey != null && !shardingKey.isBlank()) {
            sendResult = activeProducer.send(
                    message,
                    (mqs, msg, arg) -> mqs.get(Math.floorMod(arg.toString().hashCode(), mqs.size())),
                    shardingKey
            );
        } else {
            sendResult = activeProducer.send(message);
        }
        if (sendResult == null || sendResult.getSendStatus() != SendStatus.SEND_OK) {
            throw new IllegalStateException("RocketMQ 发送状态未确认: "
                    + (sendResult == null ? "null" : sendResult.getSendStatus()));
        }
        return sendResult;
    }

    private DefaultMQProducer ensureStarted() throws Exception {
        if (started && producer != null) {
            return producer;
        }
        synchronized (lifecycleLock) {
            if (started && producer != null) {
                return producer;
            }
            DefaultMQProducer mqProducer = new DefaultMQProducer(properties.getProducerGroup());
            mqProducer.setNamesrvAddr(properties.getNameServer());
            mqProducer.setSendMsgTimeout(properties.getSendMsgTimeoutMs());
            mqProducer.setRetryTimesWhenSendFailed(0);
            try {
                mqProducer.start();
            } catch (Exception ex) {
                try {
                    mqProducer.shutdown();
                } catch (Exception shutdownEx) {
                    log.debug("清理启动失败的 RocketMQ Producer 资源时发生异常", shutdownEx);
                }
                throw ex;
            }
            this.producer = mqProducer;
            this.started = true;
            log.info("Order RocketMQ Producer 启动成功，nameServer={}，topic={}，group={}",
                    properties.getNameServer(), properties.getTopic(), properties.getProducerGroup());
            return mqProducer;
        }
    }
}
