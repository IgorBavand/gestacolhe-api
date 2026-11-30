package com.obstetrics.agent

import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.obstetrics.config.LlmConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import org.springframework.stereotype.Service

@Service
class ObstetricAgentService(mapper: ObjectMapper, private val factory: ObstetricAgentFactory, private val config: LlmConfig) {
    private val reader = mapper.readerFor(JsonNode::class.java)
        .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
        .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)

    suspend fun generate(context: AgentContext): AgentResponse? {
        if (!factory.available) return null
        return try {
            withTimeoutOrNull(config.timeoutSeconds * 1000) {
                val json = factory.execute(context)
                require(json.length <= 8_192)
                val root = reader.readValue<JsonNode>(json)
                val situation = root.path("situacao")
                val history = root.path("breveHistorico")
                val perguntas = root.path("perguntasComplementares")
                require(root.isObject && root.size() == 3 && situation.isTextual && history.isTextual)
                require(perguntas.isArray && perguntas.size() <= 5 && perguntas.all { it.isTextual })
                val response = AgentResponse(situation.textValue(), history.textValue(), perguntas.map { it.textValue() })
                require(response.followUpQuestions.all { it.length in 3..240 && it.endsWith("?") })
                response
            }
        } catch (ex: CancellationException) {
            throw ex
        } catch (_: Exception) {
            null
        }
    }
}
