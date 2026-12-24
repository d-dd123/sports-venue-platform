package com.sportsvenue.booking.inbox.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sportsvenue.booking.inbox.entity.MessageInboxEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

@Mapper
public interface MessageInboxMapper extends BaseMapper<MessageInboxEntity> {

    @Select("""
            SELECT consumer_name, event_id, event_type, process_status,
                   received_at, processed_at, last_error
            FROM message_inbox
            WHERE consumer_name = #{consumerName}
              AND event_id = #{eventId}
            FOR UPDATE
            """)
    MessageInboxEntity findByKeyForUpdate(
            @Param("consumerName") String consumerName,
            @Param("eventId") String eventId
    );

    @Select("""
            SELECT process_status
            FROM message_inbox
            WHERE consumer_name = #{consumerName}
              AND event_id = #{eventId}
            """)
    String findProcessStatus(
            @Param("consumerName") String consumerName,
            @Param("eventId") String eventId
    );

    @Insert("""
            INSERT IGNORE INTO message_inbox (
                consumer_name, event_id, event_type, process_status,
                received_at, processed_at, last_error
            ) VALUES (
                #{consumerName}, #{eventId}, #{eventType}, #{processStatus},
                #{receivedAt}, #{processedAt}, #{lastError}
            )
            """)
    int insertIgnoreProcessing(MessageInboxEntity entity);

    @Insert("""
            INSERT INTO message_inbox (
                consumer_name, event_id, event_type, process_status,
                received_at, processed_at, last_error
            ) VALUES (
                #{consumerName}, #{eventId}, #{eventType}, #{processStatus},
                #{receivedAt}, #{processedAt}, #{lastError}
            )
            """)
    int insertProcessing(MessageInboxEntity entity);

    @Update("""
            UPDATE message_inbox
            SET process_status = 'PROCESSING',
                last_error = NULL
            WHERE consumer_name = #{consumerName}
              AND event_id = #{eventId}
              AND process_status <> 'DONE'
            """)
    int markProcessing(
            @Param("consumerName") String consumerName,
            @Param("eventId") String eventId
    );

    @Update("""
            UPDATE message_inbox
            SET process_status = 'DONE',
                processed_at = #{processedAt},
                last_error = NULL
            WHERE consumer_name = #{consumerName}
              AND event_id = #{eventId}
            """)
    int markDone(
            @Param("consumerName") String consumerName,
            @Param("eventId") String eventId,
            @Param("processedAt") LocalDateTime processedAt
    );

    @Insert("""
            INSERT INTO message_inbox (
                consumer_name, event_id, event_type, process_status,
                received_at, processed_at, last_error
            ) VALUES (
                #{consumerName}, #{eventId}, #{eventType}, 'RETRY',
                #{receivedAt}, NULL, #{lastError}
            )
            ON DUPLICATE KEY UPDATE
                process_status = IF(process_status = 'DONE', 'DONE', 'RETRY'),
                last_error = IF(process_status = 'DONE', last_error, VALUES(last_error))
            """)
    int upsertRetry(
            @Param("consumerName") String consumerName,
            @Param("eventId") String eventId,
            @Param("eventType") String eventType,
            @Param("receivedAt") LocalDateTime receivedAt,
            @Param("lastError") String lastError
    );
}
