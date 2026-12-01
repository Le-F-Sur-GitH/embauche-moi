package io.github.lefsurgith.target.core.data.repository

import io.github.lefsurgith.target.core.ai.AiCallRecord
import io.github.lefsurgith.target.core.ai.AiCallRecorder
import io.github.lefsurgith.target.core.database.dao.AiCallLogDao
import io.github.lefsurgith.target.core.database.entity.AiCallLogEntity
import javax.inject.Inject

class RoomAiCallRecorder @Inject constructor(private val dao: AiCallLogDao) : AiCallRecorder {
    var clock: () -> Long = System::currentTimeMillis

    override suspend fun record(call: AiCallRecord) {
        dao.insert(
            AiCallLogEntity(
                task = call.task,
                provider = call.provider,
                model = call.model,
                inputTokens = call.usage.inputTokens,
                outputTokens = call.usage.outputTokens,
                costUsd = call.costUsd,
                durationMs = call.durationMs,
                success = call.errorKind == null,
                errorKind = call.errorKind,
                campaignId = call.campaignId,
                createdAt = clock(),
            ),
        )
    }
}
