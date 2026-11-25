package com.aidesk.aiservicedesk.common;

import java.time.Instant;
import java.time.ZoneOffset;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
public class RedisIdWorker {
    private static final long EPOCH = Instant.parse("2020-01-01T00:00:00Z").getEpochSecond();

    @Autowired
    private StringRedisTemplate redis;


    /**
     * 工单ID
     */
    /** 高位为秒级时间戳，低 32 位为同一业务在 UTC 当日的序号。 */
    public long nextId(String keyPrefix) {
        Instant now = Instant.now();
        String key = "id:" + keyPrefix + ":" + now.atOffset(ZoneOffset.UTC).toLocalDate();
        Long sequence = redis.opsForValue().increment(key);
        if (sequence == null || sequence <= 0 || sequence > 0xffffffffL) {
            throw new IllegalStateException("Redis 序号超出范围");
        }
        return ((now.getEpochSecond() - EPOCH) << 32) | sequence;
    }
}
