package com.example.ropecount.domain

/** 训练历史存储接口，便于在单元测试中替换为内存实现。 */
interface HistoryRepository {
    suspend fun save(record: SessionRecord)
    suspend fun list(): List<SessionRecord>
    suspend fun clear()
}
