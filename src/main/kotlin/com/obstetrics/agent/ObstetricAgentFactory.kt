package com.obstetrics.agent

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
import com.obstetrics.config.LlmConfig
import com.obstetrics.agent.tools.ClinicalReportTools
import com.obstetrics.agent.tools.GestationalAgeTools
import com.obstetrics.agent.tools.ObstetricRiskTools
import com.obstetrics.agent.tools.PrenatalChecklistTools
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.springframework.stereotype.Component

@Component
class ObstetricAgentFactory(private val config: LlmConfig, private val mapper: ObjectMapper) {
    private val responseSchema = LLMParams.Schema.JSON.Standard(
        name = "sbar_draft",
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

    val available: Boolean get() = config.openaiApiKey.isNotBlank()

    suspend fun execute(context: AgentContext): String {
        val model = OpenAIModels.models.firstOrNull {
            it.id == config.model &&
                it.capabilities?.containsAll(listOf(LLMCapability.Tools, LLMCapability.Schema.JSON.Standard)) == true
        } ?: error("Modelo OpenAI sem suporte às ferramentas ou ao esquema JSON.")
        val registry = ToolRegistry {
            tools(GestationalAgeTools(context.dating, mapper))
            tools(ObstetricRiskTools(context.risk, mapper))
            tools(PrenatalChecklistTools(context.checklist, mapper))
            if (context.forClinicalReport) tools(ClinicalReportTools(context, mapper))
        }
        val agentConfig = AIAgentConfig(
            prompt = prompt("obstetric-triage", params = LLMParams(maxTokens = config.maxOutputTokens, schema = responseSchema)) {
                system(if (context.forClinicalReport) OBSTETRIC_SYSTEM_PROMPT +
                    "\nPara o rascunho do laudo, consulte getClinicalReportFacts e organize os fatos para revisão do profissional."
                else OBSTETRIC_SYSTEM_PROMPT)
            },
            model = model,
            maxAgentIterations = config.maxIterations
        )
        val input = mapper.writeValueAsString(mapOf(
            "queixa" to context.complaint,
            "sintomasRelatados" to context.symptoms,
            "pressaoMmHg" to context.bloodPressureMmHg,
            "frequenciaCardiacaBpm" to context.heartRateBpm,
            "temperaturaCelsius" to context.temperatureCelsius,
            "alertasEstruturados" to context.risk.warningSigns,
            "lacunas" to context.risk.missingClinicalData,
            "idadeGestacional" to context.dating.estimate?.gestationalAge
        ))
        val retryingClient = RetryingLLMClient(
            OpenAILLMClient(apiKey = config.openaiApiKey),
            RetryConfig(maxAttempts = 2)
        )
        return MultiLLMPromptExecutor(retryingClient).use { executor ->
            // The default Koog strategy dispatches registered tools and stops when it receives text.
            val agent = AIAgent(promptExecutor = executor, agentConfig = agentConfig, toolRegistry = registry)
            try {
                agent.run(input)
            } finally {
                withContext(NonCancellable) { agent.close() }
            }
        }
    }
}
