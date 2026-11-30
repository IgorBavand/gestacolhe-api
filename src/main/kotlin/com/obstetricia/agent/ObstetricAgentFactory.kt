package com.obstetricia.agent

import ai.koog.agents.core.agent.AIAgent
import ai.koog.agents.core.agent.config.AIAgentConfig
import ai.koog.agents.core.tools.ToolRegistry
import ai.koog.prompt.dsl.prompt
import ai.koog.prompt.executor.clients.openai.OpenAILLMClient
import ai.koog.prompt.executor.clients.openai.OpenAIModels
import ai.koog.prompt.executor.clients.retry.RetryConfig
import ai.koog.prompt.executor.clients.retry.RetryingLLMClient
import ai.koog.prompt.executor.llms.MultiLLMPromptExecutor
import ai.koog.prompt.llm.LLMCapability
import ai.koog.prompt.params.LLMParams
import com.fasterxml.jackson.databind.ObjectMapper
import com.obstetricia.config.LlmConfig
import com.obstetricia.tools.GestationalAgeTools
import com.obstetricia.tools.ObstetricRiskTools
import com.obstetricia.tools.PrenatalChecklistTools
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.springframework.stereotype.Component

@Component
class ObstetricAgentFactory(private val config: LlmConfig, private val mapper: ObjectMapper) {
    private val responseSchema = LLMParams.Schema.JSON.Standard(
        name = "rascunho_sbar",
        schema = Json.parseToJsonElement(
            """
            {
              "type": "object",
              "properties": {
                "situacao": {"type": "string"},
                "breveHistorico": {"type": "string"},
                "perguntasComplementares": {"type": "array", "items": {"type": "string"}}
              },
              "required": ["situacao", "breveHistorico", "perguntasComplementares"],
              "additionalProperties": false
            }
            """.trimIndent()
        ).jsonObject
    )

    val disponivel: Boolean get() = config.openaiApiKey.isNotBlank()

    suspend fun executar(context: AgentContext): String {
        val model = OpenAIModels.models.firstOrNull {
            it.id == config.model &&
                it.capabilities?.containsAll(listOf(LLMCapability.Tools, LLMCapability.Schema.JSON.Standard)) == true
        } ?: error("Modelo OpenAI sem suporte às ferramentas ou ao esquema JSON.")
        val registry = ToolRegistry {
            tools(GestationalAgeTools(context.datacao, mapper))
            tools(ObstetricRiskTools(context.risco, mapper))
            tools(PrenatalChecklistTools(context.checklist, mapper))
        }
        val agentConfig = AIAgentConfig(
            prompt = prompt("triagem-obstetrica", params = LLMParams(maxTokens = config.maxOutputTokens, schema = responseSchema)) {
                system(OBSTETRIC_SYSTEM_PROMPT)
            },
            model = model,
            maxAgentIterations = config.maxIterations
        )
        val input = mapper.writeValueAsString(mapOf(
            "queixa" to context.queixa,
            "sintomasRelatados" to context.sintomas,
            "pressaoMmHg" to context.pressaoMmHg,
            "frequenciaCardiacaBpm" to context.frequenciaCardiacaBpm,
            "temperaturaCelsius" to context.temperaturaCelsius,
            "alertasEstruturados" to context.risco.sinaisAlerta,
            "lacunas" to context.risco.dadosClinicosAusentes,
            "idadeGestacional" to context.datacao.estimativa?.idadeGestacional
        ))
        val retryingClient = RetryingLLMClient(
            OpenAILLMClient(apiKey = config.openaiApiKey),
            RetryConfig(maxAttempts = 2)
        )
        return MultiLLMPromptExecutor(retryingClient).use { executor ->
            // A estratégia padrão do Koog executa as ferramentas registradas e encerra ao obter texto.
            AIAgent(promptExecutor = executor, agentConfig = agentConfig, toolRegistry = registry)
                .use { agent -> agent.run(input) }
        }
    }
}
